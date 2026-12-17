package com.nexofinance.backend.domain.onboarding;

import com.nexofinance.backend.domain.account.AccountType;
import com.nexofinance.backend.domain.account.FinancialAccountService;
import com.nexofinance.backend.domain.account.dto.FinancialAccountRequestDTO;
import com.nexofinance.backend.domain.budget.BudgetCalculationService;
import com.nexofinance.backend.domain.budget.BudgetService;
import com.nexofinance.backend.domain.budget.dto.BudgetRequestDTO;
import com.nexofinance.backend.domain.category.exception.CategoryNotFoundException;
import com.nexofinance.backend.domain.onboarding.dto.FixedExpenseRequestDTO;
import com.nexofinance.backend.domain.onboarding.dto.OnboardingLimitRequestDTO;
import com.nexofinance.backend.domain.onboarding.dto.OnboardingRequestDTO;
import com.nexofinance.backend.domain.onboarding.dto.OnboardingSummaryResponseDTO;
import com.nexofinance.backend.domain.user.Role;
import com.nexofinance.backend.domain.user.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OnboardingServiceTest {

    private static final String MONTH = "2026-12";

    @Mock
    private FinancialProfileRepository financialProfileRepository;
    @Mock
    private FixedExpenseRepository fixedExpenseRepository;
    @Mock
    private FinancialAccountService financialAccountService;
    @Mock
    private BudgetService budgetService;
    @Mock
    private BudgetCalculationService budgetCalculationService;

    @InjectMocks
    private OnboardingService onboardingService;

    private User user;

    @BeforeEach
    void setUp() {
        user = User.builder().id(7L).name("Usuário").email("u@test.com").role(Role.ROLE_USER).active(true).build();
        when(budgetCalculationService.resolveOrValidateMonth(null)).thenReturn(MONTH);
        when(financialProfileRepository.saveAndFlush(any(FinancialProfile.class))).thenAnswer(inv -> inv.getArgument(0));
        when(fixedExpenseRepository.findActiveByUserIdOrderByDescription(7L)).thenReturn(List.of());
        when(budgetService.listBudgets(7L, MONTH)).thenReturn(List.of());
        when(financialAccountService.listAccounts(7L, false)).thenReturn(List.of());
    }

    @Test
    @DisplayName("Status is false when the user has no financial profile yet")
    void shouldReturnNotCompletedWithoutProfile() {
        when(financialProfileRepository.findByUser_Id(7L)).thenReturn(Optional.empty());

        assertThat(onboardingService.checkStatus(7L).onboardingCompleted()).isFalse();
    }

    @Test
    @DisplayName("Status reflects the stored onboarding flag")
    void shouldReturnCompletedFromProfile() {
        when(financialProfileRepository.findByUser_Id(7L))
                .thenReturn(Optional.of(FinancialProfile.builder().onboardingCompleted(true).build()));

        assertThat(onboardingService.checkStatus(7L).onboardingCompleted()).isTrue();
    }

    @Test
    @DisplayName("First onboarding creates profile with default 80%, accounts and ceilings for the current planning month")
    void shouldProcessFirstOnboarding() {
        when(financialProfileRepository.findByUserIdForUpdate(7L)).thenReturn(Optional.empty());
        OnboardingRequestDTO request = new OnboardingRequestDTO(
                new BigDecimal("5000"), true, new BigDecimal("500.5"), null,
                List.of(new FixedExpenseRequestDTO("  Aluguel ", new BigDecimal("1500"))),
                List.of(new OnboardingLimitRequestDTO(3L, new BigDecimal("800"), null)),
                List.of(new FinancialAccountRequestDTO("Nubank", null, AccountType.CHECKING))
        );

        OnboardingSummaryResponseDTO summary = onboardingService.processOnboarding(user, request);

        ArgumentCaptor<FinancialProfile> profileCaptor = ArgumentCaptor.forClass(FinancialProfile.class);
        verify(financialProfileRepository, times(2)).saveAndFlush(profileCaptor.capture());
        FinancialProfile saved = profileCaptor.getValue();
        assertThat(saved.getMonthlyIncome()).isEqualByComparingTo("5000.00");
        assertThat(saved.getExtraIncome()).isEqualByComparingTo("500.50");
        assertThat(saved.getDefaultAlertPercentage()).isEqualByComparingTo("80.00");
        assertThat(saved.getOnboardingCompleted()).isTrue();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<FixedExpense>> expensesCaptor = ArgumentCaptor.forClass(List.class);
        verify(fixedExpenseRepository, times(2)).saveAll(expensesCaptor.capture());
        assertThat(expensesCaptor.getValue()).singleElement()
                .satisfies(expense -> {
                    assertThat(expense.getDescription()).isEqualTo("Aluguel");
                    assertThat(expense.getAmount()).isEqualByComparingTo("1500.00");
                });

        verify(financialAccountService).createAccount(request.accounts().get(0), user);
        verify(budgetService).createBudget(new BudgetRequestDTO(3L, MONTH, new BigDecimal("800"), null), user);
        assertThat(summary.onboardingCompleted()).isTrue();
        assertThat(summary.planningMonth()).isEqualTo(MONTH);
        assertThat(summary.totalIncome()).isEqualByComparingTo("5500.50");
    }

    @Test
    @DisplayName("Reconfiguration keeps the custom alert percentage when omitted and deactivates previous fixed expenses")
    void shouldReconfigureKeepingCustomPercentageAndReplacingFixedExpenses() {
        FinancialProfile existing = FinancialProfile.builder()
                .id(1L).user(user)
                .monthlyIncome(new BigDecimal("3000.00")).extraIncome(BigDecimal.ZERO)
                .defaultAlertPercentage(new BigDecimal("65.00"))
                .onboardingCompleted(true)
                .build();
        FixedExpense oldExpense = FixedExpense.builder().id(10L).user(user)
                .description("Academia").amount(new BigDecimal("100.00")).active(true).build();
        when(financialProfileRepository.findByUserIdForUpdate(7L)).thenReturn(Optional.of(existing));
        when(fixedExpenseRepository.findActiveByUserIdOrderByDescription(7L)).thenReturn(List.of(oldExpense));

        onboardingService.processOnboarding(user, new OnboardingRequestDTO(
                new BigDecimal("4000"), false, null, null, null, null, null));

        assertThat(existing.getMonthlyIncome()).isEqualByComparingTo("4000.00");
        assertThat(existing.getDefaultAlertPercentage()).isEqualByComparingTo("65.00");
        assertThat(oldExpense.getActive()).isFalse();
        verify(financialAccountService, never()).createAccount(any(), any());
        verify(budgetService, never()).createBudget(any(), any());
    }

    @Test
    @DisplayName("Rejects extra income when hasExtraIncome is false")
    void shouldRejectInconsistentExtraIncome() {
        OnboardingRequestDTO request = new OnboardingRequestDTO(
                new BigDecimal("5000"), false, new BigDecimal("100"), null, null, null, null);

        assertThatThrownBy(() -> onboardingService.processOnboarding(user, request))
                .isInstanceOf(IllegalArgumentException.class);
        verify(financialProfileRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("Requires positive extra income when hasExtraIncome is true")
    void shouldRequireExtraIncomeWhenFlagged() {
        OnboardingRequestDTO request = new OnboardingRequestDTO(
                new BigDecimal("5000"), true, BigDecimal.ZERO, null, null, null, null);

        assertThatThrownBy(() -> onboardingService.processOnboarding(user, request))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Rejects the same category twice in the ceilings before persisting anything")
    void shouldRejectDuplicateCategories() {
        OnboardingRequestDTO request = new OnboardingRequestDTO(
                new BigDecimal("5000"), null, null, null, null,
                List.of(new OnboardingLimitRequestDTO(3L, new BigDecimal("100"), null),
                        new OnboardingLimitRequestDTO(3L, new BigDecimal("200"), null)),
                null);

        assertThatThrownBy(() -> onboardingService.processOnboarding(user, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("mais de uma vez");
        verify(financialProfileRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("Rejects duplicate account names (case-insensitive) before persisting anything")
    void shouldRejectDuplicateAccountNames() {
        OnboardingRequestDTO request = new OnboardingRequestDTO(
                new BigDecimal("5000"), null, null, null, null, null,
                List.of(new FinancialAccountRequestDTO("Nubank", null, AccountType.CHECKING),
                        new FinancialAccountRequestDTO(" nubank ", null, AccountType.SAVINGS)));

        assertThatThrownBy(() -> onboardingService.processOnboarding(user, request))
                .isInstanceOf(IllegalArgumentException.class);
        verify(financialAccountService, never()).createAccount(any(), any());
    }

    @Test
    @DisplayName("Does not mark onboarding as completed when a ceiling fails")
    void shouldNotCompleteWhenBudgetFails() {
        when(financialProfileRepository.findByUserIdForUpdate(7L)).thenReturn(Optional.empty());
        when(budgetService.createBudget(any(), eq(user))).thenThrow(new CategoryNotFoundException(99L));
        OnboardingRequestDTO request = new OnboardingRequestDTO(
                new BigDecimal("5000"), null, null, null, null,
                List.of(new OnboardingLimitRequestDTO(99L, new BigDecimal("100"), null)), null);

        assertThatThrownBy(() -> onboardingService.processOnboarding(user, request))
                .isInstanceOf(CategoryNotFoundException.class);

        ArgumentCaptor<FinancialProfile> captor = ArgumentCaptor.forClass(FinancialProfile.class);
        verify(financialProfileRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getOnboardingCompleted()).isFalse();
    }

    @Test
    @DisplayName("Summary computes totals and estimated free balance")
    void shouldBuildSummaryTotals() {
        when(financialProfileRepository.findByUser_Id(7L)).thenReturn(Optional.of(FinancialProfile.builder()
                .monthlyIncome(new BigDecimal("5000.00")).extraIncome(new BigDecimal("1000.00"))
                .defaultAlertPercentage(new BigDecimal("75.00")).onboardingCompleted(true).build()));
        when(fixedExpenseRepository.findActiveByUserIdOrderByDescription(7L)).thenReturn(List.of(
                FixedExpense.builder().id(1L).description("Aluguel").amount(new BigDecimal("1500.00")).build(),
                FixedExpense.builder().id(2L).description("Internet").amount(new BigDecimal("120.00")).build()));

        OnboardingSummaryResponseDTO summary = onboardingService.getSummary(7L);

        assertThat(summary.totalIncome()).isEqualByComparingTo("6000.00");
        assertThat(summary.totalFixedExpenses()).isEqualByComparingTo("1620.00");
        assertThat(summary.estimatedFreeBalance()).isEqualByComparingTo("4380.00");
        assertThat(summary.defaultAlertPercentage()).isEqualByComparingTo("75.00");
        assertThat(summary.totalLimits()).isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("Summary without profile returns zeros and not completed")
    void shouldBuildEmptySummaryWithoutProfile() {
        when(financialProfileRepository.findByUser_Id(7L)).thenReturn(Optional.empty());

        OnboardingSummaryResponseDTO summary = onboardingService.getSummary(7L);

        assertThat(summary.onboardingCompleted()).isFalse();
        assertThat(summary.totalIncome()).isEqualByComparingTo("0.00");
        assertThat(summary.defaultAlertPercentage()).isEqualByComparingTo("80.00");
        verify(fixedExpenseRepository, never()).saveAll(anyList());
    }
}
