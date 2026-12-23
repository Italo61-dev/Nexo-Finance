package com.nexofinance.backend.domain.transfer;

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
import java.time.YearMonth;
import java.util.List;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Transferência entre contas (Issue #127). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AccountTransferIntegrationTest {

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
    private LocalDate today;
    private long checking;
    private long savings;

    @BeforeEach
    void setUp() throws Exception {
        user1 = createUser("tr1");
        user2 = createUser("tr2");
        token1 = "Bearer " + tokenService.generateToken(user1);
        token2 = "Bearer " + tokenService.generateToken(user2);
        today = invoiceService.billingToday();
        checking = account(token1, "Corrente", "CHECKING", "1000.00");
        savings = account(token1, "Poupança", "SAVINGS", "200.00");
    }

    @AfterEach
    void cleanUp() {
        for (User user : List.of(user1, user2)) {
            Long id = user.getId();
            jdbc.update("DELETE FROM account_transfers WHERE user_id = ?", id);
            jdbc.update("DELETE FROM invoice_payments WHERE user_id = ?", id);
            jdbc.update("DELETE FROM card_invoices WHERE user_id = ?", id);
            jdbc.update("DELETE FROM category_alerts WHERE user_id = ?", id);
            jdbc.update("DELETE FROM category_budgets WHERE user_id = ?", id);
            jdbc.update("DELETE FROM budget_months WHERE user_id = ?", id);
            jdbc.update("DELETE FROM transactions WHERE user_id = ?", id);
            jdbc.update("DELETE FROM credit_cards WHERE financial_account_id IN (SELECT id FROM financial_accounts WHERE user_id = ?)", id);
            jdbc.update("DELETE FROM financial_accounts WHERE user_id = ?", id);
            jdbc.update("DELETE FROM categories WHERE user_id = ?", id);
            jdbc.update("DELETE FROM users WHERE id = ?", id);
        }
    }

    @Test
    @DisplayName("A origem cai e o destino sobe no mesmo valor; totais do mês e tetos não mudam")
    void movesBalanceOnly() throws Exception {
        Category food = categoryRepository.saveAndFlush(Category.builder().user(user1).name("Mercado transf").type(CategoryType.EXPENSE).active(true).build());
        String month = YearMonth.from(today).toString();
        mockMvc.perform(json(post("/api/v1/budgets"), token1, "{\"categoryId\":" + food.getId() + ",\"referenceMonth\":\"" + month + "\",\"limitAmount\":500.00}"))
                .andExpect(status().isCreated());
        String summaryBefore = summary(month);

        transfer(token1, checking, savings, "300.00", today, "Guardar")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fromAccountName").value("Corrente"))
                .andExpect(jsonPath("$.toAccountName").value("Poupança"))
                .andExpect(jsonPath("$.description").value("Guardar"));

        balances(700.00, 500.00);
        org.assertj.core.api.Assertions.assertThat(summary(month)).isEqualTo(summaryBefore);
        mockMvc.perform(get("/api/v1/transactions?month=" + month).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$.content", hasSize(0)));
        mockMvc.perform(get("/api/v1/transfers?month=" + month).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].amount").value(300.00));
        mockMvc.perform(get("/api/v1/transfers?month=" + YearMonth.from(today).minusMonths(1)).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    @DisplayName("Editar e excluir mexem na transferência inteira")
    void editAndDelete() throws Exception {
        long wallet = account(token1, "Dinheiro", "WALLET", null);
        long id = idOf(transfer(token1, checking, savings, "300.00", today, null).andExpect(status().isCreated()));

        mockMvc.perform(json(put("/api/v1/transfers/" + id), token1, body(checking, wallet, "100.00", today, "Saque")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.toAccountName").value("Dinheiro"));
        balances(900.00, 200.00);
        mockMvc.perform(get("/api/v1/accounts/" + wallet).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$.balance").value(100.00));

        mockMvc.perform(delete("/api/v1/transfers/" + id).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isNoContent());
        balances(1000.00, 200.00);
        mockMvc.perform(delete("/api/v1/transfers/" + id).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Não transfere para a mesma conta, para cartão, com data futura nem com conta de outro usuário")
    void rulesAndIsolation() throws Exception {
        transfer(token1, checking, checking, "10.00", today, null).andExpect(status().isBadRequest());
        transfer(token1, checking, savings, "10.00", today.plusDays(1), null).andExpect(status().isBadRequest());
        transfer(token1, checking, savings, "0", today, null).andExpect(status().isBadRequest());

        String card = mockMvc.perform(json(post("/api/v1/credit-cards"), token1,
                        "{\"name\":\"Cartão transf\",\"bank\":\"NUBANK\",\"lastFourDigits\":\"1357\",\"creditLimit\":3000.00,\"dueDay\":10,\"closingDaysBeforeDue\":7}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long cardId = Long.parseLong(card.replaceAll("(?s).*\"accountId\":(\\d+).*", "$1"));
        transfer(token1, checking, cardId, "10.00", today, null).andExpect(status().isBadRequest());

        long other = account(token2, "Conta do 2", "CHECKING", "50.00");
        transfer(token1, checking, other, "10.00", today, null).andExpect(status().isNotFound());
        transfer(token2, checking, other, "10.00", today, null).andExpect(status().isNotFound());

        long id = idOf(transfer(token1, checking, savings, "10.00", today, null).andExpect(status().isCreated()));
        mockMvc.perform(get("/api/v1/transfers").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token2))
                .andExpect(jsonPath("$", hasSize(0)));
        mockMvc.perform(json(put("/api/v1/transfers/" + id), token2, body(checking, savings, "1.00", today, null)))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/transfers/" + id).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token2))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/accounts/" + savings + "/permanent").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isConflict());
        balances(990.00, 210.00);
    }

    private void balances(double checkingBalance, double savingsBalance) throws Exception {
        mockMvc.perform(get("/api/v1/accounts").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$[?(@.id == " + checking + ")].balance").value(contains(checkingBalance)))
                .andExpect(jsonPath("$[?(@.id == " + savings + ")].balance").value(contains(savingsBalance)));
    }

    private String summary(String month) throws Exception {
        return mockMvc.perform(get("/api/v1/budgets/summary?month=" + month).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private ResultActions transfer(String token, long from, long to, String amount, LocalDate date, String description) throws Exception {
        return mockMvc.perform(json(post("/api/v1/transfers"), token, body(from, to, amount, date, description)));
    }

    private String body(long from, long to, String amount, LocalDate date, String description) {
        return "{\"fromAccountId\":" + from + ",\"toAccountId\":" + to + ",\"amount\":" + amount + ",\"transferDate\":\"" + date + "\""
                + (description != null ? ",\"description\":\"" + description + "\"" : "") + "}";
    }

    private long account(String token, String name, String type, String currentBalance) throws Exception {
        String body = mockMvc.perform(json(post("/api/v1/accounts"), token, "{\"name\":\"" + name + "\",\"type\":\"" + type + "\""
                        + (currentBalance != null ? ",\"currentBalance\":" + currentBalance : "") + "}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return Long.parseLong(body.replaceAll("(?s)^\\{\"id\":(\\d+).*", "$1"));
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
                .email(prefix + "." + System.nanoTime() + "@transfer-test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());
    }
}
