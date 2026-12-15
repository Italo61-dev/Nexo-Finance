package com.nexofinance.backend.domain.budget;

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
import com.nexofinance.backend.domain.user.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class BudgetService {

    public static final BigDecimal DEFAULT_ALERT_PERCENTAGE = new BigDecimal("80.00");
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");
    private static final BigDecimal MAX_REACHED_PERCENTAGE = new BigDecimal("99999.99");
    private static final Pattern REFERENCE_MONTH_PATTERN = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])$");

    private final CategoryBudgetRepository categoryBudgetRepository;
    private final CategoryAlertRepository categoryAlertRepository;
    private final CategoryRepository categoryRepository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<BudgetDetailResponseDTO> listBudgets(Long userId, String referenceMonth) {
        String normalizedMonth = resolveOrValidateMonth(referenceMonth);
        List<CategoryBudget> budgets = categoryBudgetRepository
                .findByUserIdAndReferenceMonthOrderByCategoryName(userId, normalizedMonth);
        if (budgets.isEmpty()) {
            return List.of();
        }

        BigDecimal userDefaultPercentage = resolveUserDefaultAlertPercentage(userId);
        Map<Long, CategoryAlert> alertsByCategoryId = categoryAlertRepository
                .findByUserIdAndReferenceMonthOrderByCategoryName(userId, normalizedMonth)
                .stream()
                .collect(Collectors.toMap(alert -> alert.getCategory().getId(), Function.identity()));

        return budgets.stream()
                .map(budget -> {
                    BigDecimal effectivePercentage = effectiveAlertPercentage(budget, userDefaultPercentage);
                    CategoryAlert alert = alertsByCategoryId.get(budget.getCategory().getId());
                    return BudgetDetailResponseDTO.of(budget, effectivePercentage, alert);
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public BudgetDetailResponseDTO findById(Long id, Long userId) {
        CategoryBudget budget = categoryBudgetRepository.findByIdAndUserIdWithCategory(id, userId)
                .orElseThrow(() -> new BudgetNotFoundException(id));

        BigDecimal effectivePercentage = effectiveAlertPercentage(budget, resolveUserDefaultAlertPercentage(userId));
        CategoryAlert alert = categoryAlertRepository
                .findByUser_IdAndCategory_IdAndReferenceMonth(userId, budget.getCategory().getId(), budget.getReferenceMonth())
                .orElse(null);

        return BudgetDetailResponseDTO.of(budget, effectivePercentage, alert);
    }

    @Transactional
    public BudgetDetailResponseDTO createBudget(BudgetRequestDTO request, User user) {
        String referenceMonth = validateReferenceMonth(request.referenceMonth());
        validateLimitAmount(request.limitAmount());
        validateAlertPercentage(request.alertPercentage());

        Category category = resolveAllowedExpenseCategory(request.categoryId(), user.getId());

        if (categoryBudgetRepository.existsByUser_IdAndCategory_IdAndReferenceMonth(
                user.getId(), category.getId(), referenceMonth)) {
            throw new BudgetAlreadyExistsException(category.getName(), referenceMonth);
        }

        CategoryBudget budget = CategoryBudget.builder()
                .user(user)
                .category(category)
                .referenceMonth(referenceMonth)
                .limitAmount(request.limitAmount().setScale(2, RoundingMode.HALF_UP))
                .alertPercentage(normalizeAlertPercentage(request.alertPercentage()))
                .build();

        CategoryBudget savedBudget = categoryBudgetRepository.save(budget);
        BigDecimal effectivePercentage = effectiveAlertPercentage(savedBudget, resolveUserDefaultAlertPercentage(user.getId()));
        CategoryAlert alert = recalculateAlertForBudget(savedBudget, effectivePercentage);

        log.info("Orçamento ID {} criado para usuário {} na categoria {} ({})",
                savedBudget.getId(), user.getId(), category.getId(), referenceMonth);
        return BudgetDetailResponseDTO.of(savedBudget, effectivePercentage, alert);
    }

    @Transactional
    public BudgetDetailResponseDTO updateBudget(Long id, BudgetUpdateRequestDTO request, Long userId) {
        validateLimitAmount(request.limitAmount());
        validateAlertPercentage(request.alertPercentage());

        CategoryBudget budget = categoryBudgetRepository.findByIdAndUserIdForUpdate(id, userId)
                .orElseThrow(() -> new BudgetNotFoundException(id));

        budget.setLimitAmount(request.limitAmount().setScale(2, RoundingMode.HALF_UP));
        budget.setAlertPercentage(normalizeAlertPercentage(request.alertPercentage()));
        CategoryBudget updatedBudget = categoryBudgetRepository.saveAndFlush(budget);

        BigDecimal effectivePercentage = effectiveAlertPercentage(updatedBudget, resolveUserDefaultAlertPercentage(userId));
        CategoryAlert alert = recalculateAlertForBudget(updatedBudget, effectivePercentage);

        log.info("Orçamento ID {} atualizado pelo usuário {}", id, userId);
        return BudgetDetailResponseDTO.of(updatedBudget, effectivePercentage, alert);
    }

    @Transactional(readOnly = true)
    public List<AlertResponseDTO> listAlerts(Long userId, String referenceMonth, boolean includeNormal) {
        List<CategoryAlert> alerts;
        if (referenceMonth == null || referenceMonth.isBlank()) {
            alerts = includeNormal
                    ? categoryAlertRepository.findAllByUserIdOrderByReferenceMonthDescCategoryNameAsc(userId)
                    : categoryAlertRepository.findTriggeredByUserIdOrderByReferenceMonthDescCategoryNameAsc(userId);
        } else {
            String normalizedMonth = validateReferenceMonth(referenceMonth);
            alerts = includeNormal
                    ? categoryAlertRepository.findByUserIdAndReferenceMonthOrderByCategoryName(userId, normalizedMonth)
                    : categoryAlertRepository.findTriggeredByUserIdAndReferenceMonthOrderByCategoryName(userId, normalizedMonth);
        }
        return alerts.stream().map(AlertResponseDTO::fromEntity).toList();
    }

    @Transactional
    public AlertResponseDTO markAlertAsRead(Long alertId, Long userId) {
        CategoryAlert alert = categoryAlertRepository.findByIdAndUserIdWithCategory(alertId, userId)
                .orElseThrow(() -> new AlertNotFoundException(alertId));

        alert.setRead(true);
        CategoryAlert saved = categoryAlertRepository.saveAndFlush(alert);
        log.info("Alerta ID {} marcado como lido pelo usuário {}", alertId, userId);
        return AlertResponseDTO.fromEntity(saved);
    }

    /**
     * Atomically recalculates and persists the alert state for an existing budget on (userId, categoryId, referenceMonth).
     * Returns an immutable DTO so callers outside a transaction never encounter LazyInitializationException.
     */
    @Transactional
    public Optional<AlertResponseDTO> recalculateAlertForCategoryMonth(Long userId, Long categoryId, String referenceMonth) {
        String normalizedMonth = validateReferenceMonth(referenceMonth);
        return categoryBudgetRepository
                .findByUserIdAndCategoryIdAndReferenceMonthForUpdate(userId, categoryId, normalizedMonth)
                .map(budget -> {
                    BigDecimal effectivePercentage = effectiveAlertPercentage(budget, resolveUserDefaultAlertPercentage(userId));
                    CategoryAlert alert = recalculateAlertForBudget(budget, effectivePercentage);
                    return AlertResponseDTO.fromEntity(alert);
                });
    }

    private CategoryAlert recalculateAlertForBudget(CategoryBudget budget, BigDecimal effectiveAlertPercentage) {
        YearMonth yearMonth = YearMonth.parse(budget.getReferenceMonth());
        LocalDate startDate = yearMonth.atDay(1);
        LocalDate endDate = yearMonth.atEndOfMonth();

        BigDecimal rawSpent = categoryBudgetRepository.sumExpenseAmountByUserAndCategoryBetweenDates(
                budget.getUser().getId(),
                budget.getCategory().getId(),
                startDate,
                endDate
        );
        BigDecimal spentAmount = (rawSpent != null ? rawSpent : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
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

    private BigDecimal calculateReachedPercentage(BigDecimal spentAmount, BigDecimal limitAmount) {
        BigDecimal percentage = spentAmount.multiply(ONE_HUNDRED)
                .divide(limitAmount, 2, RoundingMode.HALF_UP);
        if (percentage.compareTo(MAX_REACHED_PERCENTAGE) > 0) {
            return MAX_REACHED_PERCENTAGE;
        }
        return percentage;
    }

    private Category resolveAllowedExpenseCategory(Long categoryId, Long userId) {
        Category category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new CategoryNotFoundException(categoryId));

        if (!category.isGlobal() && !category.getUser().getId().equals(userId)) {
            log.warn("Acesso negado: usuário {} tentou vincular orçamento à categoria privada ID {} de outro usuário",
                    userId, categoryId);
            throw new CategoryNotFoundException(categoryId);
        }

        if (!Boolean.TRUE.equals(category.getActive())) {
            throw new IllegalArgumentException("Não é permitido criar orçamento para uma categoria desativada.");
        }

        if (category.getType() != CategoryType.EXPENSE) {
            throw new IllegalArgumentException("Orçamentos mensais só podem ser definidos para categorias de despesa (EXPENSE).");
        }

        return category;
    }

    private BigDecimal resolveUserDefaultAlertPercentage(Long userId) {
        return categoryBudgetRepository.findDefaultAlertPercentageByUserId(userId)
                .filter(value -> value.compareTo(BigDecimal.ZERO) > 0 && value.compareTo(ONE_HUNDRED) <= 0)
                .map(value -> value.setScale(2, RoundingMode.HALF_UP))
                .orElse(DEFAULT_ALERT_PERCENTAGE);
    }

    private BigDecimal effectiveAlertPercentage(CategoryBudget budget, BigDecimal userDefaultPercentage) {
        return budget.getAlertPercentage() != null
                ? budget.getAlertPercentage().setScale(2, RoundingMode.HALF_UP)
                : userDefaultPercentage;
    }

    private BigDecimal normalizeAlertPercentage(BigDecimal alertPercentage) {
        return alertPercentage != null ? alertPercentage.setScale(2, RoundingMode.HALF_UP) : null;
    }

    private String resolveOrValidateMonth(String referenceMonth) {
        if (referenceMonth == null || referenceMonth.isBlank()) {
            return YearMonth.now(clock).toString();
        }
        return validateReferenceMonth(referenceMonth);
    }

    private String validateReferenceMonth(String referenceMonth) {
        if (referenceMonth == null || !REFERENCE_MONTH_PATTERN.matcher(referenceMonth.trim()).matches()) {
            throw new IllegalArgumentException("O mês de planejamento deve estar no formato YYYY-MM");
        }
        return referenceMonth.trim();
    }

    private void validateLimitAmount(BigDecimal limitAmount) {
        if (limitAmount == null || limitAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("O teto mensal deve ser maior que zero");
        }
    }

    private void validateAlertPercentage(BigDecimal alertPercentage) {
        if (alertPercentage != null
                && (alertPercentage.compareTo(BigDecimal.ZERO) <= 0 || alertPercentage.compareTo(ONE_HUNDRED) > 0)) {
            throw new IllegalArgumentException("O percentual de alerta deve estar entre 0,01 e 100");
        }
    }
}
