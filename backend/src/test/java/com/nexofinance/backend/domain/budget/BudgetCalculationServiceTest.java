package com.nexofinance.backend.domain.budget;

import com.nexofinance.backend.common.concurrency.ConcurrencyRetryExecutor;
import com.nexofinance.backend.domain.budget.dto.MonthlyPlanningSummaryResponseDTO;
import com.nexofinance.backend.domain.category.Category;
import com.nexofinance.backend.domain.category.CategoryType;
import com.nexofinance.backend.domain.user.Role;
import com.nexofinance.backend.domain.user.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import jakarta.persistence.PessimisticLockException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BudgetCalculationServiceTest {

    @Mock
    private CategoryBudgetRepository categoryBudgetRepository;

    @Mock
    private CategoryAlertRepository categoryAlertRepository;

    private BudgetCalculationService calculationService;
    private User user;
    private Category foodCategory;
    private Category transportCategory;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-06-21T12:00:00Z"), ZoneOffset.UTC);
        calculationService = new BudgetCalculationService(
                categoryBudgetRepository,
                categoryAlertRepository,
                fixedClock
        );

        user = User.builder().id(1L).name("Usuário").email("calc@test.com").role(Role.ROLE_USER).active(true).build();
        foodCategory = Category.builder().id(10L).name("Alimentação").type(CategoryType.EXPENSE).active(true).build();
        transportCategory = Category.builder().id(20L).name("Transporte").type(CategoryType.EXPENSE).active(true).build();
    }

    @Test
    @DisplayName("Visual percentage rounding (79.996% -> 80.00%) must NEVER promote NORMAL to WARNING")
    void shouldNeverClassifyUsingRoundedVisualPercentage() {
        BigDecimal limit = new BigDecimal("10000.00");
        BigDecimal spent = new BigDecimal("7999.60");
        BigDecimal alertPct = new BigDecimal("80.00");

        BigDecimal visualPercentage = calculationService.calculateReachedPercentage(spent, limit);
        AlertStatus status = AlertStatus.classify(spent, limit, alertPct);

        assertThat(visualPercentage).isEqualByComparingTo("80.00");
        assertThat(status).isEqualTo(AlertStatus.NORMAL);
    }

    @Test
    @DisplayName("Classifies exact boundaries at 50%, 90%, and 100% alert thresholds")
    void shouldClassifyFiftyNinetyAndOneHundredPercentThresholds() {
        BigDecimal limit = new BigDecimal("800.00");

        // 50% threshold
        assertThat(AlertStatus.classify(new BigDecimal("399.99"), limit, new BigDecimal("50.00"))).isEqualTo(AlertStatus.NORMAL);
        assertThat(AlertStatus.classify(new BigDecimal("400.00"), limit, new BigDecimal("50.00"))).isEqualTo(AlertStatus.WARNING);

        // 90% threshold
        assertThat(AlertStatus.classify(new BigDecimal("719.99"), limit, new BigDecimal("90.00"))).isEqualTo(AlertStatus.NORMAL);
        assertThat(AlertStatus.classify(new BigDecimal("720.00"), limit, new BigDecimal("90.00"))).isEqualTo(AlertStatus.WARNING);

        // 100% threshold (never passes through WARNING)
        assertThat(AlertStatus.classify(new BigDecimal("799.99"), limit, new BigDecimal("100.00"))).isEqualTo(AlertStatus.NORMAL);
        assertThat(AlertStatus.classify(new BigDecimal("800.00"), limit, new BigDecimal("100.00"))).isEqualTo(AlertStatus.LIMIT_REACHED);
        assertThat(AlertStatus.classify(new BigDecimal("800.01"), limit, new BigDecimal("100.00"))).isEqualTo(AlertStatus.EXCEEDED);
    }

    @Test
    @DisplayName("recalculateContexts acquires PESSIMISTIC_WRITE locks in deterministic ascending (categoryId, month) order")
    void shouldLockMultipleContextsInDeterministicAscendingOrder() {
        when(categoryBudgetRepository.findDefaultAlertPercentageByUserId(1L)).thenReturn(Optional.empty());
        when(categoryBudgetRepository.findByUserIdAndCategoryIdAndReferenceMonthForUpdate(any(), any(), any()))
                .thenReturn(Optional.empty());

        List<PlanningContext> unsortedWithDuplicate = List.of(
                new PlanningContext(20L, "2026-06"),
                new PlanningContext(10L, "2026-07"),
                new PlanningContext(10L, "2026-06"),
                new PlanningContext(10L, "2026-07")
        );

        calculationService.recalculateContexts(1L, unsortedWithDuplicate);

        InOrder order = inOrder(categoryBudgetRepository);
        order.verify(categoryBudgetRepository).findByUserIdAndCategoryIdAndReferenceMonthForUpdate(1L, 10L, "2026-06");
        order.verify(categoryBudgetRepository).findByUserIdAndCategoryIdAndReferenceMonthForUpdate(1L, 10L, "2026-07");
        order.verify(categoryBudgetRepository).findByUserIdAndCategoryIdAndReferenceMonthForUpdate(1L, 20L, "2026-06");
    }

    @Test
    @DisplayName("getMonthlySummary aggregates income, expenses, global balance, budgets, and alert counts")
    void shouldBuildMonthlyPlanningSummaryAccurately() {
        CategoryBudget foodBudget = CategoryBudget.builder()
                .id(1L).user(user).category(foodCategory).referenceMonth("2026-07")
                .limitAmount(new BigDecimal("800.00")).alertPercentage(new BigDecimal("80.00")).build();
        CategoryBudget transportBudget = CategoryBudget.builder()
                .id(2L).user(user).category(transportCategory).referenceMonth("2026-07")
                .limitAmount(new BigDecimal("400.00")).alertPercentage(new BigDecimal("80.00")).build();

        CategoryAlert foodAlert = CategoryAlert.builder()
                .id(11L).user(user).category(foodCategory).referenceMonth("2026-07")
                .alertStatus(AlertStatus.NORMAL).spentAmount(new BigDecimal("100.00"))
                .reachedPercentage(new BigDecimal("12.50")).read(false).build();
        CategoryAlert transportAlert = CategoryAlert.builder()
                .id(12L).user(user).category(transportCategory).referenceMonth("2026-07")
                .alertStatus(AlertStatus.EXCEEDED).spentAmount(new BigDecimal("450.00"))
                .reachedPercentage(new BigDecimal("112.50"))
                .notifiedAt(LocalDateTime.of(2026, 6, 21, 12, 0)).read(false).build();

        when(categoryBudgetRepository.sumTransactionAmountByUserAndPlanningMonthAndType(1L, "2026-07", "INCOME"))
                .thenReturn(new BigDecimal("5000.00"));
        when(categoryBudgetRepository.sumTransactionAmountByUserAndPlanningMonthAndType(1L, "2026-07", "EXPENSE"))
                .thenReturn(new BigDecimal("750.00")); // includes R$ 200 unbudgeted expense
        when(categoryBudgetRepository.findByUserIdAndReferenceMonthOrderByCategoryName(1L, "2026-07"))
                .thenReturn(List.of(foodBudget, transportBudget));
        when(categoryBudgetRepository.findDefaultAlertPercentageByUserId(1L)).thenReturn(Optional.empty());
        when(categoryAlertRepository.findByUserIdAndReferenceMonthOrderByCategoryName(1L, "2026-07"))
                .thenReturn(List.of(foodAlert, transportAlert));

        MonthlyPlanningSummaryResponseDTO summary = calculationService.getMonthlySummary(1L, "2026-07");

        assertThat(summary.planningMonth()).isEqualTo("2026-07");
        assertThat(summary.totalIncome()).isEqualByComparingTo("5000.00");
        assertThat(summary.totalExpenses()).isEqualByComparingTo("750.00");
        assertThat(summary.globalBalance()).isEqualByComparingTo("4250.00");
        assertThat(summary.totalBudgetLimit()).isEqualByComparingTo("1200.00");
        assertThat(summary.totalBudgetCommitted()).isEqualByComparingTo("550.00");
        assertThat(summary.totalBudgetRemaining()).isEqualByComparingTo("650.00");
        assertThat(summary.activeAlertCount()).isEqualTo(1);
        assertThat(summary.unreadAlertCount()).isEqualTo(1);
        assertThat(summary.categories()).hasSize(2);
    }

    @Test
    @DisplayName("ConcurrencyRetryExecutor retries transient lock failures in clean transactions and does not retry business errors")
    void shouldRetryOnlyTransientConcurrencyFailures() {
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any())).thenAnswer(inv -> new SimpleTransactionStatus());
        ConcurrencyRetryExecutor retryExecutor = new ConcurrencyRetryExecutor(txManager);

        AtomicInteger attempts = new AtomicInteger(0);
        String result = retryExecutor.executeInTransactionWithRetry(() -> {
            if (attempts.incrementAndGet() < 3) {
                throw new CannotAcquireLockException("Simulated lock contention");
            }
            return "recovered";
        });

        assertThat(result).isEqualTo("recovered");
        assertThat(attempts.get()).isEqualTo(3);
        verify(txManager, times(2)).rollback(any());
        verify(txManager, times(1)).commit(any());

        AtomicInteger businessAttempts = new AtomicInteger(0);
        assertThatThrownBy(() -> retryExecutor.executeInTransactionWithRetry(() -> {
            businessAttempts.incrementAndGet();
            throw new IllegalArgumentException("Validation failure");
        })).isInstanceOf(IllegalArgumentException.class);
        assertThat(businessAttempts.get()).isEqualTo(1);

        AtomicInteger jpaLockAttempts = new AtomicInteger(0);
        String jpaRecovered = retryExecutor.executeInTransactionWithRetry(() -> {
            if (jpaLockAttempts.incrementAndGet() < 2) {
                throw new RuntimeException("Commit-time lock failure", new PessimisticLockException("Lock timeout"));
            }
            return "jpa-recovered";
        });
        assertThat(jpaRecovered).isEqualTo("jpa-recovered");
        assertThat(jpaLockAttempts.get()).isEqualTo(2);
    }
}
