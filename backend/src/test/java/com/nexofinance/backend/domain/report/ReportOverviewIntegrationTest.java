package com.nexofinance.backend.domain.report;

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
import java.time.YearMonth;
import java.util.List;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Gráficos (Issue #128): valores batem com Lançamentos e Tetos. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ReportOverviewIntegrationTest {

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
    private Category home;
    private Category salary;
    private LocalDate today;
    private YearMonth current;

    @BeforeEach
    void setUp() {
        user1 = createUser("rep1");
        user2 = createUser("rep2");
        token1 = "Bearer " + tokenService.generateToken(user1);
        token2 = "Bearer " + tokenService.generateToken(user2);
        food = categoryRepository.saveAndFlush(Category.builder().user(user1).name("Mercado rel").type(CategoryType.EXPENSE).active(true).build());
        home = categoryRepository.saveAndFlush(Category.builder().user(user1).name("Casa rel").type(CategoryType.EXPENSE).active(true).build());
        salary = categoryRepository.saveAndFlush(Category.builder().user(user1).name("Salário rel").type(CategoryType.INCOME).active(true).build());
        today = invoiceService.billingToday();
        current = YearMonth.from(today);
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
            jdbc.update("DELETE FROM credit_cards WHERE financial_account_id IN (SELECT id FROM financial_accounts WHERE user_id = ?)", id);
            jdbc.update("DELETE FROM financial_accounts WHERE user_id = ?", id);
            jdbc.update("DELETE FROM categories WHERE user_id = ?", id);
            jdbc.update("DELETE FROM users WHERE id = ?", id);
        }
    }

    @Test
    @DisplayName("Gastos por categoria e totais do mês batem com o resumo; estorno desconta, cancelado não conta")
    void matchesSummary() throws Exception {
        transaction("INCOME", "5000.00", salary.getId(), today, "PAID", null);
        transaction("EXPENSE", "1800.00", home.getId(), today, "PAID", null);
        transaction("EXPENSE", "300.00", food.getId(), today, "PENDING", null);
        long canceled = transaction("EXPENSE", "999.00", food.getId(), today, "PAID", null);
        mockMvc.perform(delete("/api/v1/transactions/" + canceled).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isNoContent());

        long card = createCard();
        long purchase = transaction("EXPENSE", "200.00", food.getId(), today, "PENDING", card);
        mockMvc.perform(json(post("/api/v1/transactions/" + purchase + "/refunds"), "{\"amount\":50.00,\"refundDate\":\"" + today + "\"}"))
                .andExpect(status().isCreated());
        String cardMonth = jdbc.queryForObject("SELECT planning_month FROM transactions WHERE id = ?", String.class, purchase);

        mockMvc.perform(get("/api/v1/reports/overview?month=" + current).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.month").value(current.toString()))
                .andExpect(jsonPath("$.months", hasSize(6)))
                .andExpect(jsonPath("$.months[5].month").value(current.toString()))
                .andExpect(jsonPath("$.months[5].income").value(5000.00))
                .andExpect(jsonPath("$.categories[0].categoryName").value("Casa rel"))
                .andExpect(jsonPath("$.categories[0].amount").value(1800.00));

        String summary = mockMvc.perform(get("/api/v1/budgets/summary?month=" + current).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andReturn().getResponse().getContentAsString();
        String expenses = summary.replaceAll("(?s).*\"totalExpenses\":([0-9.]+).*", "$1");
        mockMvc.perform(get("/api/v1/reports/overview?month=" + current).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$.totalExpense").value(Double.parseDouble(expenses)))
                .andExpect(jsonPath("$.months[5].expense").value(Double.parseDouble(expenses)));

        double foodExpected = cardMonth.equals(current.toString()) ? 450.00 : 300.00;
        mockMvc.perform(get("/api/v1/reports/overview?month=" + current).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$.categories[1].categoryName").value("Mercado rel"))
                .andExpect(jsonPath("$.categories[1].amount").value(foodExpected));
        if (!cardMonth.equals(current.toString())) {
            mockMvc.perform(get("/api/v1/reports/overview?month=" + cardMonth).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                    .andExpect(jsonPath("$.categories[0].amount").value(150.00));
        }
    }

    @Test
    @DisplayName("Mês sem gastos: categorias vazias e meses zerados; outro usuário não vê nada")
    void emptyAndIsolation() throws Exception {
        transaction("EXPENSE", "100.00", food.getId(), today, "PAID", null);
        mockMvc.perform(get("/api/v1/reports/overview?month=" + current.minusMonths(1) + "&months=3").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$.categories", hasSize(0)))
                .andExpect(jsonPath("$.totalExpense").value(0))
                .andExpect(jsonPath("$.months", hasSize(3)))
                .andExpect(jsonPath("$.months[2].expense").value(0));
        mockMvc.perform(get("/api/v1/reports/overview").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token2))
                .andExpect(jsonPath("$.categories", hasSize(0)))
                .andExpect(jsonPath("$.months[5].expense").value(0));
        mockMvc.perform(get("/api/v1/reports/overview?months=13").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/reports/overview?month=2026-13").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/reports/overview").contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());
    }

    private long transaction(String type, String amount, Long categoryId, LocalDate date, String status, Long accountId) throws Exception {
        String body = mockMvc.perform(json(post("/api/v1/transactions"), "{\"type\":\"" + type + "\",\"description\":\"Item\",\"amount\":" + amount
                        + ",\"referenceDate\":\"" + date + "\"" + ("PAID".equals(status) ? ",\"paymentDate\":\"" + date + "\"" : "")
                        + ",\"categoryId\":" + categoryId + (accountId != null ? ",\"financialAccountId\":" + accountId : "")
                        + ",\"status\":\"" + status + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return Long.parseLong(body.replaceAll("(?s)^\\{\"id\":(\\d+).*", "$1"));
    }

    private long createCard() throws Exception {
        String body = mockMvc.perform(json(post("/api/v1/credit-cards"),
                        "{\"name\":\"Cartão rel\",\"bank\":\"NUBANK\",\"lastFourDigits\":\"9753\",\"creditLimit\":3000.00,\"dueDay\":10,\"closingDaysBeforeDue\":7}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return Long.parseLong(body.replaceAll("(?s).*\"accountId\":(\\d+).*", "$1"));
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, String body) {
        return builder.contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private User createUser(String prefix) {
        return userRepository.saveAndFlush(User.builder()
                .name("Usuário " + prefix)
                .email(prefix + "." + System.nanoTime() + "@report-test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());
    }
}
