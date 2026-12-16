package com.nexofinance.backend.domain.budget;

import com.nexofinance.backend.domain.account.PaymentMethod;
import com.nexofinance.backend.domain.auth.TokenService;
import com.nexofinance.backend.domain.budget.dto.BudgetDetailResponseDTO;
import com.nexofinance.backend.domain.budget.dto.BudgetRequestDTO;
import com.nexofinance.backend.domain.category.Category;
import com.nexofinance.backend.domain.category.CategoryRepository;
import com.nexofinance.backend.domain.category.CategoryType;
import com.nexofinance.backend.domain.transaction.TransactionService;
import com.nexofinance.backend.domain.transaction.TransactionStatus;
import com.nexofinance.backend.domain.transaction.TransactionType;
import com.nexofinance.backend.domain.transaction.dto.TransactionRequestDTO;
import com.nexofinance.backend.domain.transaction.dto.TransactionResponseDTO;
import com.nexofinance.backend.domain.user.AuthProvider;
import com.nexofinance.backend.domain.user.Role;
import com.nexofinance.backend.domain.user.User;
import com.nexofinance.backend.domain.user.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end PostgreSQL integration tests for Issue #81 without class-level @Transactional
 * so real multi-threaded concurrency, row locks, commits, and retries are genuinely exercised.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class BudgetPlanningIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private CategoryAlertRepository categoryAlertRepository;

    @Autowired
    private BudgetService budgetService;

    @Autowired
    private TransactionService transactionService;

    @Test
    @DisplayName("Mandatory #81/#86 example: 19/06 consumes 2026-06 while 21/06 consumes 2026-07 preserving real purchase date")
    void shouldSeparatePurchaseDateFromPlanningMonthOnCreditCycles() throws Exception {
        User user = createCommittedUser("plan-cycle");
        try {
            String token = tokenService.generateToken(user);
            Category food = findGlobalExpenseCategory();

            // Set R$ 800 budgets for June and July 2026
            budgetService.createBudget(new BudgetRequestDTO(food.getId(), "2026-06", new BigDecimal("800.00"), new BigDecimal("80.00")), user);
            budgetService.createBudget(new BudgetRequestDTO(food.getId(), "2026-07", new BigDecimal("800.00"), new BigDecimal("80.00")), user);

            // Purchase 1: R$ 100 on 19/06 -> planningMonth 2026-06
            mockMvc.perform(post("/api/v1/transactions")
                            .contextPath("/api/v1")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new TransactionRequestDTO(
                                    TransactionType.EXPENSE,
                                    "Jantar antes do fechamento",
                                    new BigDecimal("100.00"),
                                    LocalDate.of(2026, 6, 19),
                                    null,
                                    food.getId(),
                                    null,
                                    null,
                                    PaymentMethod.CREDIT_CARD,
                                    TransactionStatus.PENDING,
                                    "2026-06"
                            ))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.referenceDate").value("2026-06-19"))
                    .andExpect(jsonPath("$.planningMonth").value("2026-06"));

            // Purchase 2: R$ 100 on 21/06 (after closing on 20/06) -> planningMonth 2026-07, preserving 2026-06-21!
            String purchase2Body = mockMvc.perform(post("/api/v1/transactions")
                            .contextPath("/api/v1")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new TransactionRequestDTO(
                                    TransactionType.EXPENSE,
                                    "Compra após fechamento",
                                    new BigDecimal("100.00"),
                                    LocalDate.of(2026, 6, 21),
                                    null,
                                    food.getId(),
                                    null,
                                    null,
                                    PaymentMethod.CREDIT_CARD,
                                    TransactionStatus.PENDING,
                                    "2026-07"
                            ))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.referenceDate").value("2026-06-21"))
                    .andExpect(jsonPath("$.planningMonth").value("2026-07"))
                    .andReturn().getResponse().getContentAsString();

            TransactionResponseDTO purchase2 = objectMapper.readValue(purchase2Body, TransactionResponseDTO.class);

            // June summary: R$ 100 committed, R$ 700 available
            mockMvc.perform(get("/api/v1/budgets/summary")
                            .contextPath("/api/v1")
                            .param("month", "2026-06")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.planningMonth").value("2026-06"))
                    .andExpect(jsonPath("$.totalExpenses").value(100.00))
                    .andExpect(jsonPath("$.totalBudgetCommitted").value(100.00))
                    .andExpect(jsonPath("$.totalBudgetRemaining").value(700.00));

            // July future planning summary: immediately shows R$ 100 committed, R$ 700 available!
            mockMvc.perform(get("/api/v1/budgets/summary")
                            .contextPath("/api/v1")
                            .param("month", "2026-07")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.planningMonth").value("2026-07"))
                    .andExpect(jsonPath("$.totalExpenses").value(100.00))
                    .andExpect(jsonPath("$.totalBudgetCommitted").value(100.00))
                    .andExpect(jsonPath("$.totalBudgetRemaining").value(700.00));

            // Filtering transactions by planning month 2026-07 returns purchase2 with its original 2026-06-21 date
            mockMvc.perform(get("/api/v1/transactions")
                            .contextPath("/api/v1")
                            .param("month", "2026-07")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content.length()").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(purchase2.id()))
                    .andExpect(jsonPath("$.content[0].referenceDate").value("2026-06-21"));

            // Editing ONLY planningMonth (2026-07 -> 2026-06) keeps 2026-06-21 and updates both June and July atomically
            mockMvc.perform(put("/api/v1/transactions/" + purchase2.id())
                            .contextPath("/api/v1")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new TransactionRequestDTO(
                                    TransactionType.EXPENSE,
                                    "Compra reatribuída para junho",
                                    new BigDecimal("100.00"),
                                    LocalDate.of(2026, 6, 21),
                                    null,
                                    food.getId(),
                                    null,
                                    null,
                                    PaymentMethod.CREDIT_CARD,
                                    TransactionStatus.PENDING,
                                    "2026-06"
                            ))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.referenceDate").value("2026-06-21"))
                    .andExpect(jsonPath("$.planningMonth").value("2026-06"));

            mockMvc.perform(get("/api/v1/budgets/summary")
                            .contextPath("/api/v1")
                            .param("month", "2026-06")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalBudgetCommitted").value(200.00))
                    .andExpect(jsonPath("$.totalBudgetRemaining").value(600.00));

            mockMvc.perform(get("/api/v1/budgets/summary")
                            .contextPath("/api/v1")
                            .param("month", "2026-07")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalBudgetCommitted").value(0.00))
                    .andExpect(jsonPath("$.totalBudgetRemaining").value(800.00));
        } finally {
            userRepository.deleteById(user.getId());
        }
    }

    @Test
    @DisplayName("Concurrency: 8 simultaneous expenses on the same budget maintain exact totals with zero duplicate alerts")
    void shouldMaintainConsistentBalancesAndSingleAlertUnderConcurrentWrites() throws Exception {
        User user = createCommittedUser("plan-conc");
        ExecutorService executor = Executors.newFixedThreadPool(8);
        try {
            Category food = findGlobalExpenseCategory();
            BudgetDetailResponseDTO budget = budgetService.createBudget(
                    new BudgetRequestDTO(food.getId(), "2026-08", new BigDecimal("1000.00"), new BigDecimal("80.00")),
                    user
            );

            int threads = 8;
            CountDownLatch ready = new CountDownLatch(threads);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<TransactionResponseDTO>> futures = new ArrayList<>();

            for (int i = 0; i < threads; i++) {
                final int index = i;
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await(5, TimeUnit.SECONDS);
                    return transactionService.createTransaction(new TransactionRequestDTO(
                            TransactionType.EXPENSE,
                            "Compra concorrente " + index,
                            new BigDecimal("150.00"),
                            LocalDate.of(2026, 8, 10),
                            LocalDate.of(2026, 8, 10),
                            food.getId(),
                            null,
                            null,
                            PaymentMethod.PIX,
                            TransactionStatus.PAID,
                            "2026-08"
                    ), user);
                }));
            }

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            for (Future<TransactionResponseDTO> future : futures) {
                assertThat(future.get(15, TimeUnit.SECONDS).id()).isNotNull();
            }

            BudgetDetailResponseDTO finalState = budgetService.findById(budget.budget().id(), user.getId());
            assertThat(finalState.spentAmount()).isEqualByComparingTo("1200.00");
            assertThat(finalState.remainingAmount()).isEqualByComparingTo("-200.00");
            assertThat(finalState.reachedPercentage()).isEqualByComparingTo("120.00");
            assertThat(finalState.alertStatus()).isEqualTo(AlertStatus.EXCEEDED);

            List<CategoryAlert> alerts = categoryAlertRepository
                    .findByUserIdAndReferenceMonthOrderByCategoryName(user.getId(), "2026-08");
            assertThat(alerts).hasSize(1);
        } finally {
            executor.shutdownNow();
            userRepository.deleteById(user.getId());
        }
    }

    @Test
    @DisplayName("Unbudgeted category creates no alert; late budget aggregates accumulated expenses; cancel preserves read state and isolation holds")
    void shouldHandleUnbudgetedLateBudgetCancelAndMultiTenantSummaryIsolation() throws Exception {
        User userA = createCommittedUser("plan-late-a");
        User userB = createCommittedUser("plan-late-b");
        try {
            String tokenA = tokenService.generateToken(userA);
            String tokenB = tokenService.generateToken(userB);
            Category food = findGlobalExpenseCategory();

            // Unauthenticated summary access must be rejected with 401
            mockMvc.perform(get("/api/v1/budgets/summary")
                            .contextPath("/api/v1")
                            .param("month", "2026-09"))
                    .andExpect(status().isUnauthorized());

            // Expense BEFORE any budget exists: allowed and creates zero alerts
            TransactionResponseDTO tx = transactionService.createTransaction(new TransactionRequestDTO(
                    TransactionType.EXPENSE,
                    "Despesa antes do teto",
                    new BigDecimal("450.00"),
                    LocalDate.of(2026, 8, 25),
                    null,
                    food.getId(),
                    null,
                    null,
                    PaymentMethod.CREDIT_CARD,
                    TransactionStatus.PENDING,
                    "2026-09"
            ), userA);

            assertThat(categoryAlertRepository.findByUserIdAndReferenceMonthOrderByCategoryName(userA.getId(), "2026-09"))
                    .isEmpty();

            // Late budget creation immediately aggregates the pre-existing R$ 450 in 2026-09 -> WARNING (90% of R$ 500)
            BudgetDetailResponseDTO lateBudget = budgetService.createBudget(
                    new BudgetRequestDTO(food.getId(), "2026-09", new BigDecimal("500.00"), new BigDecimal("80.00")),
                    userA
            );
            assertThat(lateBudget.spentAmount()).isEqualByComparingTo("450.00");
            assertThat(lateBudget.remainingAmount()).isEqualByComparingTo("50.00");
            assertThat(lateBudget.alertStatus()).isEqualTo(AlertStatus.WARNING);
            assertThat(lateBudget.alert()).isNotNull();
            assertThat(lateBudget.alert().read()).isFalse();

            // User B sees clean zeroed summary for 2026-09 (multi-tenant isolation)
            mockMvc.perform(get("/api/v1/budgets/summary")
                            .contextPath("/api/v1")
                            .param("month", "2026-09")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenB))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalExpenses").value(0.00))
                    .andExpect(jsonPath("$.totalBudgetCommitted").value(0.00))
                    .andExpect(jsonPath("$.categories.length()").value(0));

            // User A marks alert as read, then cancels the transaction -> status regresses to NORMAL preserving read=true
            mockMvc.perform(patch("/api/v1/budgets/alerts/" + lateBudget.alert().id() + "/read")
                            .contextPath("/api/v1")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.read").value(true));

            mockMvc.perform(delete("/api/v1/transactions/" + tx.id())
                            .contextPath("/api/v1")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA))
                    .andExpect(status().isNoContent());

            BudgetDetailResponseDTO afterCancel = budgetService.findById(lateBudget.budget().id(), userA.getId());
            assertThat(afterCancel.spentAmount()).isEqualByComparingTo("0.00");
            assertThat(afterCancel.remainingAmount()).isEqualByComparingTo("500.00");
            assertThat(afterCancel.alertStatus()).isEqualTo(AlertStatus.NORMAL);
            assertThat(afterCancel.alert().read()).isTrue();
        } finally {
            userRepository.deleteById(userA.getId());
            userRepository.deleteById(userB.getId());
        }
    }

    @Test
    @DisplayName("Concurrency: simultaneous inverted category swaps (A->B and B->A) complete deadlock-free with exact totals")
    void shouldHandleConcurrentInvertedContextEditsWithoutDeadlock() throws Exception {
        User user = createCommittedUser("plan-swap");
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            List<Category> expenseCategories = categoryRepository.findAll().stream()
                    .filter(c -> c.isGlobal() && c.getType() == CategoryType.EXPENSE)
                    .toList();
            assertThat(expenseCategories).hasSizeGreaterThanOrEqualTo(2);
            Category catA = expenseCategories.get(0);
            Category catB = expenseCategories.get(1);

            BudgetDetailResponseDTO budgetA = budgetService.createBudget(
                    new BudgetRequestDTO(catA.getId(), "2026-10", new BigDecimal("1000.00"), new BigDecimal("80.00")), user);
            BudgetDetailResponseDTO budgetB = budgetService.createBudget(
                    new BudgetRequestDTO(catB.getId(), "2026-10", new BigDecimal("1000.00"), new BigDecimal("80.00")), user);

            TransactionResponseDTO txInA = transactionService.createTransaction(new TransactionRequestDTO(
                    TransactionType.EXPENSE, "Despesa A", new BigDecimal("300.00"),
                    LocalDate.of(2026, 10, 5), null, catA.getId(), null, null,
                    PaymentMethod.PIX, TransactionStatus.PAID, "2026-10"
            ), user);
            TransactionResponseDTO txInB = transactionService.createTransaction(new TransactionRequestDTO(
                    TransactionType.EXPENSE, "Despesa B", new BigDecimal("450.00"),
                    LocalDate.of(2026, 10, 6), null, catB.getId(), null, null,
                    PaymentMethod.PIX, TransactionStatus.PAID, "2026-10"
            ), user);

            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);

            Future<TransactionResponseDTO> moveAToB = executor.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return transactionService.updateTransaction(txInA.id(), new TransactionRequestDTO(
                        TransactionType.EXPENSE, "Despesa A -> B", new BigDecimal("300.00"),
                        LocalDate.of(2026, 10, 5), null, catB.getId(), null, null,
                        PaymentMethod.PIX, TransactionStatus.PAID, "2026-10"
                ), user.getId());
            });

            Future<TransactionResponseDTO> moveBToA = executor.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return transactionService.updateTransaction(txInB.id(), new TransactionRequestDTO(
                        TransactionType.EXPENSE, "Despesa B -> A", new BigDecimal("450.00"),
                        LocalDate.of(2026, 10, 6), null, catA.getId(), null, null,
                        PaymentMethod.PIX, TransactionStatus.PAID, "2026-10"
                ), user.getId());
            });

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            assertThat(moveAToB.get(15, TimeUnit.SECONDS).categoryId()).isEqualTo(catB.getId());
            assertThat(moveBToA.get(15, TimeUnit.SECONDS).categoryId()).isEqualTo(catA.getId());

            assertThat(budgetService.findById(budgetA.budget().id(), user.getId()).spentAmount())
                    .isEqualByComparingTo("450.00");
            assertThat(budgetService.findById(budgetB.budget().id(), user.getId()).spentAmount())
                    .isEqualByComparingTo("300.00");
        } finally {
            executor.shutdownNow();
            userRepository.deleteById(user.getId());
        }
    }

    private Category findGlobalExpenseCategory() {
        return categoryRepository.findAll().stream()
                .filter(c -> c.isGlobal() && c.getType() == CategoryType.EXPENSE)
                .findFirst()
                .orElseThrow();
    }

    private User createCommittedUser(String prefix) {
        return userRepository.saveAndFlush(User.builder()
                .name("Usuário " + prefix)
                .email(prefix + "." + System.nanoTime() + "@planning-test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());
    }
}
