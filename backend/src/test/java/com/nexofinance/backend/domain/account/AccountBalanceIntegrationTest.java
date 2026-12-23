package com.nexofinance.backend.domain.account;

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

import java.time.LocalDate;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Saldo das contas e limite do cartão (Issue #126). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AccountBalanceIntegrationTest {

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

    private User user1;
    private User user2;
    private String token1;
    private String token2;
    private Category food;
    private Category salary;
    private LocalDate today;

    @BeforeEach
    void setUp() {
        user1 = createUser("bal1");
        user2 = createUser("bal2");
        token1 = "Bearer " + tokenService.generateToken(user1);
        token2 = "Bearer " + tokenService.generateToken(user2);
        food = categoryRepository.saveAndFlush(Category.builder().user(user1).name("Mercado saldo").type(CategoryType.EXPENSE).active(true).build());
        salary = categoryRepository.saveAndFlush(Category.builder().user(user1).name("Salário saldo").type(CategoryType.INCOME).active(true).build());
        today = invoiceService.billingToday();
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
            jdbc.update("DELETE FROM transactions WHERE refund_of_id IS NOT NULL AND user_id = ?", id);
            jdbc.update("DELETE FROM transactions WHERE user_id = ?", id);
            jdbc.update("DELETE FROM recurring_transactions WHERE user_id = ?", id);
            jdbc.update("DELETE FROM installment_purchases WHERE user_id = ?", id);
            jdbc.update("DELETE FROM credit_cards WHERE financial_account_id IN (SELECT id FROM financial_accounts WHERE user_id = ?)", id);
            jdbc.update("DELETE FROM financial_accounts WHERE user_id = ?", id);
            jdbc.update("DELETE FROM categories WHERE user_id = ?", id);
            jdbc.update("DELETE FROM users WHERE id = ?", id);
        }
    }

    @Test
    @DisplayName("Saldo = saldo de hoje informado + receitas pagas − despesas pagas; a pagar e canceladas não contam")
    void balanceFollowsPaidTransactions() throws Exception {
        long account = idOf(createAccount(token1, "Conta corrente", "CHECKING", "1000.00")
                .andExpect(jsonPath("$.balance").value(1000.00)));

        transaction("INCOME", "Salário", "500.00", salary.getId(), account, "PAID");
        transaction("EXPENSE", "Mercado", "200.00", food.getId(), account, "PAID");
        transaction("EXPENSE", "Conta de luz", "100.00", food.getId(), account, "PENDING");
        long canceled = transaction("EXPENSE", "Cancelada", "50.00", food.getId(), account, "PAID");
        mockMvc.perform(delete("/api/v1/transactions/" + canceled).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isNoContent());
        transaction("EXPENSE", "Sem conta", "70.00", food.getId(), null, "PAID");

        accountBalance(token1, account, 1300.00);
    }

    @Test
    @DisplayName("Ajustar saldo: o saldo vira o valor de hoje e os próximos lançamentos pagos continuam contando")
    void adjustBalance() throws Exception {
        long account = idOf(createAccount(token1, "Carteira", "WALLET", null).andExpect(jsonPath("$.balance").value(0)));
        transaction("EXPENSE", "Padaria", "30.00", food.getId(), account, "PAID");
        accountBalance(token1, account, -30.00);

        mockMvc.perform(json(put("/api/v1/accounts/" + account + "/balance"), token1, "{\"currentBalance\":250.50}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(250.50));
        transaction("EXPENSE", "Feira", "50.50", food.getId(), account, "PAID");
        accountBalance(token1, account, 200.00);

        mockMvc.perform(json(put("/api/v1/accounts/" + account + "/balance"), token1, "{\"currentBalance\":-80}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(-80.00));
    }

    @Test
    @DisplayName("Cartão: limite usado conta compras e parcelas futuras, descontando estornos e pagamentos; a conta que pagou perde o valor")
    void cardLimitAndInvoicePayment() throws Exception {
        long checking = idOf(createAccount(token1, "Conta pagadora", "CHECKING", "2000.00"));
        long card = createCard(token1);
        long purchase = transaction("EXPENSE", "Tênis", "400.00", food.getId(), card, "PENDING");
        transactionWithInstallments("Celular", "900.00", card, 3);
        mockMvc.perform(json(post("/api/v1/transactions/" + purchase + "/refunds"), token1,
                        "{\"amount\":100.00,\"refundDate\":\"" + today + "\"}"))
                .andExpect(status().isCreated());

        cardLimit(token1, card, 1200.00, 1800.00);

        String dueMonth = currentDueMonth(token1, card);
        mockMvc.perform(json(post("/api/v1/credit-cards/" + card + "/invoices/" + dueMonth + "/payments"), token1,
                        "{\"amount\":100.00,\"paymentDate\":\"" + today + "\",\"sourceAccountId\":" + checking + "}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payments[0].sourceAccountName").value("Conta pagadora"));

        cardLimit(token1, card, 1100.00, 1900.00);
        accountBalance(token1, checking, 1900.00);
        mockMvc.perform(get("/api/v1/accounts?includeInactive=true").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$[?(@.id == " + card + ")].balance").value(org.hamcrest.Matchers.contains((Object) null)));

        mockMvc.perform(json(post("/api/v1/credit-cards/" + card + "/invoices/" + dueMonth + "/payments"), token1,
                        "{\"amount\":10.00,\"paymentDate\":\"" + today + "\",\"sourceAccountId\":" + card + "}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(json(put("/api/v1/accounts/" + card + "/balance"), token1, "{\"currentBalance\":10}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(delete("/api/v1/accounts/" + checking + "/permanent").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Isolamento: ninguém vê, ajusta ou paga fatura com a conta de outro usuário")
    void isolation() throws Exception {
        long account = idOf(createAccount(token1, "Conta do 1", "CHECKING", "500.00"));
        long otherCard = createCard(token2);
        String dueMonth = currentDueMonth(token2, otherCard);

        mockMvc.perform(get("/api/v1/accounts").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token2))
                .andExpect(jsonPath("$[?(@.id == " + account + ")]").isEmpty());
        mockMvc.perform(json(put("/api/v1/accounts/" + account + "/balance"), token2, "{\"currentBalance\":1}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(json(post("/api/v1/credit-cards/" + otherCard + "/invoices/" + dueMonth + "/payments"), token2,
                        "{\"amount\":1.00,\"paymentDate\":\"" + today + "\",\"sourceAccountId\":" + account + "}"))
                .andExpect(status().is4xxClientError());
        accountBalance(token1, account, 500.00);
    }

    private ResultActions createAccount(String token, String name, String type, String currentBalance) throws Exception {
        return mockMvc.perform(json(post("/api/v1/accounts"), token, "{\"name\":\"" + name + "\",\"type\":\"" + type + "\""
                        + (currentBalance != null ? ",\"currentBalance\":" + currentBalance : "") + "}"))
                .andExpect(status().isCreated());
    }

    private long createCard(String token) throws Exception {
        String body = mockMvc.perform(json(post("/api/v1/credit-cards"), token,
                        "{\"name\":\"Cartão saldo\",\"bank\":\"NUBANK\",\"lastFourDigits\":\"2468\",\"creditLimit\":3000.00,\"dueDay\":10,\"closingDaysBeforeDue\":7}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return Long.parseLong(body.replaceAll("(?s).*\"accountId\":(\\d+).*", "$1"));
    }

    private long transaction(String type, String description, String amount, Long categoryId, Long accountId, String status) throws Exception {
        String body = mockMvc.perform(json(post("/api/v1/transactions"), token1, "{\"type\":\"" + type + "\",\"description\":\"" + description
                        + "\",\"amount\":" + amount + ",\"referenceDate\":\"" + today + "\""
                        + ("PAID".equals(status) ? ",\"paymentDate\":\"" + today + "\"" : "")
                        + ",\"categoryId\":" + categoryId
                        + (accountId != null ? ",\"financialAccountId\":" + accountId : "")
                        + ",\"status\":\"" + status + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return Long.parseLong(body.replaceAll("(?s)^\\{\"id\":(\\d+).*", "$1"));
    }

    private void transactionWithInstallments(String description, String amount, long cardId, int installments) throws Exception {
        mockMvc.perform(json(post("/api/v1/transactions"), token1, "{\"type\":\"EXPENSE\",\"description\":\"" + description
                        + "\",\"amount\":" + amount + ",\"referenceDate\":\"" + today + "\",\"categoryId\":" + food.getId()
                        + ",\"financialAccountId\":" + cardId + ",\"paymentMethod\":\"CREDIT_CARD\",\"status\":\"PENDING\",\"installments\":" + installments + "}"))
                .andExpect(status().isCreated());
    }

    private void accountBalance(String token, long accountId, double expected) throws Exception {
        mockMvc.perform(get("/api/v1/accounts/" + accountId).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(expected));
        mockMvc.perform(get("/api/v1/accounts").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$[?(@.id == " + accountId + ")].balance").value(org.hamcrest.Matchers.contains(expected)));
    }

    private void cardLimit(String token, long cardId, double used, double available) throws Exception {
        mockMvc.perform(get("/api/v1/credit-cards").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$[?(@.accountId == " + cardId + ")].usedLimit").value(org.hamcrest.Matchers.contains(used)))
                .andExpect(jsonPath("$[?(@.accountId == " + cardId + ")].availableLimit").value(org.hamcrest.Matchers.contains(available)));
        mockMvc.perform(get("/api/v1/credit-cards/" + cardId).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$.usedLimit").value(used));
    }

    private String currentDueMonth(String token, long cardId) throws Exception {
        String body = mockMvc.perform(get("/api/v1/credit-cards/" + cardId + "/invoices").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return body.replaceAll("(?s).*\"dueMonth\":\"([0-9-]+)\"[^}]*\"current\":true.*", "$1");
    }

    private long idOf(ResultActions result) throws Exception {
        String body = result.andReturn().getResponse().getContentAsString();
        return Long.parseLong(body.replaceAll("(?s)^\\{\"id\":(\\d+).*", "$1"));
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, String token, String body) {
        return builder.contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private User createUser(String prefix) {
        return userRepository.saveAndFlush(User.builder()
                .name("Usuário " + prefix)
                .email(prefix + "." + System.nanoTime() + "@balance-test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());
    }
}
