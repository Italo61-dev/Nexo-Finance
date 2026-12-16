package com.nexofinance.backend.domain.budget;

import com.nexofinance.backend.common.concurrency.ConcurrencyRetryExecutor;
import com.nexofinance.backend.domain.budget.dto.AlertResponseDTO;
import com.nexofinance.backend.domain.budget.dto.BudgetDetailResponseDTO;
import com.nexofinance.backend.domain.budget.dto.BudgetRequestDTO;
import com.nexofinance.backend.domain.budget.dto.BudgetUpdateRequestDTO;
import com.nexofinance.backend.domain.budget.exception.AlertNotFoundException;
import com.nexofinance.backend.domain.budget.exception.BudgetAlreadyExistsException;
import com.nexofinance.backend.domain.budget.exception.BudgetNotFoundException;
import com.nexofinance.backend.domain.category.Category;
import com.nexofinance.backend.domain.category.CategoryRepository;
import com.nexofinance.backend.domain.category.CategoryType;
import com.nexofinance.backend.domain.category.exception.CategoryNotFoundException;
import com.nexofinance.backend.domain.user.Role;
import com.nexofinance.backend.domain.user.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BudgetServiceTest {

    @Mock
    private CategoryBudgetRepository categoryBudgetRepository;

    @Mock
    private CategoryAlertRepository categoryAlertRepository;

    @Mock
    private CategoryRepository categoryRepository;

    private Clock fixedClock;
    private BudgetService budgetService;
    private User user;
    private User otherUser;
    private Category globalExpenseCategory;
    private Category privateExpenseCategory;

    @BeforeEach
    void setUp() {
        fixedClock = Clock.fixed(Instant.parse("2026-12-14T15:00:00Z"), ZoneOffset.UTC);
        BudgetCalculationService calculationService = new BudgetCalculationService(
                categoryBudgetRepository,
                categoryAlertRepository,
                fixedClock
        );
        ConcurrencyRetryExecutor passThroughRetry = new ConcurrencyRetryExecutor(mock(PlatformTransactionManager.class)) {
            @Override
            public <T> T executeInTransactionWithRetry(Supplier<T> operation) {
                return operation.get();
            }
        };
        budgetService = new BudgetService(
                categoryBudgetRepository,
                categoryAlertRepository,
                categoryRepository,
                calculationService,
                passThroughRetry
        );

        user = User.builder()
                .id(1L)
                .name("Usuário")
                .email("usuario@test.com")
                .role(Role.ROLE_USER)
                .active(true)
                .build();

        otherUser = User.builder()
                .id(2L)
                .name("Outro")
                .email("outro@test.com")
                .role(Role.ROLE_USER)
                .active(true)
                .build();

        globalExpenseCategory = Category.builder()
                .id(10L)
                .user(null)
                .name("Alimentação")
                .type(CategoryType.EXPENSE)
                .active(true)
                .build();

        privateExpenseCategory = Category.builder()
                .id(20L)
                .user(user)
                .name("Assinaturas")
                .type(CategoryType.EXPENSE)
                .active(true)
                .build();
    }

    @Test
    @DisplayName("Classifies all four alert statuses using exact BigDecimal arithmetic")
    void shouldClassifyFourAlertTiersAccurately() {
        BigDecimal limit = new BigDecimal("1000.00");
        BigDecimal alertPct = new BigDecimal("80.00");

        assertThat(AlertStatus.classify(new BigDecimal("0.00"), limit, alertPct)).isEqualTo(AlertStatus.NORMAL);
        assertThat(AlertStatus.classify(new BigDecimal("799.99"), limit, alertPct)).isEqualTo(AlertStatus.NORMAL);
        assertThat(AlertStatus.classify(new BigDecimal("800.00"), limit, alertPct)).isEqualTo(AlertStatus.WARNING);
        assertThat(AlertStatus.classify(new BigDecimal("999.99"), limit, alertPct)).isEqualTo(AlertStatus.WARNING);
        assertThat(AlertStatus.classify(new BigDecimal("1000.00"), limit, alertPct)).isEqualTo(AlertStatus.LIMIT_REACHED);
        assertThat(AlertStatus.classify(new BigDecimal("1000.01"), limit, alertPct)).isEqualTo(AlertStatus.EXCEEDED);
    }

    @Test
    @DisplayName("Handles alertPercentage = 100% edge case without passing through WARNING")
    void shouldHandleOneHundredPercentAlertEdgeCase() {
        BigDecimal limit = new BigDecimal("1000.00");
        BigDecimal alertPct = new BigDecimal("100.00");

        assertThat(AlertStatus.classify(new BigDecimal("999.99"), limit, alertPct)).isEqualTo(AlertStatus.NORMAL);
        assertThat(AlertStatus.classify(new BigDecimal("1000.00"), limit, alertPct)).isEqualTo(AlertStatus.LIMIT_REACHED);
        assertThat(AlertStatus.classify(new BigDecimal("1000.01"), limit, alertPct)).isEqualTo(AlertStatus.EXCEEDED);
    }

    @Test
    @DisplayName("AlertStatus enum values match CK_ALERT_STATUS database constraint")
    void shouldMatchDatabaseAlertStatusConstraintValues() {
        assertThat(AlertStatus.values()).containsExactly(
                AlertStatus.NORMAL,
                AlertStatus.WARNING,
                AlertStatus.LIMIT_REACHED,
                AlertStatus.EXCEEDED
        );
    }

    @Test
    @DisplayName("Inherits defaultAlertPercentage from user financial profile when omitted")
    void shouldInheritProfileDefaultAlertPercentageWhenOmitted() {
        BudgetRequestDTO request = new BudgetRequestDTO(10L, "2026-12", new BigDecimal("1000.00"), null);

        when(categoryRepository.findById(10L)).thenReturn(Optional.of(globalExpenseCategory));
        when(categoryBudgetRepository.existsByUser_IdAndCategory_IdAndReferenceMonth(1L, 10L, "2026-12"))
                .thenReturn(false);
        when(categoryBudgetRepository.save(any(CategoryBudget.class))).thenAnswer(inv -> {
            CategoryBudget b = inv.getArgument(0);
            b.setId(100L);
            return b;
        });
        when(categoryBudgetRepository.findDefaultAlertPercentageByUserId(1L))
                .thenReturn(Optional.of(new BigDecimal("70.00")));
        when(categoryBudgetRepository.sumExpenseAmountByUserAndCategoryAndPlanningMonth(1L, 10L, "2026-12"))
                .thenReturn(new BigDecimal("700.00"));
        when(categoryAlertRepository.findByUser_IdAndCategory_IdAndReferenceMonth(1L, 10L, "2026-12"))
                .thenReturn(Optional.empty());
        when(categoryAlertRepository.saveAndFlush(any(CategoryAlert.class))).thenAnswer(inv -> {
            CategoryAlert a = inv.getArgument(0);
            a.setId(200L);
            return a;
        });

        BudgetDetailResponseDTO response = budgetService.createBudget(request, user);

        assertThat(response.budget().alertPercentage()).isEqualByComparingTo("70.00");
        assertThat(response.budget().inheritedAlertPercentage()).isTrue();
        assertThat(response.spentAmount()).isEqualByComparingTo("700.00");
        assertThat(response.remainingAmount()).isEqualByComparingTo("300.00");
        assertThat(response.reachedPercentage()).isEqualByComparingTo("70.00");
        assertThat(response.alertStatus()).isEqualTo(AlertStatus.WARNING);
        assertThat(response.alert().notifiedAt()).isEqualTo(LocalDateTime.of(2026, 12, 14, 15, 0));
        assertThat(response.alert().read()).isFalse();
    }

    @Test
    @DisplayName("Falls back to 80% when alertPercentage is omitted and user has no financial profile")
    void shouldFallbackToEightyPercentWhenNoProfileExists() {
        BudgetRequestDTO request = new BudgetRequestDTO(20L, "2026-12", new BigDecimal("500.00"), null);

        when(categoryRepository.findById(20L)).thenReturn(Optional.of(privateExpenseCategory));
        when(categoryBudgetRepository.existsByUser_IdAndCategory_IdAndReferenceMonth(1L, 20L, "2026-12"))
                .thenReturn(false);
        when(categoryBudgetRepository.save(any(CategoryBudget.class))).thenAnswer(inv -> {
            CategoryBudget b = inv.getArgument(0);
            b.setId(101L);
            return b;
        });
        when(categoryBudgetRepository.findDefaultAlertPercentageByUserId(1L)).thenReturn(Optional.empty());
        when(categoryBudgetRepository.sumExpenseAmountByUserAndCategoryAndPlanningMonth(1L, 20L, "2026-12"))
                .thenReturn(BigDecimal.ZERO);
        when(categoryAlertRepository.findByUser_IdAndCategory_IdAndReferenceMonth(1L, 20L, "2026-12"))
                .thenReturn(Optional.empty());
        when(categoryAlertRepository.saveAndFlush(any(CategoryAlert.class))).thenAnswer(inv -> {
            CategoryAlert a = inv.getArgument(0);
            a.setId(201L);
            return a;
        });

        BudgetDetailResponseDTO response = budgetService.createBudget(request, user);

        assertThat(response.budget().alertPercentage()).isEqualByComparingTo("80.00");
        assertThat(response.alertStatus()).isEqualTo(AlertStatus.NORMAL);
        assertThat(response.alert().notifiedAt()).isNull();
    }

    @Test
    @DisplayName("Blocks creating budget for another user's private category, inactive category, or INCOME category")
    void shouldRejectInvalidOrUnauthorizedCategories() {
        Category otherUsersCategory = Category.builder()
                .id(30L).user(otherUser).name("Segredo").type(CategoryType.EXPENSE).active(true).build();
        Category inactiveCategory = Category.builder()
                .id(31L).user(user).name("Antiga").type(CategoryType.EXPENSE).active(false).build();
        Category incomeCategory = Category.builder()
                .id(32L).user(user).name("Salário").type(CategoryType.INCOME).active(true).build();

        when(categoryRepository.findById(30L)).thenReturn(Optional.of(otherUsersCategory));
        when(categoryRepository.findById(31L)).thenReturn(Optional.of(inactiveCategory));
        when(categoryRepository.findById(32L)).thenReturn(Optional.of(incomeCategory));

        assertThatThrownBy(() -> budgetService.createBudget(
                new BudgetRequestDTO(30L, "2026-12", new BigDecimal("100.00"), null), user))
                .isInstanceOf(CategoryNotFoundException.class);

        assertThatThrownBy(() -> budgetService.createBudget(
                new BudgetRequestDTO(31L, "2026-12", new BigDecimal("100.00"), null), user))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("desativada");

        assertThatThrownBy(() -> budgetService.createBudget(
                new BudgetRequestDTO(32L, "2026-12", new BigDecimal("100.00"), null), user))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("EXPENSE");

        verify(categoryBudgetRepository, never()).save(any());
    }

    @Test
    @DisplayName("Rejects duplicate budget for the same user, category, and reference month")
    void shouldRejectDuplicateBudget() {
        when(categoryRepository.findById(10L)).thenReturn(Optional.of(globalExpenseCategory));
        when(categoryBudgetRepository.existsByUser_IdAndCategory_IdAndReferenceMonth(1L, 10L, "2026-12"))
                .thenReturn(true);

        assertThatThrownBy(() -> budgetService.createBudget(
                new BudgetRequestDTO(10L, "2026-12", new BigDecimal("800.00"), new BigDecimal("80.00")), user))
                .isInstanceOf(BudgetAlreadyExistsException.class);
        verify(categoryBudgetRepository, never()).save(any());
    }

    @Test
    @DisplayName("Reopens read=false only on severity escalation, preserving read=true on maintenance and regression")
    void shouldEnforceReadSemanticsAcrossAlertStatusTransitions() {
        CategoryBudget budget = CategoryBudget.builder()
                .id(50L)
                .user(user)
                .category(globalExpenseCategory)
                .referenceMonth("2026-12")
                .limitAmount(new BigDecimal("1000.00"))
                .alertPercentage(new BigDecimal("80.00"))
                .build();

        LocalDateTime initialNotified = LocalDateTime.of(2026, 12, 10, 10, 0);
        CategoryAlert existingAlert = CategoryAlert.builder()
                .id(60L)
                .user(user)
                .category(globalExpenseCategory)
                .referenceMonth("2026-12")
                .alertStatus(AlertStatus.WARNING)
                .spentAmount(new BigDecimal("850.00"))
                .reachedPercentage(new BigDecimal("85.00"))
                .notifiedAt(initialNotified)
                .read(true)
                .build();

        when(categoryBudgetRepository.findByIdAndUserIdForUpdate(50L, 1L)).thenReturn(Optional.of(budget));
        when(categoryBudgetRepository.saveAndFlush(any(CategoryBudget.class))).thenAnswer(inv -> inv.getArgument(0));
        when(categoryBudgetRepository.findDefaultAlertPercentageByUserId(1L)).thenReturn(Optional.empty());
        when(categoryAlertRepository.findByUser_IdAndCategory_IdAndReferenceMonth(1L, 10L, "2026-12"))
                .thenReturn(Optional.of(existingAlert));
        when(categoryAlertRepository.saveAndFlush(any(CategoryAlert.class))).thenAnswer(inv -> inv.getArgument(0));

        // 1. Same severity tier (WARNING -> WARNING): preserves read=true and notifiedAt
        when(categoryBudgetRepository.sumExpenseAmountByUserAndCategoryAndPlanningMonth(1L, 10L, "2026-12"))
                .thenReturn(new BigDecimal("850.00"));
        BudgetDetailResponseDTO maintained = budgetService.updateBudget(
                50L, new BudgetUpdateRequestDTO(new BigDecimal("950.00"), new BigDecimal("80.00")), 1L);
        assertThat(maintained.alertStatus()).isEqualTo(AlertStatus.WARNING);
        assertThat(maintained.alert().read()).isTrue();
        assertThat(maintained.alert().notifiedAt()).isEqualTo(initialNotified);

        // 2. Regression (WARNING -> NORMAL): preserves read=true
        BudgetDetailResponseDTO regressed = budgetService.updateBudget(
                50L, new BudgetUpdateRequestDTO(new BigDecimal("2000.00"), new BigDecimal("80.00")), 1L);
        assertThat(regressed.alertStatus()).isEqualTo(AlertStatus.NORMAL);
        assertThat(regressed.alert().read()).isTrue();

        // 3. Escalation (NORMAL -> LIMIT_REACHED): reopens read=false and updates notifiedAt
        BudgetDetailResponseDTO escalated = budgetService.updateBudget(
                50L, new BudgetUpdateRequestDTO(new BigDecimal("850.00"), new BigDecimal("80.00")), 1L);
        assertThat(escalated.alertStatus()).isEqualTo(AlertStatus.LIMIT_REACHED);
        assertThat(escalated.alert().read()).isFalse();
        assertThat(escalated.alert().notifiedAt()).isEqualTo(LocalDateTime.of(2026, 12, 14, 15, 0));
    }

    @Test
    @DisplayName("Marks alert as read for owner and throws AlertNotFoundException for another user")
    void shouldMarkAlertAsReadAndIsolateOtherUsers() {
        CategoryAlert alert = CategoryAlert.builder()
                .id(70L)
                .user(user)
                .category(globalExpenseCategory)
                .referenceMonth("2026-12")
                .alertStatus(AlertStatus.WARNING)
                .spentAmount(new BigDecimal("800.00"))
                .reachedPercentage(new BigDecimal("80.00"))
                .read(false)
                .build();

        when(categoryAlertRepository.findByIdAndUserIdWithCategory(70L, 1L)).thenReturn(Optional.of(alert));
        when(categoryAlertRepository.findByIdAndUserIdWithCategory(70L, 2L)).thenReturn(Optional.empty());
        when(categoryAlertRepository.saveAndFlush(any(CategoryAlert.class))).thenAnswer(inv -> inv.getArgument(0));

        AlertResponseDTO response = budgetService.markAlertAsRead(70L, 1L);
        assertThat(response.read()).isTrue();

        assertThatThrownBy(() -> budgetService.markAlertAsRead(70L, 2L))
                .isInstanceOf(AlertNotFoundException.class);
    }

    @Test
    @DisplayName("Defaults listBudgets month to current clock month and rejects invalid month formats")
    void shouldDefaultListBudgetsMonthAndRejectInvalidMonth() {
        when(categoryBudgetRepository.findByUserIdAndReferenceMonthOrderByCategoryName(1L, "2026-12"))
                .thenReturn(List.of());

        assertThat(budgetService.listBudgets(1L, null)).isEmpty();
        verify(categoryBudgetRepository).findByUserIdAndReferenceMonthOrderByCategoryName(1L, "2026-12");

        assertThatThrownBy(() -> budgetService.listBudgets(1L, "2026-13"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("YYYY-MM");
    }

    @Test
    @DisplayName("Throws BudgetNotFoundException when finding or updating another user's budget")
    void shouldThrowBudgetNotFoundForAnotherUser() {
        when(categoryBudgetRepository.findByIdAndUserIdWithCategory(99L, 2L)).thenReturn(Optional.empty());
        when(categoryBudgetRepository.findByIdAndUserIdForUpdate(99L, 2L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> budgetService.findById(99L, 2L))
                .isInstanceOf(BudgetNotFoundException.class);
        assertThatThrownBy(() -> budgetService.updateBudget(
                99L, new BudgetUpdateRequestDTO(new BigDecimal("100.00"), null), 2L))
                .isInstanceOf(BudgetNotFoundException.class);
    }

    @Test
    @DisplayName("recalculateAlertForCategoryMonth returns empty when no budget exists and DTO when present")
    void shouldRecalculateAlertForCategoryMonthSafely() {
        when(categoryBudgetRepository.findByUserIdAndCategoryIdAndReferenceMonthForUpdate(1L, 10L, "2026-12"))
                .thenReturn(Optional.empty());

        assertThat(budgetService.recalculateAlertForCategoryMonth(1L, 10L, "2026-12")).isEmpty();

        CategoryBudget budget = CategoryBudget.builder()
                .id(55L)
                .user(user)
                .category(globalExpenseCategory)
                .referenceMonth("2026-12")
                .limitAmount(new BigDecimal("0.01"))
                .alertPercentage(new BigDecimal("80.00"))
                .build();

        when(categoryBudgetRepository.findByUserIdAndCategoryIdAndReferenceMonthForUpdate(1L, 10L, "2026-12"))
                .thenReturn(Optional.of(budget));
        when(categoryBudgetRepository.findDefaultAlertPercentageByUserId(1L)).thenReturn(Optional.empty());
        when(categoryBudgetRepository.sumExpenseAmountByUserAndCategoryAndPlanningMonth(1L, 10L, "2026-12"))
                .thenReturn(new BigDecimal("100000.00"));
        when(categoryAlertRepository.findByUser_IdAndCategory_IdAndReferenceMonth(1L, 10L, "2026-12"))
                .thenReturn(Optional.empty());
        when(categoryAlertRepository.saveAndFlush(any(CategoryAlert.class))).thenAnswer(inv -> {
            CategoryAlert a = inv.getArgument(0);
            a.setId(300L);
            return a;
        });

        Optional<AlertResponseDTO> recalculated = budgetService.recalculateAlertForCategoryMonth(1L, 10L, "2026-12");

        assertThat(recalculated).isPresent();
        assertThat(recalculated.get().alertStatus()).isEqualTo(AlertStatus.EXCEEDED);
        assertThat(recalculated.get().reachedPercentage()).isEqualByComparingTo("99999.99");
        assertThat(recalculated.get().categoryName()).isEqualTo("Alimentação");
    }

    @Test
    @DisplayName("listAlerts filters untriggered NORMAL rows by default and supports includeNormal=true")
    void shouldFilterUntriggeredNormalAlertsByDefault() {
        when(categoryAlertRepository.findTriggeredByUserIdAndReferenceMonthOrderByCategoryName(1L, "2026-12"))
                .thenReturn(List.of());
        when(categoryAlertRepository.findByUserIdAndReferenceMonthOrderByCategoryName(1L, "2026-12"))
                .thenReturn(List.of());
        when(categoryAlertRepository.findTriggeredByUserIdOrderByReferenceMonthDescCategoryNameAsc(1L))
                .thenReturn(List.of());
        when(categoryAlertRepository.findAllByUserIdOrderByReferenceMonthDescCategoryNameAsc(1L))
                .thenReturn(List.of());

        assertThat(budgetService.listAlerts(1L, "2026-12", false)).isEmpty();
        assertThat(budgetService.listAlerts(1L, "2026-12", true)).isEmpty();
        assertThat(budgetService.listAlerts(1L, null, false)).isEmpty();
        assertThat(budgetService.listAlerts(1L, null, true)).isEmpty();

        verify(categoryAlertRepository).findTriggeredByUserIdAndReferenceMonthOrderByCategoryName(1L, "2026-12");
        verify(categoryAlertRepository).findByUserIdAndReferenceMonthOrderByCategoryName(1L, "2026-12");
        verify(categoryAlertRepository).findTriggeredByUserIdOrderByReferenceMonthDescCategoryNameAsc(1L);
        verify(categoryAlertRepository).findAllByUserIdOrderByReferenceMonthDescCategoryNameAsc(1L);
    }
}
