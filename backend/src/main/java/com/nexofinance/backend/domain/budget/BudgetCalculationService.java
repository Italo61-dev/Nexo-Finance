package com.nexofinance.backend.domain.budget;

import com.nexofinance.backend.domain.budget.dto.AlertResponseDTO;
import com.nexofinance.backend.domain.budget.dto.BudgetDetailResponseDTO;
import com.nexofinance.backend.domain.budget.dto.MonthlyPlanningSummaryResponseDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Core budget consumption and alert calculation engine (Issues #79 and #81).
 * Aggregates valid non-canceled expenses strictly by validated planning_month (YYYY-MM),
 * classifies alerts with exact BigDecimal arithmetic, and acquires budget locks in ascending
 * deterministic order (categoryId, planningMonth) inside the caller's transaction.
 */
@Service
@RequiredArgsConstructor
public class BudgetCalculationService {

    public static final BigDecimal DEFAULT_ALERT_PERCENTAGE = new BigDecimal("80.00");
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");
    private static final BigDecimal MAX_REACHED_PERCENTAGE = new BigDecimal("99999.99");
    private static final Pattern PLANNING_MONTH_PATTERN = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])$");

    private final CategoryBudgetRepository categoryBudgetRepository;
    private final CategoryAlertRepository categoryAlertRepository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public MonthlyPlanningSummaryResponseDTO getMonthlySummary(Long userId, String planningMonth) {
        String normalizedMonth = resolveOrValidateMonth(planningMonth);

        BigDecimal totalIncome = scaleZeroSafe(
                categoryBudgetRepository.sumTransactionAmountByUserAndPlanningMonthAndType(userId, normalizedMonth, "INCOME")
        );
        BigDecimal totalExpenses = scaleZeroSafe(
                categoryBudgetRepository.sumTransactionAmountByUserAndPlanningMonthAndType(userId, normalizedMonth, "EXPENSE")
        );
        BigDecimal globalBalance = totalIncome.subtract(totalExpenses);

        List<CategoryBudget> budgets = categoryBudgetRepository
                .findByUserIdAndReferenceMonthOrderByCategoryName(userId, normalizedMonth);

        BigDecimal userDefaultPercentage = resolveUserDefaultAlertPercentage(userId);
        Map<Long, CategoryAlert> alertsByCategoryId = categoryAlertRepository
                .findByUserIdAndReferenceMonthOrderByCategoryName(userId, normalizedMonth)
                .stream()
                .collect(Collectors.toMap(alert -> alert.getCategory().getId(), Function.identity()));

        Map<Long, BigDecimal> planned = plannedByCategory(userId, normalizedMonth);
        List<BudgetDetailResponseDTO> details = budgets.stream()
                .map(budget -> {
                    BigDecimal effectivePercentage = effectiveAlertPercentage(budget, userDefaultPercentage);
                    CategoryAlert alert = alertsByCategoryId.get(budget.getCategory().getId());
                    return BudgetDetailResponseDTO.of(budget, effectivePercentage, alert, planned.get(budget.getCategory().getId()));
                })
                .toList();

        BigDecimal totalBudgetLimit = details.stream()
                .map(d -> d.budget().limitAmount())
                .reduce(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP), BigDecimal::add);

        BigDecimal totalBudgetCommitted = details.stream()
                .map(BudgetDetailResponseDTO::spentAmount)
                .reduce(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP), BigDecimal::add);

        BigDecimal totalBudgetRemaining = totalBudgetLimit.subtract(totalBudgetCommitted);

        int activeAlertCount = (int) details.stream()
                .filter(d -> d.alertStatus() != AlertStatus.NORMAL)
                .count();

        int unreadAlertCount = (int) details.stream()
                .filter(d -> d.alert() != null
                        && (d.alertStatus() != AlertStatus.NORMAL || d.alert().notifiedAt() != null)
                        && !d.alert().read())
                .count();

        return new MonthlyPlanningSummaryResponseDTO(
                normalizedMonth,
                totalIncome,
                totalExpenses,
                globalBalance,
                totalBudgetLimit,
                totalBudgetCommitted,
                totalBudgetRemaining,
                activeAlertCount,
                unreadAlertCount,
                details
        );
    }

    /**
     * Deduplicates and sorts affected (categoryId, planningMonth) contexts deterministically
     * before acquiring PESSIMISTIC_WRITE locks, preventing deadlocks under concurrent edits.
     * Participates in the caller's transaction so transaction persistence and alert updates are atomic.
     */
    @Transactional
    public void recalculateContexts(Long userId, Collection<PlanningContext> contexts) {
        if (contexts == null || contexts.isEmpty()) {
            return;
        }
        TreeSet<PlanningContext> orderedUnique = new TreeSet<>(contexts);
        // Um lançamento num mês ainda não aberto (ex.: parcela do cartão) já conta no teto desse mês
        orderedUnique.stream().map(PlanningContext::planningMonth).distinct().sorted()
                .forEach(month -> ensureMonthPrepared(userId, month));
        BigDecimal userDefaultPercentage = resolveUserDefaultAlertPercentage(userId);
        for (PlanningContext context : orderedUnique) {
            String normalizedMonth = validatePlanningMonth(context.planningMonth());
            categoryBudgetRepository
                    .findByUserIdAndCategoryIdAndReferenceMonthForUpdate(userId, context.categoryId(), normalizedMonth)
                    .ifPresent(budget -> recalculateAlertForBudget(
                            budget,
                            effectiveAlertPercentage(budget, userDefaultPercentage)
                    ));
        }
    }

    @Transactional
    public Optional<AlertResponseDTO> recalculateContext(Long userId, Long categoryId, String planningMonth) {
        String normalizedMonth = validatePlanningMonth(planningMonth);
        return categoryBudgetRepository
                .findByUserIdAndCategoryIdAndReferenceMonthForUpdate(userId, categoryId, normalizedMonth)
                .map(budget -> {
                    BigDecimal effectivePercentage = effectiveAlertPercentage(
                            budget,
                            resolveUserDefaultAlertPercentage(userId)
                    );
                    CategoryAlert saved = recalculateAlertForBudget(budget, effectivePercentage);
                    return AlertResponseDTO.fromEntity(saved);
                });
    }

    /**
     * Tetos recorrentes (Issue #110): na primeira vez que um mês é usado, ele recebe os tetos
     * do último mês preparado antes dele. Um mês já preparado nunca é preenchido de novo,
     * então um mês esvaziado de propósito continua vazio.
     */
    @Transactional
    public void ensureMonthPrepared(Long userId, String planningMonth) {
        String month = validatePlanningMonth(planningMonth);
        if (categoryBudgetRepository.markMonthPrepared(userId, month) == 0) {
            return;
        }
        String source = categoryBudgetRepository.findLatestPreparedMonthBefore(userId, month);
        if (source == null) {
            return;
        }
        List<CategoryBudget> sourceBudgets = categoryBudgetRepository.findByUserIdAndReferenceMonthOrderByCategoryName(userId, source);
        if (sourceBudgets.isEmpty()) {
            return;
        }
        java.util.Set<Long> existing = categoryBudgetRepository.findByUserIdAndReferenceMonthOrderByCategoryName(userId, month)
                .stream().map(b -> b.getCategory().getId()).collect(Collectors.toSet());
        BigDecimal userDefaultPercentage = resolveUserDefaultAlertPercentage(userId);
        for (CategoryBudget budget : sourceBudgets) {
            if (existing.contains(budget.getCategory().getId()) || !Boolean.TRUE.equals(budget.getCategory().getActive())) {
                continue;
            }
            CategoryBudget copy = categoryBudgetRepository.save(CategoryBudget.builder()
                    .user(budget.getUser())
                    .category(budget.getCategory())
                    .referenceMonth(month)
                    .limitAmount(budget.getLimitAmount())
                    .alertPercentage(budget.getAlertPercentage())
                    .build());
            recalculateAlertForBudget(copy, effectiveAlertPercentage(copy, userDefaultPercentage));
        }
    }

    /** Quanto do gasto de cada categoria no mês ainda é planejado (#187). */
    public Map<Long, BigDecimal> plannedByCategory(Long userId, String planningMonth) {
        return categoryBudgetRepository.sumPlannedByCategory(userId, planningMonth).stream()
                .collect(Collectors.toMap(CategoryBudgetRepository.PlannedRow::getCategoryId, CategoryBudgetRepository.PlannedRow::getAmount));
    }

    @Transactional
    public CategoryAlert recalculateAlertForBudget(CategoryBudget budget, BigDecimal effectiveAlertPercentage) {
        BigDecimal rawSpent = categoryBudgetRepository.sumExpenseAmountByUserAndCategoryAndPlanningMonth(
                budget.getUser().getId(),
                budget.getCategory().getId(),
                budget.getReferenceMonth()
        );
        BigDecimal spentAmount = scaleZeroSafe(rawSpent);
        AlertStatus newStatus = AlertStatus.classify(spentAmount, budget.getLimitAmount(), effectiveAlertPercentage);
        BigDecimal reachedPercentage = calculateReachedPercentage(spentAmount, budget.getLimitAmount());
        LocalDateTime now = LocalDateTime.now(clock);

        CategoryAlert alert = categoryAlertRepository
                .findByUser_IdAndCategory_IdAndReferenceMonth(
                        budget.getUser().getId(),
                        budget.getCategory().getId(),
                        budget.getReferenceMonth()
                )
                .orElse(null);

        if (alert == null) {
            alert = CategoryAlert.builder()
                    .user(budget.getUser())
                    .category(budget.getCategory())
                    .referenceMonth(budget.getReferenceMonth())
                    .alertStatus(newStatus)
                    .spentAmount(spentAmount)
                    .reachedPercentage(reachedPercentage)
                    .notifiedAt(newStatus != AlertStatus.NORMAL ? now : null)
                    .read(false)
                    .build();
        } else {
            AlertStatus previousStatus = alert.getAlertStatus();
            if (newStatus.isMoreSevereThan(previousStatus)) {
                alert.setRead(false);
                alert.setNotifiedAt(now);
            } else if (newStatus != AlertStatus.NORMAL && alert.getNotifiedAt() == null) {
                alert.setNotifiedAt(now);
            }
            alert.setAlertStatus(newStatus);
            alert.setSpentAmount(spentAmount);
            alert.setReachedPercentage(reachedPercentage);
        }

        return categoryAlertRepository.saveAndFlush(alert);
    }

    public BigDecimal calculateReachedPercentage(BigDecimal spentAmount, BigDecimal limitAmount) {
        BigDecimal percentage = spentAmount.multiply(ONE_HUNDRED)
                .divide(limitAmount, 2, RoundingMode.HALF_UP);
        if (percentage.compareTo(MAX_REACHED_PERCENTAGE) > 0) {
            return MAX_REACHED_PERCENTAGE;
        }
        return percentage;
    }

    public BigDecimal resolveUserDefaultAlertPercentage(Long userId) {
        return categoryBudgetRepository.findDefaultAlertPercentageByUserId(userId)
                .filter(value -> value.compareTo(BigDecimal.ZERO) > 0 && value.compareTo(ONE_HUNDRED) <= 0)
                .map(value -> value.setScale(2, RoundingMode.HALF_UP))
                .orElse(DEFAULT_ALERT_PERCENTAGE);
    }

    public BigDecimal effectiveAlertPercentage(CategoryBudget budget, BigDecimal userDefaultPercentage) {
        return budget.getAlertPercentage() != null
                ? budget.getAlertPercentage().setScale(2, RoundingMode.HALF_UP)
                : userDefaultPercentage;
    }

    public String resolveOrValidateMonth(String planningMonth) {
        if (planningMonth == null || planningMonth.isBlank()) {
            return YearMonth.now(clock).toString();
        }
        return validatePlanningMonth(planningMonth);
    }

    public String validatePlanningMonth(String planningMonth) {
        if (planningMonth == null || !PLANNING_MONTH_PATTERN.matcher(planningMonth.trim()).matches()) {
            throw new IllegalArgumentException("O mês de planejamento deve estar no formato YYYY-MM");
        }
        return planningMonth.trim();
    }

    private BigDecimal scaleZeroSafe(BigDecimal value) {
        return (value != null ? value : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }
}
