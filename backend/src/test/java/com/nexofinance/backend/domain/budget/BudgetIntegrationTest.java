package com.nexofinance.backend.domain.budget;

import com.nexofinance.backend.domain.auth.TokenService;
import com.nexofinance.backend.domain.budget.dto.AlertResponseDTO;
import com.nexofinance.backend.domain.budget.dto.BudgetDetailResponseDTO;
import com.nexofinance.backend.domain.budget.dto.BudgetRequestDTO;
import com.nexofinance.backend.domain.budget.dto.BudgetUpdateRequestDTO;
import com.nexofinance.backend.domain.category.Category;
import com.nexofinance.backend.domain.category.CategoryRepository;
import com.nexofinance.backend.domain.category.CategoryType;
import com.nexofinance.backend.domain.user.AuthProvider;
import com.nexofinance.backend.domain.user.Role;
import com.nexofinance.backend.domain.user.User;
import com.nexofinance.backend.domain.user.UserRepository;
import jakarta.persistence.EntityManager;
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
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class BudgetIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private BudgetService budgetService;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EntityManager entityManager;

    private User user1;
    private User user2;
    private String tokenUser1;
    private String tokenUser2;
    private Category globalExpenseCategory;
    private Category user2PrivateCategory;

    @BeforeEach
    void setUp() {
        user1 = createUser("budget1");
        user2 = createUser("budget2");
        tokenUser1 = tokenService.generateToken(user1);
        tokenUser2 = tokenService.generateToken(user2);

        globalExpenseCategory = categoryRepository.findAll().stream()
                .filter(c -> c.isGlobal() && c.getType() == CategoryType.EXPENSE)
                .findFirst()
                .orElseThrow();

        user2PrivateCategory = categoryRepository.save(Category.builder()
                .user(user2)
                .name("Privada User 2")
                .type(CategoryType.EXPENSE)
                .active(true)
                .build());
        entityManager.flush();
    }

    @Test
    @DisplayName("Real HTTP Security: Unauthenticated requests to budget and alert endpoints return 401")
    void shouldEnforceHttpAuthenticationOnBudgetEndpoints() throws Exception {
        String createPayload = objectMapper.writeValueAsString(
                new BudgetRequestDTO(globalExpenseCategory.getId(), "2026-12", new BigDecimal("800.00"), null)
        );
        String updatePayload = objectMapper.writeValueAsString(
                new BudgetUpdateRequestDTO(new BigDecimal("900.00"), new BigDecimal("75.00"))
        );

        mockMvc.perform(get("/api/v1/budgets").contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/budgets/1").contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/budgets")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayload))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(put("/api/v1/budgets/1")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updatePayload))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/budgets/alerts").contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(patch("/api/v1/budgets/alerts/1/read").contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Retroactively aggregates pre-existing non-canceled expenses and inherits profile default percentage")
    void shouldRetroactivelyCalculateExpensesAndInheritProfileAlertPercentage() throws Exception {
        // Configure user1 financial profile with 70% default alert percentage
        entityManager.createNativeQuery("""
                INSERT INTO financial_profiles (user_id, monthly_income, extra_income, default_alert_percentage, onboarding_completed)
                VALUES (:userId, 5000.00, 0.00, 70.00, true)
                """)
                .setParameter("userId", user1.getId())
                .executeUpdate();

        // Pre-existing expenses in 2026-12: 400 (PAID) + 300 (PENDING) = 700; CANCELED (500) and INCOME (900) must be ignored
        insertTransaction(user1.getId(), globalExpenseCategory.getId(), "EXPENSE", new BigDecimal("400.00"), LocalDate.of(2026, 12, 5), "PAID");
        insertTransaction(user1.getId(), globalExpenseCategory.getId(), "EXPENSE", new BigDecimal("300.00"), LocalDate.of(2026, 12, 18), "PENDING");
        insertTransaction(user1.getId(), globalExpenseCategory.getId(), "EXPENSE", new BigDecimal("500.00"), LocalDate.of(2026, 12, 20), "CANCELED");
        insertTransaction(user1.getId(), globalExpenseCategory.getId(), "INCOME", new BigDecimal("900.00"), LocalDate.of(2026, 12, 10), "PAID");
        // Another month (2026-11) must not affect 2026-12
        insertTransaction(user1.getId(), globalExpenseCategory.getId(), "EXPENSE", new BigDecimal("600.00"), LocalDate.of(2026, 11, 25), "PAID");
        entityManager.flush();

        // Create budget with omitted alertPercentage -> inherits 70.00% -> 700 / 1000 = 70% => WARNING
        String createBody = mockMvc.perform(post("/api/v1/budgets")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new BudgetRequestDTO(globalExpenseCategory.getId(), "2026-12", new BigDecimal("1000.00"), null))))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/v1/budgets/")))
                .andExpect(jsonPath("$.budget.alertPercentage").value(70.00))
                .andExpect(jsonPath("$.budget.inheritedAlertPercentage").value(true))
                .andExpect(jsonPath("$.spentAmount").value(700.00))
                .andExpect(jsonPath("$.remainingAmount").value(300.00))
                .andExpect(jsonPath("$.reachedPercentage").value(70.00))
                .andExpect(jsonPath("$.alertStatus").value("WARNING"))
                .andExpect(jsonPath("$.alert.read").value(false))
                .andReturn().getResponse().getContentAsString();

        BudgetDetailResponseDTO created = objectMapper.readValue(createBody, BudgetDetailResponseDTO.class);
        Long budgetId = created.budget().id();
        Long alertId = created.alert().id();

        // Follow Location GET /api/v1/budgets/{id}
        mockMvc.perform(get("/api/v1/budgets/" + budgetId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.budget.id").value(budgetId))
                .andExpect(jsonPath("$.alertStatus").value("WARNING"));

        // Duplicate budget returns 409 Conflict
        mockMvc.perform(post("/api/v1/budgets")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new BudgetRequestDTO(globalExpenseCategory.getId(), "2026-12", new BigDecimal("900.00"), null))))
                .andExpect(status().isConflict());

        // Mark alert as read
        mockMvc.perform(patch("/api/v1/budgets/alerts/" + alertId + "/read")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true));

        // Update limit to 700.00 -> escalates WARNING -> LIMIT_REACHED -> reopens read=false
        mockMvc.perform(put("/api/v1/budgets/" + budgetId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new BudgetUpdateRequestDTO(new BigDecimal("700.00"), new BigDecimal("100.00")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alertStatus").value("LIMIT_REACHED"))
                .andExpect(jsonPath("$.remainingAmount").value(0.00))
                .andExpect(jsonPath("$.alert.read").value(false));

        // Mark read again, then relax limit to 2000.00 -> regresses to NORMAL -> preserves read=true
        mockMvc.perform(patch("/api/v1/budgets/alerts/" + alertId + "/read")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true));

        mockMvc.perform(put("/api/v1/budgets/" + budgetId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new BudgetUpdateRequestDTO(new BigDecimal("2000.00"), new BigDecimal("80.00")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alertStatus").value("NORMAL"))
                .andExpect(jsonPath("$.alert.read").value(true));

        // List budgets and alerts for 2026-12
        mockMvc.perform(get("/api/v1/budgets")
                        .contextPath("/api/v1")
                        .param("month", "2026-12")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].budget.id").value(budgetId))
                .andExpect(jsonPath("$[0].alertStatus").value("NORMAL"));

        mockMvc.perform(get("/api/v1/budgets/alerts")
                        .contextPath("/api/v1")
                        .param("month", "2026-12")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(alertId))
                .andExpect(jsonPath("$[0].read").value(true));
    }

    @Test
    @DisplayName("Real HTTP Security: Blocks binding to another user's private category and cross-tenant budget/alert access")
    void shouldEnforceStrictMultiTenancyViaHttp() throws Exception {
        // User1 tries to create a budget for User2's private category -> 404 Not Found
        mockMvc.perform(post("/api/v1/budgets")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new BudgetRequestDTO(user2PrivateCategory.getId(), "2026-12", new BigDecimal("500.00"), null))))
                .andExpect(status().isNotFound());

        // User2 creates a valid budget for own private category
        String user2Body = mockMvc.perform(post("/api/v1/budgets")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser2)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new BudgetRequestDTO(user2PrivateCategory.getId(), "2026-12", new BigDecimal("500.00"), null))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        BudgetDetailResponseDTO user2Budget = objectMapper.readValue(user2Body, BudgetDetailResponseDTO.class);
        assertThat(user2Budget.alert()).isNotNull();

        // User1 tries to read/edit User2's budget and mark User2's alert as read -> all 404 Not Found
        mockMvc.perform(get("/api/v1/budgets/" + user2Budget.budget().id())
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/api/v1/budgets/" + user2Budget.budget().id())
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new BudgetUpdateRequestDTO(new BigDecimal("100.00"), null))))
                .andExpect(status().isNotFound());

        mockMvc.perform(patch("/api/v1/budgets/alerts/" + user2Budget.alert().id() + "/read")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Hides untriggered NORMAL alerts by default, persists EXCEEDED, and recalculates on transaction changes")
    void shouldFilterUntriggeredAlertsAndRecalculateOnExceededAndCanceledTransactions() throws Exception {
        // Create budget with zero spent -> alert starts NORMAL with notifiedAt = null
        String createBody = mockMvc.perform(post("/api/v1/budgets")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new BudgetRequestDTO(globalExpenseCategory.getId(), "2027-01", new BigDecimal("500.00"), new BigDecimal("80.00")))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.alertStatus").value("NORMAL"))
                .andReturn().getResponse().getContentAsString();

        BudgetDetailResponseDTO created = objectMapper.readValue(createBody, BudgetDetailResponseDTO.class);

        // Default GET /alerts hides untriggered NORMAL rows; includeNormal=true returns it
        mockMvc.perform(get("/api/v1/budgets/alerts")
                        .contextPath("/api/v1")
                        .param("month", "2027-01")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        mockMvc.perform(get("/api/v1/budgets/alerts")
                        .contextPath("/api/v1")
                        .param("month", "2027-01")
                        .param("includeNormal", "true")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(created.alert().id()));

        // Insert expense of 650.00 (> 500.00 limit) and trigger recalculation -> EXCEEDED (130%, remaining -150)
        insertTransaction(user1.getId(), globalExpenseCategory.getId(), "EXPENSE", new BigDecimal("650.00"), LocalDate.of(2027, 1, 10), "PAID");
        entityManager.flush();

        AlertResponseDTO exceededAlert = budgetService
                .recalculateAlertForCategoryMonth(user1.getId(), globalExpenseCategory.getId(), "2027-01")
                .orElseThrow();
        assertThat(exceededAlert.alertStatus()).isEqualTo(AlertStatus.EXCEEDED);
        assertThat(exceededAlert.spentAmount()).isEqualByComparingTo("650.00");
        assertThat(exceededAlert.reachedPercentage()).isEqualByComparingTo("130.00");
        assertThat(exceededAlert.read()).isFalse();
        assertThat(exceededAlert.notifiedAt()).isNotNull();

        // Now default GET /alerts returns the triggered EXCEEDED alert, and GET /budgets/{id} shows negative remainingAmount
        mockMvc.perform(get("/api/v1/budgets/alerts")
                        .contextPath("/api/v1")
                        .param("month", "2027-01")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].alertStatus").value("EXCEEDED"));

        mockMvc.perform(get("/api/v1/budgets/" + created.budget().id())
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.remainingAmount").value(-150.00))
                .andExpect(jsonPath("$.reachedPercentage").value(130.00));

        // Mark EXCEEDED alert as read, then cancel the transaction -> regresses to NORMAL preserving read=true
        mockMvc.perform(patch("/api/v1/budgets/alerts/" + exceededAlert.id() + "/read")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true));

        entityManager.createNativeQuery("""
                UPDATE transactions
                SET transaction_status = 'CANCELED'
                WHERE user_id = :userId AND category_id = :categoryId AND reference_date = :refDate
                """)
                .setParameter("userId", user1.getId())
                .setParameter("categoryId", globalExpenseCategory.getId())
                .setParameter("refDate", LocalDate.of(2027, 1, 10))
                .executeUpdate();
        entityManager.flush();

        AlertResponseDTO normalizedAlert = budgetService
                .recalculateAlertForCategoryMonth(user1.getId(), globalExpenseCategory.getId(), "2027-01")
                .orElseThrow();
        assertThat(normalizedAlert.alertStatus()).isEqualTo(AlertStatus.NORMAL);
        assertThat(normalizedAlert.spentAmount()).isEqualByComparingTo("0.00");
        assertThat(normalizedAlert.read()).isTrue();
    }

    private void insertTransaction(
            Long userId,
            Long categoryId,
            String type,
            BigDecimal amount,
            LocalDate referenceDate,
            String status
    ) {
        entityManager.createNativeQuery("""
                INSERT INTO transactions (
                    user_id, type, description, amount, reference_date, planning_month, category_id, transaction_status
                ) VALUES (
                    :userId, :type, 'Lançamento de teste', :amount, :referenceDate, :planningMonth, :categoryId, :status
                )
                """)
                .setParameter("userId", userId)
                .setParameter("type", type)
                .setParameter("amount", amount)
                .setParameter("referenceDate", referenceDate)
                .setParameter("planningMonth", java.time.YearMonth.from(referenceDate).toString())
                .setParameter("categoryId", categoryId)
                .setParameter("status", status)
                .executeUpdate();
    }

    private User createUser(String prefix) {
        return userRepository.save(User.builder()
                .name("Usuário " + prefix)
                .email(prefix + "." + System.nanoTime() + "@budget-test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());
    }
}
