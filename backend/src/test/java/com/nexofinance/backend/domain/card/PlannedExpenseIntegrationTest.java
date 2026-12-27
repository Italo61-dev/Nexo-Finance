package com.nexofinance.backend.domain.card;

import com.nexofinance.backend.domain.auth.TokenService;
import com.nexofinance.backend.domain.category.Category;
import com.nexofinance.backend.domain.category.CategoryRepository;
import com.nexofinance.backend.domain.category.CategoryType;
import com.nexofinance.backend.domain.user.AuthProvider;
import com.nexofinance.backend.domain.user.Role;
import com.nexofinance.backend.domain.user.User;
import com.nexofinance.backend.domain.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Gasto planejado no cartão (Issue #187): conta no teto, mas não na fatura nem no limite, até "Já comprei".
 * Cartão com vencimento dia 1 e fechamento 11 dias antes.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class PlannedExpenseIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TokenService tokenService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbc;

    private String token;
    private Category hair;
    private long cardId;
    private LocalDate today;

    @BeforeEach
    void setUp() throws Exception {
        User user = userRepository.save(User.builder()
                .name("Usuário planejado")
                .email("planned." + System.nanoTime() + "@planned-test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());
        token = "Bearer " + tokenService.generateToken(user);
        hair = categoryRepository.save(Category.builder().user(user).name("Cabelo").type(CategoryType.EXPENSE).active(true).build());
        cardId = read(json(post("/api/v1/credit-cards"),
                "{\"name\":\"Cartão planejado\",\"bank\":\"NUBANK\",\"lastFourDigits\":\"1870\",\"creditLimit\":5000.00,\"dueDay\":1,\"closingDaysBeforeDue\":11}"),
                201).get("accountId").asLong();
        today = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
    }

    @Test
    @DisplayName("Planejado conta no teto, separado do gasto, mas fica fora da fatura e do limite")
    void plannedCountsInBudgetOnly() throws Exception {
        JsonNode planned = planned(today, "80.00", 201);
        assertThat(planned.get("planned").asBoolean()).isTrue();
        assertThat(planned.get("status").asString()).isEqualTo("PENDING");
        String month = planned.get("planningMonth").asString();
        budget(month, "500.00");

        budgets(month).andExpect(jsonPath("$[0].spentAmount").value(80.00)).andExpect(jsonPath("$[0].plannedAmount").value(80.00));
        JsonNode open = currentInvoice();
        assertThat(open.get("totalAmount").asDouble()).isZero();
        assertThat(open.get("purchaseCount").asInt()).isZero();
        JsonNode detail = read(get("/api/v1/credit-cards/" + cardId + "/invoices/" + open.get("dueMonth").asString()), 200);
        assertThat(detail.get("purchases")).isEmpty();
        assertThat(detail.get("planned")).hasSize(1);
        assertThat(read(get("/api/v1/credit-cards/" + cardId), 200).get("availableLimit").asDouble()).isEqualTo(5000.00);
    }

    @Test
    @DisplayName("\"Já comprei\" troca o planejado pelo valor real, na fatura da data, sem contar duas vezes")
    void confirmReplacesPlanned() throws Exception {
        JsonNode planned = planned(today, "80.00", 201);
        long id = planned.get("id").asLong();
        String month = planned.get("planningMonth").asString();
        budget(month, "500.00");

        JsonNode confirmed = read(json(post("/api/v1/transactions/" + id + "/confirm"),
                "{\"referenceDate\":\"" + today + "\",\"amount\":95.00}"), 200);
        assertThat(confirmed.get("planned").asBoolean()).isFalse();
        assertThat(confirmed.get("amount").asDouble()).isEqualTo(95.00);

        budgets(month).andExpect(jsonPath("$[0].spentAmount").value(95.00)).andExpect(jsonPath("$[0].plannedAmount").value(0.0));
        assertThat(currentInvoice().get("totalAmount").asDouble()).isEqualTo(95.00);
        assertThat(read(get("/api/v1/credit-cards/" + cardId), 200).get("availableLimit").asDouble()).isEqualTo(4905.00);
        mockMvc.perform(json(post("/api/v1/transactions/" + id + "/confirm"), "{\"referenceDate\":\"" + today + "\",\"amount\":95.00}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Este lançamento não é um gasto planejado."));

        long other = planned(today, "30.00", 201).get("id").asLong();
        mockMvc.perform(json(post("/api/v1/transactions/" + other + "/confirm"), "{\"referenceDate\":\"" + today.plusDays(1) + "\",\"amount\":30.00}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("A data da compra não pode ser no futuro."));
    }

    @Test
    @DisplayName("Planejado só vale para despesa à vista no cartão")
    void plannedOnlyForCardPurchases() throws Exception {
        mockMvc.perform(json(post("/api/v1/transactions"), body(today, "50.00", null, true, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Gasto planejado só vale para despesa no cartão de crédito."));
        mockMvc.perform(json(post("/api/v1/transactions"), body(today, "300.00", cardId, true, 3)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Gasto planejado não pode ser parcelado. Lance à vista ou desmarque \"Planejado\"."));
    }

    @Test
    @DisplayName("Mês acabado sem confirmação: o planejado sai do teto (\"Não feito\") e ainda dá para confirmar")
    void expiredPlanIsReleased() throws Exception {
        long id = planned(LocalDate.of(2026, 6, 10), "70.00", 201).get("id").asLong();
        budget("2026-06", "100.00");

        // Abrir o app (lista de tetos) libera o planejado de um mês que já acabou
        budgets("2026-06").andExpect(jsonPath("$[0].spentAmount").value(0.0)).andExpect(jsonPath("$[0].plannedAmount").value(0.0));
        assertThat(read(get("/api/v1/transactions/" + id), 200).get("planReleased").asBoolean()).isTrue();
        assertThat(currentInvoiceFor("2026-07").get("totalAmount").asDouble()).isZero();

        read(json(post("/api/v1/transactions/" + id + "/confirm"), "{\"referenceDate\":\"2026-06-12\",\"amount\":50.00}"), 200);
        budgets("2026-06").andExpect(jsonPath("$[0].spentAmount").value(50.00));
        assertThat(currentInvoiceFor("2026-07").get("totalAmount").asDouble()).isEqualTo(50.00);
    }

    @Test
    @DisplayName("A pergunta do fim do mês traz o \"Não feito\" do mês anterior; responder \"Não\" tira o planejado")
    void askAboutUnconfirmedPlans() throws Exception {
        JsonNode planned = planned(today.minusMonths(1).withDayOfMonth(5), "40.00", 201);
        long id = planned.get("id").asLong();
        assertThat(planned.get("planningMonth").asString()).isEqualTo(YearMonth.from(today).minusMonths(1).toString());

        JsonNode ask = read(get("/api/v1/transactions/planned/ask"), 200);
        assertThat(ask).hasSize(1);
        assertThat(ask.get(0).get("id").asLong()).isEqualTo(id);
        assertThat(ask.get(0).get("planReleased").asBoolean()).isTrue();

        mockMvc.perform(delete("/api/v1/transactions/" + id).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNoContent());
        assertThat(read(get("/api/v1/transactions/planned/ask"), 200)).isEmpty();
    }

    @Test
    @DisplayName("Repetição planejada: cada mês vira planejado; pular um mês não encerra a repetição")
    void recurringPlannedAndSkip() throws Exception {
        long recurringId = read(json(post("/api/v1/recurring-transactions"), recurringBody(28, true)), 201).get("id").asLong();
        List<Map<String, Object>> occurrences = occurrences(recurringId);
        assertThat(occurrences).hasSizeGreaterThanOrEqualTo(2).allMatch(row -> Boolean.TRUE.equals(row.get("is_planned")));

        long first = ((Number) occurrences.get(0).get("id")).longValue();
        mockMvc.perform(delete("/api/v1/transactions/" + first).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNoContent());
        JsonNode list = read(get("/api/v1/recurring-transactions"), 200);
        assertThat(list).hasSize(1);
        assertThat(list.get(0).get("planned").asBoolean()).isTrue();
        assertThat(occurrences(recurringId).stream().filter(row -> !"CANCELED".equals(row.get("transaction_status")))).hasSize(occurrences.size() - 1);
    }

    @Test
    @DisplayName("Repetição no cartão que já existe vira planejada só nos meses que ainda não aconteceram")
    void convertExistingRecurringToPlanned() throws Exception {
        long recurringId = read(json(post("/api/v1/recurring-transactions"), recurringBody(1, false)), 201).get("id").asLong();
        assertThat(occurrences(recurringId)).allMatch(row -> Boolean.FALSE.equals(row.get("is_planned")));

        read(json(put("/api/v1/recurring-transactions/" + recurringId), recurringBody(1, true)), 200);

        for (Map<String, Object> row : occurrences(recurringId)) {
            LocalDate date = ((java.sql.Date) row.get("reference_date")).toLocalDate();
            assertThat(row.get("is_planned")).as(date.toString()).isEqualTo(date.isAfter(today));
        }
    }

    private List<Map<String, Object>> occurrences(long recurringId) {
        return jdbc.queryForList("SELECT id, is_planned, transaction_status, reference_date FROM transactions WHERE recurring_transaction_id = ? ORDER BY recurrence_month",
                recurringId);
    }

    private String recurringBody(int day, boolean planned) {
        return "{\"type\":\"EXPENSE\",\"description\":\"Corte de cabelo\",\"amount\":60.00,\"categoryId\":" + hair.getId()
                + ",\"financialAccountId\":" + cardId + ",\"dayOfMonth\":" + day + ",\"planned\":" + planned + "}";
    }

    private JsonNode planned(LocalDate date, String amount, int expected) throws Exception {
        return read(json(post("/api/v1/transactions"), body(date, amount, cardId, true, null)), expected);
    }

    private String body(LocalDate date, String amount, Long account, boolean planned, Integer installments) {
        return "{\"type\":\"EXPENSE\",\"description\":\"Corte de cabelo\",\"amount\":" + amount + ",\"referenceDate\":\"" + date
                + "\",\"categoryId\":" + hair.getId() + (account != null ? ",\"financialAccountId\":" + account : "")
                + (installments != null ? ",\"installments\":" + installments : "") + ",\"planned\":" + planned + "}";
    }

    private JsonNode currentInvoice() throws Exception {
        for (JsonNode invoice : read(get("/api/v1/credit-cards/" + cardId + "/invoices"), 200)) {
            if (invoice.get("current").asBoolean()) return invoice;
        }
        throw new AssertionError("Sem fatura aberta");
    }

    private JsonNode currentInvoiceFor(String dueMonth) throws Exception {
        for (JsonNode invoice : read(get("/api/v1/credit-cards/" + cardId + "/invoices"), 200)) {
            if (invoice.get("dueMonth").asString().equals(dueMonth)) return invoice;
        }
        throw new AssertionError("Sem fatura " + dueMonth);
    }

    private void budget(String month, String limit) throws Exception {
        mockMvc.perform(json(post("/api/v1/budgets"),
                        "{\"categoryId\":" + hair.getId() + ",\"referenceMonth\":\"" + month + "\",\"limitAmount\":" + limit + "}"))
                .andExpect(status().isCreated());
    }

    private ResultActions budgets(String month) throws Exception {
        return mockMvc.perform(get("/api/v1/budgets").param("month", month).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk());
    }

    private JsonNode read(MockHttpServletRequestBuilder request, int expected) throws Exception {
        String body = mockMvc.perform(request.contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body);
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, String body) {
        return builder.contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token).contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
