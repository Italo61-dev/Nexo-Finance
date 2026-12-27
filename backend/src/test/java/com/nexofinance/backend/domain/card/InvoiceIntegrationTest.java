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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Invoices and payments (Issue #105), including the mandatory example of #86:
 * card closing on 20/06 and due on 01/07 (due day 1, closing 11 days before).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class InvoiceIntegrationTest {

    private static final String CARD = """
            {"name":"Cartão fatura","bank":"NUBANK","lastFourDigits":"1234","creditLimit":5000.00,"dueDay":1,"closingDaysBeforeDue":%d}
            """;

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

    private String token1;
    private String token2;
    private Category food;
    private long accountId;

    @BeforeEach
    void setUp() throws Exception {
        User user1 = createUser("invoice1");
        token1 = "Bearer " + tokenService.generateToken(user1);
        token2 = "Bearer " + tokenService.generateToken(createUser("invoice2"));
        food = categoryRepository.save(Category.builder().user(user1).name("Alimentação fatura").type(CategoryType.EXPENSE).active(true).build());
        String body = mockMvc.perform(json(post("/api/v1/credit-cards"), token1, CARD.formatted(11)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        accountId = Long.parseLong(body.replaceAll("(?s).*\"accountId\":(\\d+).*", "$1"));
    }

    @Test
    @DisplayName("Exemplo obrigatório da #86: compras de 19/06 e 21/06 em faturas diferentes, e pagar não desconta o teto de novo")
    void mandatoryExample() throws Exception {
        purchase("2026-06-19", "100.00").andExpect(jsonPath("$.planningMonth").value("2026-06"));
        purchase("2026-06-21", "100.00")
                .andExpect(jsonPath("$.planningMonth").value("2026-07"))
                .andExpect(jsonPath("$.referenceDate").value("2026-06-21"));
        mockMvc.perform(json(post("/api/v1/budgets"), token1,
                        "{\"categoryId\":" + food.getId() + ",\"referenceMonth\":\"2026-07\",\"limitAmount\":800.00}"))
                .andExpect(status().isCreated());

        invoices()
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-07')].closingDate").value("2026-06-20"))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-07')].dueDate").value("2026-07-01"))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-07')].totalAmount").value(100.00))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-07')].planningMonth").value("2026-06"))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-08')].purchasesFrom").value("2026-06-20"))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-08')].totalAmount").value(100.00))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-08')].planningMonth").value("2026-07"))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-08')].status").value("CLOSED"));

        julyBudget().andExpect(jsonPath("$[0].remainingAmount").value(700.00));

        pay("2026-08", "100.00", "2026-08-03")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.invoice.status").value("PAID"))
                .andExpect(jsonPath("$.invoice.remainingAmount").value(0))
                .andExpect(jsonPath("$.purchases[0].referenceDate").value("2026-06-21"))
                .andExpect(jsonPath("$.payments[0].amount").value(100.00));

        // O pagamento não é lançamento: o teto de julho continua com R$ 700
        julyBudget()
                .andExpect(jsonPath("$[0].spentAmount").value(100.00))
                .andExpect(jsonPath("$[0].remainingAmount").value(700.00));
    }

    @Test
    @DisplayName("Pagamento parcial deixa a fatura fechada; quitar marca como paga; não passa do que falta")
    void partialPayment() throws Exception {
        purchase("2026-06-19", "100.00");

        pay("2026-07", "40.00", "2026-07-01")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.invoice.status").value("CLOSED"))
                .andExpect(jsonPath("$.invoice.overdue").value(true))
                .andExpect(jsonPath("$.invoice.remainingAmount").value(60.00));
        pay("2026-07", "70.00", "2026-07-02").andExpect(status().isBadRequest());
        String body = pay("2026-07", "60.00", "2026-07-02")
                .andExpect(jsonPath("$.invoice.status").value("PAID"))
                .andReturn().getResponse().getContentAsString();
        pay("2026-07", "1.00", "2026-07-02").andExpect(status().isBadRequest());

        // Desfazer o último pagamento volta para fechada
        long paymentId = Long.parseLong(body.replaceAll("(?s).*\"payments\":\\[.*\"id\":(\\d+),\"amount\":60.00.*", "$1"));
        mockMvc.perform(delete("/api/v1/credit-cards/" + accountId + "/invoices/payments/" + paymentId)
                        .contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isNoContent());
        invoices().andExpect(jsonPath("$[?(@.dueMonth == '2026-07')].status").value("CLOSED"));
    }

    @Test
    @DisplayName("Pagamento antecipado mantém a fatura aberta; não paga fatura futura nem com data futura")
    void earlyPayment() throws Exception {
        LocalDate today = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
        String openMonth = invoiceMonthOpenToday();
        purchase(today.toString(), "50.00");

        pay(openMonth, "20.00", today.toString())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.invoice.status").value("OPEN"))
                .andExpect(jsonPath("$.invoice.current").value(true))
                .andExpect(jsonPath("$.invoice.paidAmount").value(20.00))
                .andExpect(jsonPath("$.invoice.remainingAmount").value(30.00));
        pay(openMonth, "10.00", today.plusDays(1).toString()).andExpect(status().isBadRequest());

        String upcoming = java.time.YearMonth.parse(openMonth).plusMonths(1).toString();
        pay(upcoming, "10.00", today.toString()).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Mudar o fechamento não altera a fatura aberta com compras; vale para as próximas e move as compras futuras")
    void settingsChangeKeepsOpenInvoice() throws Exception {
        purchase(LocalDate.now(ZoneId.of("America/Sao_Paulo")).toString(), "10.00");
        String openMonth = invoiceMonthOpenToday();
        String openClosing = mockMvc.perform(get("/api/v1/credit-cards/" + accountId + "/invoices").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andReturn().getResponse().getContentAsString()
                .replaceAll("(?s).*\"dueMonth\":\"" + openMonth + "\",\"purchasesFrom\":\"[^\"]+\",\"purchasesUntil\":\"[^\"]+\",\"closingDate\":\"([^\"]+)\".*", "$1");
        String nextMonth = java.time.YearMonth.parse(openMonth).plusMonths(1).toString();
        LocalDate nextDue = BillingCycleTestDates.dueDate(java.time.YearMonth.parse(nextMonth), 1);
        // Compra futura entre o fechamento antigo (11 dias antes) e o novo (5 dias antes)
        LocalDate futurePurchase = nextDue.minusDays(8);
        String txBody = purchase(futurePurchase.toString(), "30.00")
                .andReturn().getResponse().getContentAsString();
        long txId = Long.parseLong(txBody.replaceAll("(?s)^\\{\"id\":(\\d+).*", "$1"));

        // Antes da mudança, a compra cai depois do fechamento da próxima fatura
        invoices().andExpect(jsonPath("$[?(@.dueMonth == '" + nextMonth + "')].totalAmount").value(0.0));

        mockMvc.perform(json(put("/api/v1/credit-cards/" + accountId), token1, CARD.formatted(5)))
                .andExpect(status().isOk());

        invoices()
                .andExpect(jsonPath("$[?(@.dueMonth == '" + openMonth + "')].closingDate").value(openClosing))
                .andExpect(jsonPath("$[?(@.dueMonth == '" + nextMonth + "')].closingDate").value(nextDue.minusDays(5).toString()))
                .andExpect(jsonPath("$[?(@.dueMonth == '" + nextMonth + "')].totalAmount").value(30.00));
        mockMvc.perform(get("/api/v1/transactions/" + txId).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$.planningMonth").value(java.time.YearMonth.from(nextDue.minusDays(5)).toString()));
    }

    @Test
    @DisplayName("#184: fatura aberta sem compras segue o novo vencimento ao salvar, sem buracos entre as faturas")
    void emptyOpenInvoiceFollowsNewSettings() throws Exception {
        LocalDate today = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
        purchase(today.minusMonths(2).toString(), "40.00");
        JsonNode before = currentInvoice();
        List<JsonNode> closedBefore = closedInvoices();

        JsonNode preview = preview(15, 5);
        org.assertj.core.api.Assertions.assertThat(preview.get("currentKept").asBoolean()).isFalse();
        JsonNode promised = preview.get("cycles").get(0);

        mockMvc.perform(json(put("/api/v1/credit-cards/" + accountId), token1, settings(15, 5))).andExpect(status().isOk());

        JsonNode open = currentInvoice();
        LocalDate due = LocalDate.parse(open.get("dueDate").asString());
        LocalDate closing = LocalDate.parse(open.get("closingDate").asString());
        org.assertj.core.api.Assertions.assertThat(due).isEqualTo(BillingCycleTestDates.dueDate(java.time.YearMonth.from(due), 15));
        org.assertj.core.api.Assertions.assertThat(closing).isEqualTo(due.minusDays(5)).isAfter(today);
        org.assertj.core.api.Assertions.assertThat(open.get("purchasesFrom").asString()).isEqualTo(before.get("purchasesFrom").asString());
        // O resumo, a tela do cartão e o novo lançamento mostram a mesma data
        org.assertj.core.api.Assertions.assertThat(promised.get("dueDate").asString()).isEqualTo(due.toString());
        org.assertj.core.api.Assertions.assertThat(promised.get("closingDate").asString()).isEqualTo(closing.toString());
        org.assertj.core.api.Assertions.assertThat(read(get("/api/v1/credit-cards/" + accountId + "/cycle").param("date", today.toString()))
                .get("dueDate").asString()).isEqualTo(due.toString());
        org.assertj.core.api.Assertions.assertThat(read(get("/api/v1/credit-cards/" + accountId))
                .get("openCycle").get("dueDate").asString()).isEqualTo(due.toString());
        org.assertj.core.api.Assertions.assertThat(closedInvoices()).isEqualTo(closedBefore);
        assertContiguous();
    }

    @Test
    @DisplayName("#184: fatura aberta com compras mantém vencimento, fechamento e compras; o novo dia vale na seguinte")
    void openInvoiceWithPurchasesKeepsDates() throws Exception {
        LocalDate today = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
        purchase(today.toString(), "25.00");
        JsonNode before = currentInvoice();

        JsonNode preview = preview(15, 5);
        org.assertj.core.api.Assertions.assertThat(preview.get("currentKept").asBoolean()).isTrue();
        org.assertj.core.api.Assertions.assertThat(preview.get("cycles").get(0).get("dueDate").asString()).isEqualTo(before.get("dueDate").asString());
        JsonNode promisedNext = preview.get("cycles").get(1);

        mockMvc.perform(json(put("/api/v1/credit-cards/" + accountId), token1, settings(15, 5))).andExpect(status().isOk());

        // Reabrir a edição sem mudar o vencimento não avisa de novo, mesmo com a aberta ainda nas datas antigas
        org.assertj.core.api.Assertions.assertThat(preview(15, 5).get("currentKept").asBoolean()).isFalse();
        org.assertj.core.api.Assertions.assertThat(preview(15, 5).get("cycles").get(0).get("dueDate").asString()).isEqualTo(before.get("dueDate").asString());

        JsonNode open = currentInvoice();
        for (String field : List.of("dueMonth", "purchasesFrom", "closingDate", "dueDate", "totalAmount", "purchaseCount")) {
            org.assertj.core.api.Assertions.assertThat(open.get(field)).as(field).isEqualTo(before.get(field));
        }
        JsonNode next = read(get("/api/v1/credit-cards/" + accountId + "/cycles").param("count", "2")).get(1);
        LocalDate nextDue = LocalDate.parse(next.get("dueDate").asString());
        org.assertj.core.api.Assertions.assertThat(nextDue).isEqualTo(BillingCycleTestDates.dueDate(java.time.YearMonth.from(nextDue), 15));
        org.assertj.core.api.Assertions.assertThat(next.get("purchasesFrom").asString()).isEqualTo(open.get("closingDate").asString());
        org.assertj.core.api.Assertions.assertThat(promisedNext.get("dueDate").asString()).isEqualTo(nextDue.toString());
        assertContiguous();
    }

    @Test
    @DisplayName("#184: prévia de configuração só vale para o dono do cartão")
    void previewIsolation() throws Exception {
        mockMvc.perform(get("/api/v1/credit-cards/" + accountId + "/cycles/preview").param("dueDay", "15").param("closingDaysBeforeDue", "5")
                        .contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token2))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/credit-cards/" + accountId + "/cycles/preview").param("dueDay", "40").param("closingDaysBeforeDue", "5")
                        .contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Faturas e pagamentos de outro usuário não aparecem nem podem ser alterados")
    void isolation() throws Exception {
        purchase("2026-06-19", "100.00");
        mockMvc.perform(get("/api/v1/credit-cards/" + accountId + "/invoices").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token2))
                .andExpect(status().isNotFound());
        mockMvc.perform(json(post("/api/v1/credit-cards/" + accountId + "/invoices/2026-07/payments"), token2,
                        "{\"amount\":10.00,\"paymentDate\":\"2026-07-01\"}"))
                .andExpect(status().isNotFound());
        String body = pay("2026-07", "10.00", "2026-07-01").andReturn().getResponse().getContentAsString();
        long paymentId = Long.parseLong(body.replaceAll("(?s).*\"payments\":\\[\\{\"id\":(\\d+).*", "$1"));
        mockMvc.perform(delete("/api/v1/credit-cards/" + accountId + "/invoices/payments/" + paymentId)
                        .contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token2))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/credit-cards/" + accountId + "/invoices").contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("#188: pagou R$ 300 e estornou a compra: a sobra vira crédito e desconta das faturas seguintes")
    void overpaymentBecomesCreditForNextInvoices() throws Exception {
        long id = idOf(purchase("2026-06-10", "300.00"));
        pay("2026-07", "300.00", "2026-07-01").andExpect(status().isCreated());
        mockMvc.perform(json(post("/api/v1/transactions/" + id + "/refunds"), token1, "{\"amount\":300.00,\"refundDate\":\"2026-06-15\"}"))
                .andExpect(status().isCreated());
        purchase("2026-07-05", "100.00");
        purchase("2026-08-05", "250.00");

        invoices()
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-07')].status").value("PAID"))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-07')].totalAmount").value(0.0))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-07')].creditLeft").value(300.00))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-08')].previousCredit").value(100.00))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-08')].remainingAmount").value(0.0))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-08')].status").value("PAID"))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-08')].creditLeft").value(200.00))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-09')].previousCredit").value(200.00))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-09')].remainingAmount").value(50.00))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-09')].creditLeft").value(0.0));
        pay("2026-08", "1.00", "2026-08-01")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Esta fatura não tem valor a pagar."));
        pay("2026-09", "50.01", "2026-09-01").andExpect(status().isBadRequest());
        // Limite e faturas batem: R$ 50 a pagar, R$ 50 do limite usados.
        mockMvc.perform(get("/api/v1/credit-cards/" + accountId).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$.usedLimit").value(50.00))
                .andExpect(jsonPath("$.availableLimit").value(4950.00));
    }

    @Test
    @DisplayName("#188: excluir a compra paga gera crédito; apagar o pagamento desfaz o crédito")
    void deletingPaidPurchaseAndUndoingPayment() throws Exception {
        long id = idOf(purchase("2026-06-10", "300.00"));
        String body = pay("2026-07", "300.00", "2026-07-01").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        mockMvc.perform(delete("/api/v1/transactions/" + id).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isNoContent());
        purchase("2026-07-05", "100.00");

        invoices()
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-07')].creditLeft").value(300.00))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-08')].previousCredit").value(100.00))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-08')].remainingAmount").value(0.0))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-08')].creditLeft").value(200.00));

        long paymentId = Long.parseLong(body.replaceAll("(?s).*\"payments\":\\[\\{\"id\":(\\d+).*", "$1"));
        mockMvc.perform(delete("/api/v1/credit-cards/" + accountId + "/invoices/payments/" + paymentId)
                        .contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isNoContent());
        invoices()
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-07')].creditLeft").value(0.0))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-08')].previousCredit").value(0.0))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-08')].remainingAmount").value(100.00))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-08')].status").value("CLOSED"));
    }

    private String settings(int dueDay, int closingDays) {
        return CARD.replace("\"dueDay\":1,", "\"dueDay\":" + dueDay + ",").formatted(closingDays);
    }

    private JsonNode read(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request) throws Exception {
        String body = mockMvc.perform(request.contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body);
    }

    private JsonNode preview(int dueDay, int closingDays) throws Exception {
        return read(get("/api/v1/credit-cards/" + accountId + "/cycles/preview")
                .param("dueDay", String.valueOf(dueDay)).param("closingDaysBeforeDue", String.valueOf(closingDays)));
    }

    private List<JsonNode> invoiceList() throws Exception {
        List<JsonNode> list = new java.util.ArrayList<>();
        read(get("/api/v1/credit-cards/" + accountId + "/invoices")).forEach(list::add);
        return list;
    }

    private JsonNode currentInvoice() throws Exception {
        return invoiceList().stream().filter(invoice -> invoice.get("current").asBoolean()).findFirst().orElseThrow();
    }

    private List<JsonNode> closedInvoices() throws Exception {
        return invoiceList().stream().filter(invoice -> !"OPEN".equals(invoice.get("status").asString())).toList();
    }

    /** Cada fatura começa no dia em que a anterior fecha: nenhum dia fica de fora nem em duas faturas. */
    private void assertContiguous() throws Exception {
        List<JsonNode> list = invoiceList();
        for (int i = 1; i < list.size(); i++) {
            org.assertj.core.api.Assertions.assertThat(list.get(i).get("purchasesFrom")).isEqualTo(list.get(i - 1).get("closingDate"));
        }
    }

    private long idOf(ResultActions result) throws Exception {
        return Long.parseLong(result.andReturn().getResponse().getContentAsString().replaceAll("(?s)^\\{\"id\":(\\d+).*", "$1"));
    }

    private String invoiceMonthOpenToday() throws Exception {
        return invoices().andReturn().getResponse().getContentAsString()
                .replaceAll("(?s).*\"dueMonth\":\"([0-9-]+)\"[^}]*\"current\":true.*", "$1");
    }

    private ResultActions purchase(String date, String amount) throws Exception {
        return mockMvc.perform(json(post("/api/v1/transactions"), token1,
                        "{\"type\":\"EXPENSE\",\"description\":\"Compra\",\"amount\":" + amount + ",\"referenceDate\":\"" + date
                                + "\",\"categoryId\":" + food.getId() + ",\"financialAccountId\":" + accountId + ",\"status\":\"PAID\"}"))
                .andExpect(status().isCreated());
    }

    private ResultActions pay(String dueMonth, String amount, String date) throws Exception {
        return mockMvc.perform(json(post("/api/v1/credit-cards/" + accountId + "/invoices/" + dueMonth + "/payments"), token1,
                "{\"amount\":" + amount + ",\"paymentDate\":\"" + date + "\"}"));
    }

    private ResultActions invoices() throws Exception {
        return mockMvc.perform(get("/api/v1/credit-cards/" + accountId + "/invoices").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk());
    }

    private ResultActions julyBudget() throws Exception {
        return mockMvc.perform(get("/api/v1/budgets").param("month", "2026-07").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk());
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder json(
            org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder builder, String token, String body) {
        return builder.contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private User createUser(String prefix) {
        return userRepository.save(User.builder()
                .name("Usuário " + prefix)
                .email(prefix + "." + System.nanoTime() + "@invoice-test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());
    }

    /** Due dates as the app computes them, to keep the settings test independent of today's date. */
    static final class BillingCycleTestDates {
        static LocalDate dueDate(java.time.YearMonth month, int day) {
            return new BillingCycleCalculator(new BusinessDayCalendar()).dueDate(month, day);
        }
    }
}
