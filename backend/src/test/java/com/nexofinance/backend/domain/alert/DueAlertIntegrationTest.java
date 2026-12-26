package com.nexofinance.backend.domain.alert;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Avisos de vencimento (Issue #129). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DueAlertIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TokenService tokenService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private InvoiceService invoiceService;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ObjectMapper mapper;

    private User user1;
    private User user2;
    private String token1;
    private String token2;
    private Category bills;
    private LocalDate today;

    @BeforeEach
    void setUp() {
        user1 = createUser("due1");
        user2 = createUser("due2");
        token1 = "Bearer " + tokenService.generateToken(user1);
        token2 = "Bearer " + tokenService.generateToken(user2);
        bills = categoryRepository.saveAndFlush(Category.builder().user(user1).name("Contas venc").type(CategoryType.EXPENSE).active(true).build());
        today = invoiceService.billingToday();
    }

    @AfterEach
    void cleanUp() {
        for (User user : List.of(user1, user2)) {
            Long id = user.getId();
            jdbc.update("DELETE FROM due_alert_reads WHERE user_id = ?", id);
            jdbc.update("DELETE FROM invoice_payments WHERE user_id = ?", id);
            jdbc.update("DELETE FROM card_invoices WHERE user_id = ?", id);
            jdbc.update("DELETE FROM category_alerts WHERE user_id = ?", id);
            jdbc.update("DELETE FROM category_budgets WHERE user_id = ?", id);
            jdbc.update("DELETE FROM budget_months WHERE user_id = ?", id);
            jdbc.update("DELETE FROM transactions WHERE refund_of_id IS NOT NULL AND user_id = ?", id);
            jdbc.update("DELETE FROM transactions WHERE user_id = ?", id);
            jdbc.update("DELETE FROM credit_cards WHERE financial_account_id IN (SELECT id FROM financial_accounts WHERE user_id = ?)", id);
            jdbc.update("DELETE FROM financial_accounts WHERE user_id = ?", id);
            jdbc.update("DELETE FROM categories WHERE user_id = ?", id);
            jdbc.update("DELETE FROM users WHERE id = ?", id);
        }
    }

    @Test
    @DisplayName("Contas a pagar: avisa até 3 dias antes e as vencidas; some ao pagar; lido volta quando vence")
    void bills() throws Exception {
        long checking = createAccount("Conta venc");
        long soon = transaction("Luz", "120.00", today.plusDays(2), "PENDING", checking);
        long late = transaction("Água", "80.00", today.minusDays(5), "PENDING", checking);
        long noAccount = transaction("Boleto", "50.00", today, "PENDING", null);
        transaction("Internet", "99.00", today.plusDays(4), "PENDING", checking);
        transaction("Aluguel", "1500.00", today.minusDays(1), "PAID", checking);

        List<JsonNode> list = alerts(token1);
        assertThat(list).extracting(a -> a.get("referenceId").asLong()).containsExactly(late, noAccount, soon);
        JsonNode lateAlert = list.get(0);
        assertThat(lateAlert.get("kind").asString()).isEqualTo("BILL");
        assertThat(lateAlert.get("stage").asString()).isEqualTo("OVERDUE");
        assertThat(lateAlert.get("daysUntilDue").asLong()).isEqualTo(-5);
        assertThat(lateAlert.get("title").asString()).isEqualTo("Água");
        assertThat(list.get(2).get("stage").asString()).isEqualTo("SOON");
        assertThat(list.get(2).get("daysUntilDue").asLong()).isEqualTo(2);
        assertThat(list).allMatch(a -> !a.get("read").asBoolean());

        markRead(token1, "BILL", soon, today.plusDays(2));
        assertThat(find(alerts(token1), soon).get("read").asBoolean()).isTrue();

        // A data muda para ontem: virou "vencida", então avisa de novo.
        jdbc.update("UPDATE transactions SET reference_date = ? WHERE id = ?", java.sql.Date.valueOf(today.minusDays(1)), soon);
        JsonNode moved = find(alerts(token1), soon);
        assertThat(moved.get("stage").asString()).isEqualTo("OVERDUE");
        assertThat(moved.get("read").asBoolean()).isFalse();

        // Pagou: some.
        String body = mockMvc.perform(get("/api/v1/transactions/" + late).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andReturn().getResponse().getContentAsString();
        String paid = body.replace("\"status\":\"PENDING\"", "\"status\":\"PAID\",\"paymentDate\":\"" + today + "\"");
        mockMvc.perform(json(put("/api/v1/transactions/" + late), token1, paid)).andExpect(status().isOk());
        assertThat(alerts(token1)).extracting(a -> a.get("referenceId").asLong()).doesNotContain(late);
    }

    @Test
    @DisplayName("Fatura: avisa quando vence em até 3 dias ou venceu sem pagar, e some quando é paga")
    void invoices() throws Exception {
        int dueDay = Math.min(today.getDayOfMonth(), 28);
        long card = createCard(dueDay);
        LocalDate purchaseDate = today.minusDays(20);
        transaction("Compras", "300.00", purchaseDate, "PENDING", card);

        JsonNode invoice = invoiceWith(card, purchaseDate);
        LocalDate due = LocalDate.parse(invoice.get("dueDate").asString());
        long days = ChronoUnit.DAYS.between(today, due);
        List<JsonNode> cardAlerts = alerts(token1).stream().filter(a -> a.get("kind").asString().equals("INVOICE")).toList();

        // A compra do cartão não vira "conta a pagar"; ela entra na fatura.
        assertThat(alerts(token1)).noneMatch(a -> a.get("kind").asString().equals("BILL"));
        if (days > DueAlertService.DAYS_AHEAD || "OPEN".equals(invoice.get("status").asString())) {
            assertThat(cardAlerts).isEmpty();
            return;
        }
        assertThat(cardAlerts).hasSize(1);
        JsonNode alert = cardAlerts.get(0);
        assertThat(alert.get("title").asString()).isEqualTo("Fatura Cartão venc");
        assertThat(alert.get("amount").decimalValue()).isEqualByComparingTo("300.00");
        assertThat(alert.get("accountId").asLong()).isEqualTo(card);
        assertThat(alert.get("dueMonth").asString()).isEqualTo(invoice.get("dueMonth").asString());
        assertThat(alert.get("stage").asString()).isEqualTo(days < 0 ? "OVERDUE" : "SOON");

        // Pagou uma parte: continua, com o que falta.
        pay(card, invoice.get("dueMonth").asString(), "100.00");
        assertThat(alerts(token1).get(0).get("amount").decimalValue()).isEqualByComparingTo("200.00");
        // Pagou tudo: some.
        pay(card, invoice.get("dueMonth").asString(), "200.00");
        assertThat(alerts(token1)).isEmpty();
    }

    @Test
    @DisplayName("#188: fatura coberta pelo crédito da anterior (pagamento a mais) não gera aviso de vencimento")
    void invoiceCoveredByCreditHasNoAlert() throws Exception {
        LocalDate dueSoon = today.plusDays(2);
        if (dueSoon.getDayOfMonth() > 28) return;
        long card = createCard(dueSoon.getDayOfMonth());
        LocalDate older = today.minusDays(40);
        LocalDate recent = today.minusDays(20);
        long paidPurchase = transaction("Compra paga", "300.00", older, "PENDING", card);
        transaction("Compra coberta", "100.00", recent, "PENDING", card);
        JsonNode first = invoiceWith(card, older);
        JsonNode second = invoiceWith(card, recent);
        if (first.get("dueMonth").equals(second.get("dueMonth")) || !"CLOSED".equals(second.get("status").asString())) return;

        assertThat(alerts(token1)).anyMatch(a -> a.get("kind").asString().equals("INVOICE"));
        pay(card, first.get("dueMonth").asString(), "300.00");
        mockMvc.perform(delete("/api/v1/transactions/" + paidPurchase).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isNoContent());

        JsonNode covered = invoiceWith(card, recent);
        assertThat(covered.get("remainingAmount").decimalValue()).isEqualByComparingTo("0");
        assertThat(covered.get("previousCredit").decimalValue()).isEqualByComparingTo("100.00");
        assertThat(alerts(token1)).noneMatch(a -> a.get("kind").asString().equals("INVOICE"));
    }

    @Test
    @DisplayName("Cada um vê só os seus avisos e não marca os dos outros como lidos")
    void isolation() throws Exception {
        long checking = createAccount("Conta venc");
        long mine = transaction("Luz", "120.00", today, "PENDING", checking);
        assertThat(alerts(token2)).isEmpty();
        markRead(token2, "BILL", mine, today);
        assertThat(find(alerts(token1), mine).get("read").asBoolean()).isFalse();
        mockMvc.perform(get("/api/v1/due-alerts").contextPath("/api/v1")).andExpect(status().isUnauthorized());
        mockMvc.perform(json(post("/api/v1/due-alerts/read"), token1, "{\"items\":[{\"kind\":\"OUTRO\",\"referenceId\":1,\"dueDate\":\"" + today + "\"}]}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(json(post("/api/v1/due-alerts/read"), token1, "{\"items\":[]}")).andExpect(status().isBadRequest());
    }

    private List<JsonNode> alerts(String token) throws Exception {
        String body = mockMvc.perform(get("/api/v1/due-alerts").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<JsonNode> list = new ArrayList<>();
        mapper.readTree(body).forEach(list::add);
        return list;
    }

    private JsonNode find(List<JsonNode> list, long id) {
        return list.stream().filter(a -> a.get("referenceId").asLong() == id).findFirst().orElseThrow();
    }

    private void markRead(String token, String kind, long id, LocalDate due) throws Exception {
        mockMvc.perform(json(post("/api/v1/due-alerts/read"), token,
                        "{\"items\":[{\"kind\":\"" + kind + "\",\"referenceId\":" + id + ",\"dueDate\":\"" + due + "\"}]}"))
                .andExpect(status().isNoContent());
    }

    private JsonNode invoiceWith(long card, LocalDate date) throws Exception {
        String body = mockMvc.perform(get("/api/v1/credit-cards/" + card + "/invoices").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        for (JsonNode invoice : mapper.readTree(body)) {
            LocalDate from = LocalDate.parse(invoice.get("purchasesFrom").asString());
            LocalDate until = LocalDate.parse(invoice.get("purchasesUntil").asString());
            if (!date.isBefore(from) && !date.isAfter(until)) return invoice;
        }
        throw new AssertionError("Fatura não encontrada");
    }

    private void pay(long card, String dueMonth, String amount) throws Exception {
        mockMvc.perform(json(post("/api/v1/credit-cards/" + card + "/invoices/" + dueMonth + "/payments"), token1,
                        "{\"amount\":" + amount + ",\"paymentDate\":\"" + today + "\"}"))
                .andExpect(status().isCreated());
    }

    private long transaction(String desc, String amount, LocalDate date, String status, Long accountId) throws Exception {
        String body = mockMvc.perform(json(post("/api/v1/transactions"), token1, "{\"type\":\"EXPENSE\",\"description\":\"" + desc + "\",\"amount\":" + amount
                        + ",\"referenceDate\":\"" + date + "\"" + ("PAID".equals(status) ? ",\"paymentDate\":\"" + date + "\"" : "")
                        + ",\"categoryId\":" + bills.getId() + (accountId != null ? ",\"financialAccountId\":" + accountId : "")
                        + ",\"status\":\"" + status + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return mapper.readTree(body).get("id").asLong();
    }

    private long createAccount(String name) throws Exception {
        String body = mockMvc.perform(json(post("/api/v1/accounts"), token1, "{\"name\":\"" + name + "\",\"type\":\"CHECKING\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return mapper.readTree(body).get("id").asLong();
    }

    private long createCard(int dueDay) throws Exception {
        String body = mockMvc.perform(json(post("/api/v1/credit-cards"), token1,
                        "{\"name\":\"Cartão venc\",\"bank\":\"NUBANK\",\"lastFourDigits\":\"2468\",\"creditLimit\":3000.00,\"dueDay\":" + dueDay + ",\"closingDaysBeforeDue\":7}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return mapper.readTree(body).get("accountId").asLong();
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, String token, String body) {
        return builder.contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private User createUser(String prefix) {
        return userRepository.saveAndFlush(User.builder()
                .name("Usuário " + prefix)
                .email(prefix + "." + System.nanoTime() + "@due-test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());
    }
}
