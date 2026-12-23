package com.nexofinance.backend.domain.onboarding;

import com.nexofinance.backend.domain.auth.TokenService;
import com.nexofinance.backend.domain.budget.BudgetCalculationService;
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

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Not @Transactional on purpose: each request commits or rolls back for real,
 * so atomicity (full rollback) can be verified. Users are removed afterwards (ON DELETE CASCADE).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OnboardingIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TokenService tokenService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private BudgetCalculationService budgetCalculationService;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<Long> createdUserIds = new ArrayList<>();
    private User user1;
    private User user2;
    private String tokenUser1;
    private String tokenUser2;
    private Category globalExpenseCategory;
    private Category user2PrivateCategory;
    private String planningMonth;

    @BeforeEach
    void setUp() {
        user1 = createUser("onboarding1");
        user2 = createUser("onboarding2");
        tokenUser1 = tokenService.generateToken(user1);
        tokenUser2 = tokenService.generateToken(user2);
        planningMonth = budgetCalculationService.resolveOrValidateMonth(null);

        globalExpenseCategory = categoryRepository.findAll().stream()
                .filter(c -> c.isGlobal() && c.getType() == CategoryType.EXPENSE && Boolean.TRUE.equals(c.getActive()))
                .findFirst()
                .orElseThrow();
        user2PrivateCategory = categoryRepository.save(Category.builder()
                .user(user2)
                .name("Privada onboarding")
                .type(CategoryType.EXPENSE)
                .active(true)
                .build());
    }

    @AfterEach
    void tearDown() {
        createdUserIds.forEach(id -> jdbcTemplate.update("DELETE FROM users WHERE id = ?", id));
    }

    @Test
    @DisplayName("Rejects unauthenticated access to every onboarding endpoint")
    void shouldRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/onboarding/status").contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/onboarding/summary").contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/onboarding").contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"monthlyIncome\": 1}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Completes the full onboarding atomically, without creating transactions, isolated per user")
    void shouldCompleteFullOnboarding() throws Exception {
        mockMvc.perform(get("/api/v1/onboarding/status").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, bearer(tokenUser1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onboardingCompleted").value(false));

        mockMvc.perform(post("/api/v1/onboarding").contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, bearer(tokenUser1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(fullRequest(globalExpenseCategory.getId(), "60.00")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onboardingCompleted").value(true))
                .andExpect(jsonPath("$.planningMonth").value(planningMonth))
                .andExpect(jsonPath("$.totalIncome").value(5500.00))
                .andExpect(jsonPath("$.totalFixedExpenses").value(1620.00))
                .andExpect(jsonPath("$.estimatedFreeBalance").value(3880.00))
                .andExpect(jsonPath("$.defaultAlertPercentage").value(60.00))
                .andExpect(jsonPath("$.limits.length()").value(1))
                .andExpect(jsonPath("$.limits[0].categoryId").value(globalExpenseCategory.getId()))
                .andExpect(jsonPath("$.limits[0].referenceMonth").value(planningMonth))
                .andExpect(jsonPath("$.limits[0].alertPercentage").value(60.00))
                .andExpect(jsonPath("$.limits[0].inheritedAlertPercentage").value(true))
                .andExpect(jsonPath("$.totalLimits").value(800.00))
                .andExpect(jsonPath("$.accounts.length()").value(2));

        mockMvc.perform(get("/api/v1/onboarding/status").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, bearer(tokenUser1)))
                .andExpect(jsonPath("$.onboardingCompleted").value(true));

        // RN01: fixed expenses are planning parameters only, no transaction is generated
        assertThat(count("SELECT COUNT(*) FROM transactions WHERE user_id = ?", user1.getId())).isZero();
        assertThat(count("SELECT COUNT(*) FROM fixed_expenses WHERE user_id = ? AND active = true", user1.getId())).isEqualTo(2);

        // Tenant isolation: user2 sees nothing from user1
        mockMvc.perform(get("/api/v1/onboarding/summary").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, bearer(tokenUser2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onboardingCompleted").value(false))
                .andExpect(jsonPath("$.fixedExpenses.length()").value(0))
                .andExpect(jsonPath("$.limits.length()").value(0))
                .andExpect(jsonPath("$.accounts.length()").value(0));
    }

    @Test
    @DisplayName("Rolls back everything when one ceiling uses another user's private category")
    void shouldRollbackEverythingOnInvalidCategory() throws Exception {
        mockMvc.perform(post("/api/v1/onboarding").contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, bearer(tokenUser1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(fullRequest(user2PrivateCategory.getId(), null)))
                .andExpect(status().isNotFound());

        assertThat(count("SELECT COUNT(*) FROM financial_profiles WHERE user_id = ?", user1.getId())).isZero();
        assertThat(count("SELECT COUNT(*) FROM fixed_expenses WHERE user_id = ?", user1.getId())).isZero();
        assertThat(count("SELECT COUNT(*) FROM financial_accounts WHERE user_id = ?", user1.getId())).isZero();
        assertThat(count("SELECT COUNT(*) FROM category_budgets WHERE user_id = ?", user1.getId())).isZero();

        mockMvc.perform(get("/api/v1/onboarding/status").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, bearer(tokenUser1)))
                .andExpect(jsonPath("$.onboardingCompleted").value(false));
    }

    @Test
    @DisplayName("Reconfiguration replaces fixed expenses; an existing ceiling in the month aborts the whole reconfiguration")
    void shouldReconfigureAndRollbackOnBudgetConflict() throws Exception {
        mockMvc.perform(post("/api/v1/onboarding").contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, bearer(tokenUser1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(fullRequest(globalExpenseCategory.getId(), "60.00")))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/onboarding").contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, bearer(tokenUser1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"monthlyIncome": 7000.00,
                                 "fixedExpenses": [{"description": "Condomínio", "amount": 400.00}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthlyIncome").value(7000.00))
                .andExpect(jsonPath("$.extraIncome").value(0.00))
                .andExpect(jsonPath("$.defaultAlertPercentage").value(60.00))
                .andExpect(jsonPath("$.fixedExpenses.length()").value(1))
                .andExpect(jsonPath("$.fixedExpenses[0].description").value("Condomínio"));
        assertThat(count("SELECT COUNT(*) FROM fixed_expenses WHERE user_id = ? AND active = false", user1.getId())).isEqualTo(2);

        mockMvc.perform(post("/api/v1/onboarding").contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, bearer(tokenUser1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"monthlyIncome": 9000.00,
                                 "fixedExpenses": [{"description": "Escola", "amount": 900.00}],
                                 "limits": [{"categoryId": %d, "limitAmount": 300.00}]}
                                """.formatted(globalExpenseCategory.getId())))
                .andExpect(status().isConflict());

        mockMvc.perform(get("/api/v1/onboarding/summary").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, bearer(tokenUser1)))
                .andExpect(jsonPath("$.monthlyIncome").value(7000.00))
                .andExpect(jsonPath("$.fixedExpenses.length()").value(1))
                .andExpect(jsonPath("$.fixedExpenses[0].description").value("Condomínio"))
                .andExpect(jsonPath("$.totalLimits").value(800.00));
    }

    @Test
    @DisplayName("Rejects inconsistent extra income with 400 and persists nothing")
    void shouldRejectInconsistentExtraIncome() throws Exception {
        mockMvc.perform(post("/api/v1/onboarding").contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, bearer(tokenUser1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"monthlyIncome\": 5000, \"hasExtraIncome\": false, \"extraIncome\": 300}"))
                .andExpect(status().isBadRequest());

        assertThat(count("SELECT COUNT(*) FROM financial_profiles WHERE user_id = ?", user1.getId())).isZero();
    }

    private String fullRequest(Long categoryId, String defaultAlertPercentage) {
        String alert = defaultAlertPercentage == null ? "null" : defaultAlertPercentage;
        return """
                {"monthlyIncome": 5000.00, "hasExtraIncome": true, "extraIncome": 500.00,
                 "defaultAlertPercentage": %s,
                 "fixedExpenses": [{"description": "Aluguel", "amount": 1500.00},
                                   {"description": "Internet", "amount": 120.00}],
                 "limits": [{"categoryId": %d, "limitAmount": 800.00}],
                 "accounts": [{"name": "Nubank", "institution": "Nu", "type": "CHECKING"},
                              {"name": "Cartão Nubank", "type": "CREDIT_CARD"}]}
                """.formatted(alert, categoryId);
    }

    private long count(String sql, Long userId) {
        Long result = jdbcTemplate.queryForObject(sql, Long.class, userId);
        return result == null ? 0 : result;
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private User createUser(String prefix) {
        User user = userRepository.save(User.builder()
                .name("Usuário " + prefix)
                .email(prefix + "." + System.nanoTime() + "@onboarding-test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());
        createdUserIds.add(user.getId());
        return user;
    }
}
