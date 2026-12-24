package com.nexofinance.backend.domain.transaction;

import com.nexofinance.backend.domain.auth.TokenService;
import com.nexofinance.backend.domain.card.InvoiceService;
import com.nexofinance.backend.domain.category.Category;
import com.nexofinance.backend.domain.category.CategoryRepository;
import com.nexofinance.backend.domain.category.CategoryType;
import com.nexofinance.backend.domain.user.AuthProvider;
import com.nexofinance.backend.domain.user.Role;
import com.nexofinance.backend.domain.user.User;
import com.nexofinance.backend.domain.user.UserRepository;
import org.junit.jupiter.api.AfterEach;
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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Lançamentos que se repetem todo mês (Issue #125). Sem @Transactional na classe: a criação das
 * ocorrências roda em transações próprias, como em produção. Cada teste apaga os próprios dados.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RecurringTransactionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TokenService tokenService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private RecurringTransactionService recurringService;
    @Autowired
    private InvoiceService invoiceService;
    @Autowired
    private JdbcTemplate jdbc;

    private User user1;
    private User user2;
    private String token1;
    private String token2;
    private Category home;
    private Category salary;
    private YearMonth current;
    private YearMonth next;
    private LocalDate today;

    @BeforeEach
    void setUp() {
        user1 = createUser("rec1");
        user2 = createUser("rec2");
        token1 = "Bearer " + tokenService.generateToken(user1);
        token2 = "Bearer " + tokenService.generateToken(user2);
        home = categoryRepository.saveAndFlush(Category.builder().user(user1).name("Casa repetição").type(CategoryType.EXPENSE).active(true).build());
        salary = categoryRepository.saveAndFlush(Category.builder().user(user1).name("Salário repetição").type(CategoryType.INCOME).active(true).build());
        today = invoiceService.billingToday();
        current = YearMonth.from(today);
        next = current.plusMonths(1);
    }

    @AfterEach
    void cleanUp() {
        for (User user : List.of(user1, user2)) {
            Long id = user.getId();
            jdbc.update("DELETE FROM invoice_payments WHERE user_id = ?", id);
            jdbc.update("DELETE FROM card_invoices WHERE user_id = ?", id);
            jdbc.update("DELETE FROM category_alerts WHERE user_id = ?", id);
            jdbc.update("DELETE FROM category_budgets WHERE user_id = ?", id);
            jdbc.update("DELETE FROM budget_months WHERE user_id = ?", id);
            jdbc.update("DELETE FROM transactions WHERE user_id = ?", id);
            jdbc.update("DELETE FROM recurring_transactions WHERE user_id = ?", id);
            jdbc.update("DELETE FROM credit_cards WHERE financial_account_id IN (SELECT id FROM financial_accounts WHERE user_id = ?)", id);
            jdbc.update("DELETE FROM financial_accounts WHERE user_id = ?", id);
            jdbc.update("DELETE FROM categories WHERE user_id = ?", id);
            jdbc.update("DELETE FROM users WHERE id = ?", id);
        }
    }

    @Test
    @DisplayName("Criar a repetição gera o mês atual e o próximo, a pagar, contando no teto e nos compromissos futuros")
    void createsCurrentAndNextMonth() throws Exception {
        create(body("EXPENSE", "Aluguel", "1500.00", home.getId(), null, 5, null, null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.dayOfMonth").value(5))
                .andExpect(jsonPath("$.startMonth").value(current.toString()))
                .andExpect(jsonPath("$.categoryName").value("Casa repetição"));

        List<Map<String, Object>> rows = occurrences("Aluguel");
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).get("recurrence_month")).isEqualTo(current.toString());
        assertThat(rows.get(0).get("reference_date").toString()).isEqualTo(current.atDay(5).toString());
        assertThat(rows.get(1).get("recurrence_month")).isEqualTo(next.toString());
        assertThat(rows).allSatisfy(r -> assertThat(r.get("transaction_status")).isEqualTo("PENDING"));

        mockMvc.perform(get("/api/v1/budgets/commitments").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$[?(@.planningMonth == '" + next + "')].totalAmount").value(1500.00));
        mockMvc.perform(get("/api/v1/transactions?month=" + next).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$.content[0].recurringTransactionId").isNumber());
        mockMvc.perform(get("/api/v1/recurring-transactions").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].nextDate").value(RecurringTransactionService.nextDate(recurring(), today).toString()));
    }

    @Test
    @DisplayName("Preparar de novo não duplica, e uma ocorrência excluída continua excluída")
    void prepareIsIdempotentAndRespectsDeletion() throws Exception {
        create(body("INCOME", "Salário", "5000.00", salary.getId(), null, 1, null, null)).andExpect(status().isCreated());
        long nextId = ((Number) occurrences("Salário").get(1).get("id")).longValue();
        mockMvc.perform(delete("/api/v1/transactions/" + nextId).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isNoContent());

        recurringService.prepareForUser(user1.getId());
        recurringService.prepareForUser(user1.getId());
        mockMvc.perform(get("/api/v1/transactions").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk());

        List<Map<String, Object>> rows = occurrences("Salário");
        assertThat(rows).hasSize(2);
        assertThat(rows.get(1).get("transaction_status")).isEqualTo("CANCELED");
    }

    @Test
    @DisplayName("Começar daqui a 3 meses não cria nada agora; o fim limita os meses criados")
    void startAndEndMonths() throws Exception {
        create(body("EXPENSE", "Curso", "300.00", home.getId(), null, 10, current.plusMonths(3).toString(), null))
                .andExpect(status().isCreated());
        assertThat(occurrences("Curso")).isEmpty();

        create(body("EXPENSE", "Parcela do carro", "900.00", home.getId(), null, 10, null, current.toString()))
                .andExpect(status().isCreated());
        assertThat(occurrences("Parcela do carro")).hasSize(1);
    }

    @Test
    @DisplayName("Editar muda só as próximas a pagar; a editada à mão fica como estava")
    void updateKeepsManuallyEdited() throws Exception {
        long id = idOf(create(body("EXPENSE", "Academia", "100.00", home.getId(), null, 15, null, null)));
        List<Map<String, Object>> rows = occurrences("Academia");
        long currentId = ((Number) rows.get(0).get("id")).longValue();
        mockMvc.perform(json(put("/api/v1/transactions/" + currentId), token1,
                        "{\"type\":\"EXPENSE\",\"description\":\"Academia\",\"amount\":80.00,\"referenceDate\":\"" + current.atDay(15)
                                + "\",\"categoryId\":" + home.getId() + ",\"status\":\"PENDING\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(json(put("/api/v1/recurring-transactions/" + id), token1, body("EXPENSE", "Academia", "120.00", home.getId(), null, 20, null, null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(120.00))
                .andExpect(jsonPath("$.dayOfMonth").value(20));

        rows = occurrences("Academia");
        assertThat((BigDecimal) rows.get(0).get("amount")).isEqualByComparingTo("80.00");
        assertThat((BigDecimal) rows.get(1).get("amount")).isEqualByComparingTo("120.00");
        assertThat(rows.get(1).get("reference_date").toString()).isEqualTo(next.atDay(20).toString());
    }

    @Test
    @DisplayName("Encerrar exclui as ocorrências futuras a pagar e mantém as que já passaram")
    void endCancelsFuturePending() throws Exception {
        long id = idOf(create(body("EXPENSE", "Streaming", "40.00", home.getId(), null, 1, null, null)));
        mockMvc.perform(delete("/api/v1/recurring-transactions/" + id).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isNoContent());

        List<Map<String, Object>> rows = occurrences("Streaming");
        boolean currentStillAhead = !current.atDay(1).isBefore(today);
        assertThat(rows.get(0).get("transaction_status")).isEqualTo(currentStillAhead ? "CANCELED" : "PENDING");
        assertThat(rows.get(1).get("transaction_status")).isEqualTo("CANCELED");
        mockMvc.perform(get("/api/v1/recurring-transactions").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$", hasSize(0)));
        recurringService.prepareForUser(user1.getId());
        assertThat(occurrences("Streaming")).hasSize(2);
    }

    @Test
    @DisplayName("No cartão, cada mês é uma compra que segue o ciclo da fatura")
    void cardRecurrenceFollowsInvoice() throws Exception {
        String card = mockMvc.perform(json(post("/api/v1/credit-cards"), token1,
                        "{\"name\":\"Cartão repetição\",\"bank\":\"NUBANK\",\"lastFourDigits\":\"1357\",\"creditLimit\":3000.00,\"dueDay\":10,\"closingDaysBeforeDue\":7}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long cardId = Long.parseLong(card.replaceAll("(?s).*\"accountId\":(\\d+).*", "$1"));

        create(body("EXPENSE", "Streaming no cartão", "39.90", home.getId(), cardId, 12, null, null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.paymentMethod").value("CREDIT_CARD"));

        List<Map<String, Object>> rows = occurrences("Streaming no cartão");
        assertThat(rows).hasSize(2);
        assertThat(rows).allSatisfy(r -> assertThat(r.get("payment_method")).isEqualTo("CREDIT_CARD"));
        // A compra no dia 12 cai depois do fechamento (dia 3): conta no mês seguinte ao da data
        assertThat(rows.get(0).get("planning_month")).isEqualTo(next.toString());
    }

    @Test
    @DisplayName("Regras: não começa no passado, receita não vai no cartão, e um usuário não vê nem mexe na repetição de outro")
    void rulesAndIsolation() throws Exception {
        create(body("EXPENSE", "Velho", "10.00", home.getId(), null, 5, current.minusMonths(1).toString(), null))
                .andExpect(status().isBadRequest());
        create(body("EXPENSE", "Fim antes", "10.00", home.getId(), null, 5, null, current.minusMonths(1).toString()))
                .andExpect(status().isBadRequest());
        create(body("EXPENSE", "Dia 32", "10.00", home.getId(), null, 32, null, null))
                .andExpect(status().isBadRequest());
        create(body("INCOME", "Tipo errado", "10.00", home.getId(), null, 5, null, null))
                .andExpect(status().isBadRequest());

        long id = idOf(create(body("EXPENSE", "Aluguel", "1500.00", home.getId(), null, 5, null, null)));
        mockMvc.perform(get("/api/v1/recurring-transactions").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token2))
                .andExpect(jsonPath("$", hasSize(0)));
        mockMvc.perform(json(put("/api/v1/recurring-transactions/" + id), token2, body("EXPENSE", "Aluguel", "1.00", home.getId(), null, 5, null, null)))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/recurring-transactions/" + id).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token2))
                .andExpect(status().isNotFound());
        mockMvc.perform(json(post("/api/v1/recurring-transactions"), token2, body("EXPENSE", "Alheia", "10.00", home.getId(), null, 5, null, null)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/recurring-transactions").contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());
        assertThat(occurrences("Aluguel")).hasSize(2);
    }

    @Test
    @DisplayName("Entrada que conta para o mês anterior (#168): data real, mês anterior, e o próximo mês já vem com a dele")
    void incomeCountsForPreviousMonth() throws Exception {
        long id = idOf(create(previousMonth(body("INCOME", "Salário", "5000.00", salary.getId(), null, 5, next.toString(), null)))
                .andExpect(jsonPath("$.countsForPreviousMonth").value(true)));

        List<Map<String, Object>> rows = occurrences("Salário");
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).get("reference_date").toString()).isEqualTo(next.atDay(5).toString());
        assertThat(rows.get(0).get("recurrence_month")).isEqualTo(next.toString());
        assertThat(rows.get(0).get("planning_month")).isEqualTo(current.toString());
        assertThat(rows.get(1).get("reference_date").toString()).isEqualTo(next.plusMonths(1).atDay(5).toString());
        assertThat(rows.get(1).get("planning_month")).isEqualTo(next.toString());

        recurringService.prepareForUser(user1.getId());
        assertThat(occurrences("Salário")).hasSize(2);

        // Passou o tempo: falta só o mês extra, e preparar cria.
        jdbc.update("DELETE FROM transactions WHERE id = ?", rows.get(1).get("id"));
        jdbc.update("UPDATE recurring_transactions SET generated_until = ? WHERE id = ?", next.toString(), id);
        recurringService.prepareForUser(user1.getId());
        assertThat(occurrences("Salário")).hasSize(2);

        // Desligar a opção devolve cada entrada ao mês da data.
        mockMvc.perform(json(put("/api/v1/recurring-transactions/" + id), token1, body("INCOME", "Salário", "5000.00", salary.getId(), null, 5, null, null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.countsForPreviousMonth").value(false));
        assertThat(occurrences("Salário")).allSatisfy(r -> assertThat(r.get("planning_month")).isEqualTo(r.get("recurrence_month")));
    }

    @Test
    @DisplayName("Ligar 'conta para o mês anterior' ao editar move as entradas a receber")
    void updateToPreviousMonth() throws Exception {
        long id = idOf(create(body("INCOME", "Salário", "5000.00", salary.getId(), null, 5, null, null)));
        mockMvc.perform(json(put("/api/v1/recurring-transactions/" + id), token1,
                        previousMonth(body("INCOME", "Salário", "5000.00", salary.getId(), null, 5, null, null))))
                .andExpect(status().isOk());
        assertThat(occurrences("Salário")).hasSize(3).allSatisfy(r -> assertThat(r.get("planning_month"))
                .isEqualTo(YearMonth.parse((String) r.get("recurrence_month")).minusMonths(1).toString()));
    }

    @Test
    @DisplayName("Conta a pagar no teto do mês anterior (#178): vencimento real, teto do mês anterior; no cartão a opção é ignorada")
    void expenseCountsForPreviousMonth() throws Exception {
        create(previousMonth(body("EXPENSE", "Wifi", "100.00", home.getId(), null, 10, next.toString(), null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.countsForPreviousMonth").value(true));
        List<Map<String, Object>> rows = occurrences("Wifi");
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).get("reference_date").toString()).isEqualTo(next.atDay(10).toString());
        assertThat(rows.get(0).get("planning_month")).isEqualTo(current.toString());
        assertThat(rows.get(1).get("planning_month")).isEqualTo(next.toString());

        String card = mockMvc.perform(json(post("/api/v1/credit-cards"), token1,
                        "{\"name\":\"Cartão 178\",\"bank\":\"NUBANK\",\"lastFourDigits\":\"1378\",\"creditLimit\":3000.00,\"dueDay\":10,\"closingDaysBeforeDue\":7}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long cardId = Long.parseLong(card.replaceAll("(?s).*\"accountId\":(\\d+).*", "$1"));
        create(previousMonth(body("EXPENSE", "Streaming 178", "39.90", home.getId(), cardId, 12, null, null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.countsForPreviousMonth").value(false));
    }

    @Test
    @DisplayName("Boleto (#178): usa o teto do mês escolhido e trocar o mês recalcula os dois")
    void billUsesChosenMonthBudget() throws Exception {
        for (YearMonth month : List.of(current, next)) {
            mockMvc.perform(json(post("/api/v1/budgets"), token1, "{\"categoryId\":" + home.getId()
                    + ",\"referenceMonth\":\"" + month + "\",\"limitAmount\":100.00}"));
        }
        String bill = "{\"type\":\"EXPENSE\",\"description\":\"Boleto\",\"amount\":100.00,\"referenceDate\":\"" + next.atDay(10)
                + "\",\"categoryId\":" + home.getId() + ",\"status\":\"PENDING\",\"planningMonth\":\"%s\"}";
        String saved = mockMvc.perform(json(post("/api/v1/transactions"), token1, bill.formatted(current)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.referenceDate").value(next.atDay(10).toString()))
                .andExpect(jsonPath("$.planningMonth").value(current.toString()))
                .andReturn().getResponse().getContentAsString();
        long id = Long.parseLong(saved.replaceAll("(?s)^\\{\"id\":(\\d+).*", "$1"));
        assertThat(alertStatus(current)).isNotEqualTo("NORMAL");
        assertThat(alertStatus(next)).isIn("NORMAL", null);

        mockMvc.perform(json(put("/api/v1/transactions/" + id), token1, bill.formatted(next))).andExpect(status().isOk());
        assertThat(alertStatus(current)).isEqualTo("NORMAL");
        assertThat(alertStatus(next)).isNotEqualTo("NORMAL");
    }

    private String alertStatus(YearMonth month) {
        return jdbc.queryForList("SELECT alert_status FROM category_alerts WHERE category_id = ? AND reference_month = ?",
                String.class, home.getId(), month.toString()).stream().findFirst().orElse(null);
    }

    private static String previousMonth(String body) {
        return body.substring(0, body.length() - 1) + ",\"countsForPreviousMonth\":true}";
    }

    private ResultActions create(String body) throws Exception {
        return mockMvc.perform(json(post("/api/v1/recurring-transactions"), token1, body));
    }

    private String body(String type, String description, String amount, Long categoryId, Long accountId,
                        int day, String startMonth, String endMonth) {
        return "{\"type\":\"" + type + "\",\"description\":\"" + description + "\",\"amount\":" + amount
                + ",\"categoryId\":" + categoryId
                + (accountId != null ? ",\"financialAccountId\":" + accountId : "")
                + ",\"dayOfMonth\":" + day
                + (startMonth != null ? ",\"startMonth\":\"" + startMonth + "\"" : "")
                + (endMonth != null ? ",\"endMonth\":\"" + endMonth + "\"" : "") + "}";
    }

    private List<Map<String, Object>> occurrences(String description) {
        return jdbc.queryForList("""
                SELECT id, amount, reference_date, planning_month, recurrence_month, transaction_status, payment_method
                FROM transactions WHERE user_id = ? AND description = ? AND recurring_transaction_id IS NOT NULL
                ORDER BY recurrence_month
                """, user1.getId(), description);
    }

    private RecurringTransaction recurring() {
        Long id = jdbc.queryForObject("SELECT id FROM recurring_transactions WHERE user_id = ? ORDER BY id LIMIT 1", Long.class, user1.getId());
        RecurringTransaction r = new RecurringTransaction();
        r.setId(id);
        r.setDayOfMonth(jdbc.queryForObject("SELECT day_of_month FROM recurring_transactions WHERE id = ?", Integer.class, id));
        r.setStartMonth(jdbc.queryForObject("SELECT start_month FROM recurring_transactions WHERE id = ?", String.class, id));
        return r;
    }

    private long idOf(ResultActions result) throws Exception {
        String body = result.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return Long.parseLong(body.replaceAll("(?s)^\\{\"id\":(\\d+).*", "$1"));
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, String token, String body) {
        return builder.contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private User createUser(String prefix) {
        return userRepository.saveAndFlush(User.builder()
                .name("Usuário " + prefix)
                .email(prefix + "." + System.nanoTime() + "@recurring-test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());
    }
}
