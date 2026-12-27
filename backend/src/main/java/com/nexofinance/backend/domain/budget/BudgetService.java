package com.nexofinance.backend.domain.budget;

import com.nexofinance.backend.common.concurrency.ConcurrencyRetryExecutor;
import com.nexofinance.backend.domain.budget.dto.AlertResponseDTO;
import com.nexofinance.backend.domain.budget.dto.BudgetDetailResponseDTO;
import com.nexofinance.backend.domain.budget.dto.BudgetRequestDTO;
import com.nexofinance.backend.domain.budget.dto.BudgetUpdateRequestDTO;
import com.nexofinance.backend.domain.budget.dto.CommitmentMonthResponseDTO;
import com.nexofinance.backend.domain.budget.dto.MonthlyPlanningSummaryResponseDTO;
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
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class BudgetService {

    public static final BigDecimal DEFAULT_ALERT_PERCENTAGE = BudgetCalculationService.DEFAULT_ALERT_PERCENTAGE;
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");

    private final CategoryBudgetRepository categoryBudgetRepository;
    private final CategoryAlertRepository categoryAlertRepository;
    private final CategoryRepository categoryRepository;
    private final BudgetCalculationService budgetCalculationService;
    private final ConcurrencyRetryExecutor concurrencyRetryExecutor;

    /** Abrir um mês prepara os tetos dele (Issue #110), por isso a transação não é só leitura. */
    @Transactional
    public List<BudgetDetailResponseDTO> listBudgets(Long userId, String referenceMonth) {
        String normalizedMonth = budgetCalculationService.resolveOrValidateMonth(referenceMonth);
        budgetCalculationService.ensureMonthPrepared(userId, normalizedMonth);
        List<CategoryBudget> budgets = categoryBudgetRepository
                .findByUserIdAndReferenceMonthOrderByCategoryName(userId, normalizedMonth);
        if (budgets.isEmpty()) {
            return List.of();
        }

        BigDecimal userDefaultPercentage = budgetCalculationService.resolveUserDefaultAlertPercentage(userId);
        Map<Long, CategoryAlert> alertsByCategoryId = categoryAlertRepository
                .findByUserIdAndReferenceMonthOrderByCategoryName(userId, normalizedMonth)
                .stream()
                .collect(Collectors.toMap(alert -> alert.getCategory().getId(), Function.identity()));

        Map<Long, BigDecimal> planned = budgetCalculationService.plannedByCategory(userId, normalizedMonth);
        return budgets.stream()
                .map(budget -> {
                    BigDecimal effectivePercentage = budgetCalculationService.effectiveAlertPercentage(budget, userDefaultPercentage);
                    CategoryAlert alert = alertsByCategoryId.get(budget.getCategory().getId());
                    return BudgetDetailResponseDTO.of(budget, effectivePercentage, alert, planned.get(budget.getCategory().getId()));
                })
                .toList();
    }

    /** Parcelas vão até 24x: a janela cobre tudo o que já está comprometido. */
    public static final int MAX_COMMITMENT_MONTHS = 24;

    /**
     * Compromissos futuros (#86): o que já está comprometido nos próximos meses de planejamento,
     * a partir do mês seguinte ao atual. Só lê; não prepara os tetos desses meses.
     */
    @Transactional(readOnly = true)
    public List<CommitmentMonthResponseDTO> listCommitments(Long userId, int months) {
        if (months < 1 || months > MAX_COMMITMENT_MONTHS) {
            throw new IllegalArgumentException("Escolha de 1 a " + MAX_COMMITMENT_MONTHS + " meses.");
        }
        YearMonth current = YearMonth.parse(budgetCalculationService.resolveOrValidateMonth(null));
        String from = current.plusMonths(1).toString();
        String until = current.plusMonths(months).toString();

        Map<String, List<CategoryBudgetRepository.CommitmentRow>> byMonth = new LinkedHashMap<>();
        for (CategoryBudgetRepository.CommitmentRow row : categoryBudgetRepository.findCommitments(userId, from, until)) {
            byMonth.computeIfAbsent(row.getPlanningMonth(), key -> new ArrayList<>()).add(row);
        }

        List<CommitmentMonthResponseDTO> result = new ArrayList<>();
        byMonth.forEach((month, rows) -> {
            BigDecimal total = rows.stream().map(CategoryBudgetRepository.CommitmentRow::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add).max(BigDecimal.ZERO);
            if (total.signum() == 0) return;
            long installments = rows.stream().mapToLong(CategoryBudgetRepository.CommitmentRow::getInstallmentCount).sum();
            long items = rows.stream().mapToLong(CategoryBudgetRepository.CommitmentRow::getItemCount).sum();
            List<CommitmentMonthResponseDTO.CategoryCommitment> categories = rows.stream()
                    .filter(row -> row.getAmount().signum() > 0)
                    .map(row -> new CommitmentMonthResponseDTO.CategoryCommitment(
                            row.getCategoryId(), row.getCategoryName(), row.getAmount()))
                    .toList();
            result.add(new CommitmentMonthResponseDTO(month, total, installments, items, categories));
        });
        return result;
    }

    @Transactional
    public MonthlyPlanningSummaryResponseDTO getMonthlySummary(Long userId, String referenceMonth) {
        String normalizedMonth = budgetCalculationService.resolveOrValidateMonth(referenceMonth);
        budgetCalculationService.ensureMonthPrepared(userId, normalizedMonth);
        return budgetCalculationService.getMonthlySummary(userId, normalizedMonth);
    }

    @Transactional(readOnly = true)
    public BudgetDetailResponseDTO findById(Long id, Long userId) {
        CategoryBudget budget = categoryBudgetRepository.findByIdAndUserIdWithCategory(id, userId)
                .orElseThrow(() -> new BudgetNotFoundException(id));

        BigDecimal effectivePercentage = budgetCalculationService.effectiveAlertPercentage(
                budget,
                budgetCalculationService.resolveUserDefaultAlertPercentage(userId)
        );
        CategoryAlert alert = categoryAlertRepository
                .findByUser_IdAndCategory_IdAndReferenceMonth(userId, budget.getCategory().getId(), budget.getReferenceMonth())
                .orElse(null);

        return BudgetDetailResponseDTO.of(budget, effectivePercentage, alert);
    }

    public BudgetDetailResponseDTO createBudget(BudgetRequestDTO request, User user) {
        return concurrencyRetryExecutor.executeInTransactionWithRetry(() -> createBudgetInTransaction(request, user));
    }

    public BudgetDetailResponseDTO updateBudget(Long id, BudgetUpdateRequestDTO request, Long userId) {
        return concurrencyRetryExecutor.executeInTransactionWithRetry(() -> updateBudgetInTransaction(id, request, userId));
    }

    public void deleteBudget(Long id, Long userId) {
        concurrencyRetryExecutor.runInTransactionWithRetry(() -> deleteBudgetInTransaction(id, userId));
    }

    /**
     * Copia os tetos de {@code fromMonth} para {@code toMonth}, ignorando categorias que já têm teto no destino
     * ou que foram arquivadas. Retorna apenas os tetos criados.
     */
    public List<BudgetDetailResponseDTO> copyBudgets(String fromMonth, String toMonth, User user) {
        return concurrencyRetryExecutor.executeInTransactionWithRetry(() -> copyBudgetsInTransaction(fromMonth, toMonth, user));
    }

    @Transactional(readOnly = true)
    public List<AlertResponseDTO> listAlerts(Long userId, String referenceMonth, boolean includeNormal) {
        List<CategoryAlert> alerts;
        if (referenceMonth == null || referenceMonth.isBlank()) {
            alerts = includeNormal
                    ? categoryAlertRepository.findAllByUserIdOrderByReferenceMonthDescCategoryNameAsc(userId)
                    : categoryAlertRepository.findTriggeredByUserIdOrderByReferenceMonthDescCategoryNameAsc(userId);
        } else {
            String normalizedMonth = budgetCalculationService.validatePlanningMonth(referenceMonth);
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
     */
    @Transactional
    public Optional<AlertResponseDTO> recalculateAlertForCategoryMonth(Long userId, Long categoryId, String referenceMonth) {
        return budgetCalculationService.recalculateContext(userId, categoryId, referenceMonth);
    }

    private BudgetDetailResponseDTO createBudgetInTransaction(BudgetRequestDTO request, User user) {
        String referenceMonth = budgetCalculationService.validatePlanningMonth(request.referenceMonth());
        validateLimitAmount(request.limitAmount());
        validateAlertPercentage(request.alertPercentage());

        Category category = resolveAllowedExpenseCategory(request.categoryId(), user.getId());
        budgetCalculationService.ensureMonthPrepared(user.getId(), referenceMonth);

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
        BigDecimal effectivePercentage = budgetCalculationService.effectiveAlertPercentage(
                savedBudget,
                budgetCalculationService.resolveUserDefaultAlertPercentage(user.getId())
        );
        CategoryAlert alert = budgetCalculationService.recalculateAlertForBudget(savedBudget, effectivePercentage);

        // Vale dali para frente: os meses seguintes já preparados também recebem o teto
        BigDecimal userDefaultPercentage = budgetCalculationService.resolveUserDefaultAlertPercentage(user.getId());
        for (String month : categoryBudgetRepository.findPreparedMonthsAfter(user.getId(), referenceMonth)) {
            if (categoryBudgetRepository.existsByUser_IdAndCategory_IdAndReferenceMonth(user.getId(), category.getId(), month)) {
                continue;
            }
            CategoryBudget next = categoryBudgetRepository.save(CategoryBudget.builder()
                    .user(user)
                    .category(category)
                    .referenceMonth(month)
                    .limitAmount(savedBudget.getLimitAmount())
                    .alertPercentage(savedBudget.getAlertPercentage())
                    .build());
            budgetCalculationService.recalculateAlertForBudget(next, budgetCalculationService.effectiveAlertPercentage(next, userDefaultPercentage));
        }

        log.info("Orçamento ID {} criado para usuário {} na categoria {} ({})",
                savedBudget.getId(), user.getId(), category.getId(), referenceMonth);
        return BudgetDetailResponseDTO.of(savedBudget, effectivePercentage, alert);
    }

    private BudgetDetailResponseDTO updateBudgetInTransaction(Long id, BudgetUpdateRequestDTO request, Long userId) {
        validateLimitAmount(request.limitAmount());
        validateAlertPercentage(request.alertPercentage());

        CategoryBudget budget = categoryBudgetRepository.findByIdAndUserIdForUpdate(id, userId)
                .orElseThrow(() -> new BudgetNotFoundException(id));

        budget.setLimitAmount(request.limitAmount().setScale(2, RoundingMode.HALF_UP));
        budget.setAlertPercentage(normalizeAlertPercentage(request.alertPercentage()));
        CategoryBudget updatedBudget = categoryBudgetRepository.saveAndFlush(budget);

        BigDecimal effectivePercentage = budgetCalculationService.effectiveAlertPercentage(
                updatedBudget,
                budgetCalculationService.resolveUserDefaultAlertPercentage(userId)
        );
        CategoryAlert alert = budgetCalculationService.recalculateAlertForBudget(updatedBudget, effectivePercentage);

        // Vale dali para frente: os meses passados ficam como estavam
        BigDecimal userDefaultPercentage = budgetCalculationService.resolveUserDefaultAlertPercentage(userId);
        for (CategoryBudget next : categoryBudgetRepository.findByUserIdAndCategoryIdAfterMonth(
                userId, updatedBudget.getCategory().getId(), updatedBudget.getReferenceMonth())) {
            next.setLimitAmount(updatedBudget.getLimitAmount());
            next.setAlertPercentage(updatedBudget.getAlertPercentage());
            categoryBudgetRepository.save(next);
            budgetCalculationService.recalculateAlertForBudget(next, budgetCalculationService.effectiveAlertPercentage(next, userDefaultPercentage));
        }

        log.info("Orçamento ID {} atualizado pelo usuário {}", id, userId);
        return BudgetDetailResponseDTO.of(updatedBudget, effectivePercentage, alert);
    }

    private void deleteBudgetInTransaction(Long id, Long userId) {
        CategoryBudget budget = categoryBudgetRepository.findByIdAndUserIdWithCategory(id, userId)
                .orElseThrow(() -> new BudgetNotFoundException(id));

        // Remove dali para frente: os meses passados ficam como estavam
        List<CategoryBudget> toRemove = new java.util.ArrayList<>(List.of(budget));
        toRemove.addAll(categoryBudgetRepository.findByUserIdAndCategoryIdAfterMonth(
                userId, budget.getCategory().getId(), budget.getReferenceMonth()));
        for (CategoryBudget item : toRemove) {
            categoryAlertRepository
                    .findByUser_IdAndCategory_IdAndReferenceMonth(userId, item.getCategory().getId(), item.getReferenceMonth())
                    .ifPresent(categoryAlertRepository::delete);
            categoryBudgetRepository.delete(item);
        }
        categoryBudgetRepository.flush();

        log.info("Orçamento ID {} removido pelo usuário {}", id, userId);
    }

    private List<BudgetDetailResponseDTO> copyBudgetsInTransaction(String fromMonth, String toMonth, User user) {
        String source = budgetCalculationService.validatePlanningMonth(fromMonth);
        String target = budgetCalculationService.validatePlanningMonth(toMonth);
        if (source.equals(target)) {
            throw new IllegalArgumentException("O mês de origem e o de destino devem ser diferentes");
        }

        Set<Long> existingCategoryIds = categoryBudgetRepository
                .findByUserIdAndReferenceMonthOrderByCategoryName(user.getId(), target)
                .stream()
                .map(budget -> budget.getCategory().getId())
                .collect(Collectors.toSet());

        BigDecimal userDefaultPercentage = budgetCalculationService.resolveUserDefaultAlertPercentage(user.getId());
        List<BudgetDetailResponseDTO> created = categoryBudgetRepository
                .findByUserIdAndReferenceMonthOrderByCategoryName(user.getId(), source)
                .stream()
                .filter(budget -> !existingCategoryIds.contains(budget.getCategory().getId()))
                .filter(budget -> Boolean.TRUE.equals(budget.getCategory().getActive()))
                .map(budget -> {
                    CategoryBudget copy = categoryBudgetRepository.save(CategoryBudget.builder()
                            .user(user)
                            .category(budget.getCategory())
                            .referenceMonth(target)
                            .limitAmount(budget.getLimitAmount())
                            .alertPercentage(budget.getAlertPercentage())
                            .build());
                    BigDecimal effectivePercentage = budgetCalculationService.effectiveAlertPercentage(copy, userDefaultPercentage);
                    CategoryAlert alert = budgetCalculationService.recalculateAlertForBudget(copy, effectivePercentage);
                    return BudgetDetailResponseDTO.of(copy, effectivePercentage, alert);
                })
                .toList();

        log.info("{} orçamento(s) copiado(s) de {} para {} pelo usuário {}", created.size(), source, target, user.getId());
        return created;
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

    private BigDecimal normalizeAlertPercentage(BigDecimal alertPercentage) {
        return alertPercentage != null ? alertPercentage.setScale(2, RoundingMode.HALF_UP) : null;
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
