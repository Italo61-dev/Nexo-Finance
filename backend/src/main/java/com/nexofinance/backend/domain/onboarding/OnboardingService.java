package com.nexofinance.backend.domain.onboarding;

import com.nexofinance.backend.domain.account.FinancialAccountService;
import com.nexofinance.backend.domain.account.dto.FinancialAccountRequestDTO;
import com.nexofinance.backend.domain.account.dto.FinancialAccountResponseDTO;
import com.nexofinance.backend.domain.budget.BudgetCalculationService;
import com.nexofinance.backend.domain.budget.BudgetService;
import com.nexofinance.backend.domain.budget.dto.BudgetDetailResponseDTO;
import com.nexofinance.backend.domain.budget.dto.BudgetRequestDTO;
import com.nexofinance.backend.domain.budget.dto.BudgetResponseDTO;
import com.nexofinance.backend.domain.onboarding.dto.FixedExpenseRequestDTO;
import com.nexofinance.backend.domain.onboarding.dto.FixedExpenseResponseDTO;
import com.nexofinance.backend.domain.onboarding.dto.OnboardingLimitRequestDTO;
import com.nexofinance.backend.domain.onboarding.dto.OnboardingRequestDTO;
import com.nexofinance.backend.domain.onboarding.dto.OnboardingStatusResponseDTO;
import com.nexofinance.backend.domain.onboarding.dto.OnboardingSummaryResponseDTO;
import com.nexofinance.backend.domain.user.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Guided financial onboarding (Issue #82 / UC02).
 * Profile, fixed expenses, accounts and initial ceilings are persisted in a single transaction:
 * any failure rolls back the whole configuration.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OnboardingService {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    private final FinancialProfileRepository financialProfileRepository;
    private final FixedExpenseRepository fixedExpenseRepository;
    private final FinancialAccountService financialAccountService;
    private final BudgetService budgetService;
    private final BudgetCalculationService budgetCalculationService;

    @Transactional(readOnly = true)
    public OnboardingStatusResponseDTO checkStatus(Long userId) {
        boolean completed = financialProfileRepository.findByUser_Id(userId)
                .map(profile -> Boolean.TRUE.equals(profile.getOnboardingCompleted()))
                .orElse(false);
        return new OnboardingStatusResponseDTO(completed, userId);
    }

    /**
     * Creates the initial configuration or applies a voluntary reconfiguration (RN13).
     * On reconfiguration the profile is updated and active fixed expenses are replaced;
     * duplicate account names or ceilings already defined for the planning month abort the whole operation.
     */
    @Transactional
    public OnboardingSummaryResponseDTO processOnboarding(User user, OnboardingRequestDTO request) {
        Long userId = user.getId();
        BigDecimal extraIncome = resolveExtraIncome(request.hasExtraIncome(), request.extraIncome());
        validateNoDuplicateCategories(request.limitsOrEmpty());
        validateNoDuplicateAccountNames(request.accountsOrEmpty());

        String planningMonth = budgetCalculationService.resolveOrValidateMonth(null);

        FinancialProfile profile = saveProfile(user, request, extraIncome);
        replaceFixedExpenses(user, request.fixedExpensesOrEmpty());

        for (FinancialAccountRequestDTO account : request.accountsOrEmpty()) {
            financialAccountService.createAccount(account, user);
        }

        for (OnboardingLimitRequestDTO limit : request.limitsOrEmpty()) {
            budgetService.createBudget(
                    new BudgetRequestDTO(limit.categoryId(), planningMonth, limit.limitAmount(), limit.alertPercentage()),
                    user
            );
        }

        profile.setOnboardingCompleted(true);
        financialProfileRepository.saveAndFlush(profile);

        log.info("Onboarding concluído para usuário {} ({} gastos fixos, {} contas, {} tetos em {})",
                userId,
                request.fixedExpensesOrEmpty().size(),
                request.accountsOrEmpty().size(),
                request.limitsOrEmpty().size(),
                planningMonth);
        return buildSummary(userId, Optional.of(profile), planningMonth);
    }

    @Transactional // listBudgets prepara o mês (Issue #110)
    public OnboardingSummaryResponseDTO getSummary(Long userId) {
        String planningMonth = budgetCalculationService.resolveOrValidateMonth(null);
        return buildSummary(userId, financialProfileRepository.findByUser_Id(userId), planningMonth);
    }

    private FinancialProfile saveProfile(User user, OnboardingRequestDTO request, BigDecimal extraIncome) {
        Optional<FinancialProfile> existing = financialProfileRepository.findByUserIdForUpdate(user.getId());
        FinancialProfile profile = existing.orElseGet(() -> FinancialProfile.builder()
                .user(user)
                .defaultAlertPercentage(BudgetCalculationService.DEFAULT_ALERT_PERCENTAGE)
                .onboardingCompleted(false)
                .build());

        profile.setMonthlyIncome(scale(request.monthlyIncome()));
        profile.setExtraIncome(extraIncome);
        if (request.defaultAlertPercentage() != null) {
            profile.setDefaultAlertPercentage(scale(request.defaultAlertPercentage()));
        }

        // Flush so the default alert percentage is visible to the budget alert calculation (native query).
        return financialProfileRepository.saveAndFlush(profile);
    }

    private void replaceFixedExpenses(User user, List<FixedExpenseRequestDTO> fixedExpenses) {
        List<FixedExpense> previous = fixedExpenseRepository.findActiveByUserIdOrderByDescription(user.getId());
        previous.forEach(expense -> expense.setActive(false));
        fixedExpenseRepository.saveAll(previous);

        List<FixedExpense> created = fixedExpenses.stream()
                .map(expense -> FixedExpense.builder()
                        .user(user)
                        .description(expense.description().trim())
                        .amount(scale(expense.amount()))
                        .active(true)
                        .build())
                .toList();
        fixedExpenseRepository.saveAll(created);
    }

    private OnboardingSummaryResponseDTO buildSummary(Long userId, Optional<FinancialProfile> profile, String planningMonth) {
        BigDecimal monthlyIncome = profile.map(FinancialProfile::getMonthlyIncome).map(this::scale).orElse(ZERO);
        BigDecimal extraIncome = profile.map(FinancialProfile::getExtraIncome).map(this::scale).orElse(ZERO);
        BigDecimal defaultAlertPercentage = profile.map(FinancialProfile::getDefaultAlertPercentage)
                .map(this::scale)
                .orElse(BudgetCalculationService.DEFAULT_ALERT_PERCENTAGE);
        boolean completed = profile.map(p -> Boolean.TRUE.equals(p.getOnboardingCompleted())).orElse(false);

        List<FixedExpenseResponseDTO> fixedExpenses = fixedExpenseRepository.findActiveByUserIdOrderByDescription(userId)
                .stream()
                .map(FixedExpenseResponseDTO::fromEntity)
                .toList();
        BigDecimal totalFixedExpenses = fixedExpenses.stream()
                .map(FixedExpenseResponseDTO::amount)
                .reduce(ZERO, BigDecimal::add);

        List<BudgetResponseDTO> limits = budgetService.listBudgets(userId, planningMonth).stream()
                .map(BudgetDetailResponseDTO::budget)
                .toList();
        BigDecimal totalLimits = limits.stream()
                .map(BudgetResponseDTO::limitAmount)
                .reduce(ZERO, BigDecimal::add);

        List<FinancialAccountResponseDTO> accounts = financialAccountService.listAccounts(userId, false);

        BigDecimal totalIncome = monthlyIncome.add(extraIncome);
        return new OnboardingSummaryResponseDTO(
                userId,
                completed,
                planningMonth,
                monthlyIncome,
                extraIncome,
                totalIncome,
                defaultAlertPercentage,
                fixedExpenses,
                totalFixedExpenses,
                totalIncome.subtract(totalFixedExpenses),
                limits,
                totalLimits,
                accounts
        );
    }

    private BigDecimal resolveExtraIncome(Boolean hasExtraIncome, BigDecimal extraIncome) {
        boolean informed = extraIncome != null && extraIncome.compareTo(BigDecimal.ZERO) > 0;
        if (Boolean.FALSE.equals(hasExtraIncome) && informed) {
            throw new IllegalArgumentException("Renda extra informada, mas hasExtraIncome é falso");
        }
        if (Boolean.TRUE.equals(hasExtraIncome) && !informed) {
            throw new IllegalArgumentException("Informe uma renda extra maior que zero quando hasExtraIncome for verdadeiro");
        }
        return informed ? scale(extraIncome) : ZERO;
    }

    private void validateNoDuplicateCategories(List<OnboardingLimitRequestDTO> limits) {
        Set<Long> seen = new HashSet<>();
        for (OnboardingLimitRequestDTO limit : limits) {
            if (!seen.add(limit.categoryId())) {
                throw new IllegalArgumentException("A categoria " + limit.categoryId() + " foi informada mais de uma vez nos tetos");
            }
        }
    }

    private void validateNoDuplicateAccountNames(List<FinancialAccountRequestDTO> accounts) {
        Set<String> seen = new HashSet<>();
        for (FinancialAccountRequestDTO account : accounts) {
            String key = account.name().trim().toLowerCase(Locale.ROOT);
            if (!seen.add(key)) {
                throw new IllegalArgumentException("A conta '" + account.name().trim() + "' foi informada mais de uma vez");
            }
        }
    }

    private BigDecimal scale(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
