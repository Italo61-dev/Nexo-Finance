package com.nexofinance.backend.domain.transaction;

import com.nexofinance.backend.domain.account.FinancialAccount;
import com.nexofinance.backend.domain.account.FinancialAccountRepository;
import com.nexofinance.backend.domain.account.exception.FinancialAccountNotFoundException;
import com.nexofinance.backend.domain.budget.BudgetService;
import com.nexofinance.backend.domain.category.Category;
import com.nexofinance.backend.domain.category.CategoryRepository;
import com.nexofinance.backend.domain.category.CategoryType;
import com.nexofinance.backend.domain.category.Subcategory;
import com.nexofinance.backend.domain.category.SubcategoryRepository;
import com.nexofinance.backend.domain.category.exception.CategoryNotFoundException;
import com.nexofinance.backend.domain.category.exception.SubcategoryNotFoundException;
import com.nexofinance.backend.domain.transaction.dto.TransactionFilterRequestDTO;
import com.nexofinance.backend.domain.transaction.dto.TransactionRequestDTO;
import com.nexofinance.backend.domain.transaction.dto.TransactionResponseDTO;
import com.nexofinance.backend.domain.transaction.exception.TransactionNotFoundException;
import com.nexofinance.backend.domain.user.User;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class TransactionService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Pattern REFERENCE_MONTH_PATTERN = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])$");
    private static final Set<String> ALLOWED_SORT_PROPERTIES = Set.of(
            "id", "type", "description", "amount", "referenceDate", "paymentDate", "status", "createdAt", "updatedAt"
    );

    private final TransactionRepository transactionRepository;
    private final CategoryRepository categoryRepository;
    private final SubcategoryRepository subcategoryRepository;
    private final FinancialAccountRepository financialAccountRepository;
    private final BudgetService budgetService;

    @Transactional(readOnly = true)
    public Page<TransactionResponseDTO> listTransactions(
            Long userId,
            TransactionFilterRequestDTO filter,
            Pageable pageable
    ) {
        Pageable safePageable = sanitizePageable(pageable);
        LocalDate startDate = null;
        LocalDate endDate = null;

        if (filter != null && filter.month() != null && !filter.month().isBlank()) {
            String normalizedMonth = validateReferenceMonth(filter.month());
            YearMonth yearMonth = YearMonth.parse(normalizedMonth);
            startDate = yearMonth.atDay(1);
            endDate = yearMonth.atEndOfMonth();
        }

        final LocalDate finalStartDate = startDate;
        final LocalDate finalEndDate = endDate;

        Specification<Transaction> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("user").get("id"), userId));

            if (finalStartDate != null && finalEndDate != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("referenceDate"), finalStartDate));
                predicates.add(cb.lessThanOrEqualTo(root.get("referenceDate"), finalEndDate));
            }
            if (filter != null && filter.type() != null) {
                predicates.add(cb.equal(root.get("type"), filter.type()));
            }
            if (filter != null && filter.categoryId() != null) {
                predicates.add(cb.equal(root.get("category").get("id"), filter.categoryId()));
            }
            if (filter != null && filter.financialAccountId() != null) {
                predicates.add(cb.equal(root.get("financialAccount").get("id"), filter.financialAccountId()));
            }
            if (filter != null && filter.status() != null) {
                predicates.add(cb.equal(root.get("status"), filter.status()));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        return transactionRepository.findAll(spec, safePageable).map(TransactionResponseDTO::fromEntity);
    }

    @Transactional(readOnly = true)
    public TransactionResponseDTO findById(Long id, Long userId) {
        Transaction transaction = transactionRepository.findByIdAndUserIdWithDetails(id, userId)
                .orElseThrow(() -> new TransactionNotFoundException(id));
        return TransactionResponseDTO.fromEntity(transaction);
    }

    @Transactional
    public TransactionResponseDTO createTransaction(TransactionRequestDTO request, User user) {
        String description = normalizeDescription(request.description());
        BigDecimal amount = validateAndNormalizeAmount(request.amount());
        validateRequiredFields(request.type(), request.referenceDate());

        Category category = resolveAllowedCategory(request.categoryId(), user.getId(), request.type(), null);
        Subcategory subcategory = resolveAllowedSubcategory(request.subcategoryId(), category, user.getId(), null);
        FinancialAccount account = resolveAllowedAccount(request.financialAccountId(), user.getId(), null);
        TransactionStatus status = request.status() != null ? request.status() : TransactionStatus.PENDING;

        Transaction transaction = Transaction.builder()
                .user(user)
                .type(request.type())
                .description(description)
                .amount(amount)
                .referenceDate(request.referenceDate())
                .paymentDate(request.paymentDate())
                .category(category)
                .subcategory(subcategory)
                .financialAccount(account)
                .paymentMethod(request.paymentMethod())
                .status(status)
                .build();

        Transaction saved = transactionRepository.saveAndFlush(transaction);

        if (saved.getType() == TransactionType.EXPENSE && saved.getStatus() != TransactionStatus.CANCELED) {
            recalculateBudgetContexts(user.getId(), List.of(
                    new BudgetContext(saved.getCategory().getId(), formatReferenceMonth(saved.getReferenceDate()))
            ));
        }

        log.info("Lançamento financeiro ID {} ({}) criado para usuário {}", saved.getId(), saved.getType(), user.getId());
        return TransactionResponseDTO.fromEntity(saved);
    }

    @Transactional
    public TransactionResponseDTO updateTransaction(Long id, TransactionRequestDTO request, Long userId) {
        String description = normalizeDescription(request.description());
        BigDecimal amount = validateAndNormalizeAmount(request.amount());
        validateRequiredFields(request.type(), request.referenceDate());

        Transaction existing = transactionRepository.findByIdAndUserIdWithDetails(id, userId)
                .orElseThrow(() -> new TransactionNotFoundException(id));

        TransactionType oldType = existing.getType();
        Long oldCategoryId = existing.getCategory().getId();
        Long oldSubcategoryId = existing.getSubcategory() != null ? existing.getSubcategory().getId() : null;
        Long oldAccountId = existing.getFinancialAccount() != null ? existing.getFinancialAccount().getId() : null;
        String oldMonth = formatReferenceMonth(existing.getReferenceDate());

        Category category = resolveAllowedCategory(request.categoryId(), userId, request.type(), oldCategoryId);
        Subcategory subcategory = resolveAllowedSubcategory(request.subcategoryId(), category, userId, oldSubcategoryId);
        FinancialAccount account = resolveAllowedAccount(request.financialAccountId(), userId, oldAccountId);
        TransactionStatus newStatus = request.status() != null ? request.status() : existing.getStatus();

        existing.setType(request.type());
        existing.setDescription(description);
        existing.setAmount(amount);
        existing.setReferenceDate(request.referenceDate());
        existing.setPaymentDate(request.paymentDate());
        existing.setCategory(category);
        existing.setSubcategory(subcategory);
        existing.setFinancialAccount(account);
        existing.setPaymentMethod(request.paymentMethod());
        existing.setStatus(newStatus);

        Transaction updated = transactionRepository.saveAndFlush(existing);

        List<BudgetContext> contextsToRecalculate = new ArrayList<>();
        if (oldType == TransactionType.EXPENSE) {
            contextsToRecalculate.add(new BudgetContext(oldCategoryId, oldMonth));
        }
        if (updated.getType() == TransactionType.EXPENSE) {
            contextsToRecalculate.add(new BudgetContext(
                    updated.getCategory().getId(),
                    formatReferenceMonth(updated.getReferenceDate())
            ));
        }
        recalculateBudgetContexts(userId, contextsToRecalculate);

        log.info("Lançamento financeiro ID {} atualizado pelo usuário {}", id, userId);
        return TransactionResponseDTO.fromEntity(updated);
    }

    @Transactional
    public void cancelTransaction(Long id, Long userId) {
        Transaction existing = transactionRepository.findByIdAndUserIdWithDetails(id, userId)
                .orElseThrow(() -> new TransactionNotFoundException(id));

        if (existing.getStatus() == TransactionStatus.CANCELED) {
            return;
        }

        existing.setStatus(TransactionStatus.CANCELED);
        transactionRepository.saveAndFlush(existing);

        if (existing.getType() == TransactionType.EXPENSE) {
            recalculateBudgetContexts(userId, List.of(
                    new BudgetContext(existing.getCategory().getId(), formatReferenceMonth(existing.getReferenceDate()))
            ));
        }

        log.info("Lançamento financeiro ID {} cancelado logicamente pelo usuário {}", id, userId);
    }

    /**
     * Sorts affected (categoryId, referenceMonth) contexts deterministically before acquiring
     * PESSIMISTIC_WRITE locks in BudgetService, preventing deadlocks under concurrent edits.
     */
    private void recalculateBudgetContexts(Long userId, List<BudgetContext> contexts) {
        if (contexts.isEmpty()) {
            return;
        }
        TreeSet<BudgetContext> sortedUnique = new TreeSet<>(
                Comparator.comparing(BudgetContext::categoryId).thenComparing(BudgetContext::referenceMonth)
        );
        sortedUnique.addAll(contexts);
        for (BudgetContext context : sortedUnique) {
            budgetService.recalculateAlertForCategoryMonth(userId, context.categoryId(), context.referenceMonth());
        }
    }

    private Category resolveAllowedCategory(
            Long categoryId,
            Long userId,
            TransactionType transactionType,
            Long currentCategoryId
    ) {
        if (categoryId == null) {
            throw new IllegalArgumentException("A categoria é obrigatória");
        }
        Category category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new CategoryNotFoundException(categoryId));

        if (!category.isGlobal() && !category.getUser().getId().equals(userId)) {
            log.warn("Acesso negado: usuário {} tentou vincular lançamento à categoria privada ID {} de outro usuário",
                    userId, categoryId);
            throw new CategoryNotFoundException(categoryId);
        }

        boolean keepingSameCategory = Objects.equals(category.getId(), currentCategoryId);
        if (!keepingSameCategory && !Boolean.TRUE.equals(category.getActive())) {
            throw new IllegalArgumentException("Não é permitido vincular lançamento a uma categoria desativada.");
        }

        CategoryType expectedCategoryType = transactionType == TransactionType.INCOME
                ? CategoryType.INCOME
                : CategoryType.EXPENSE;
        if (category.getType() != expectedCategoryType) {
            throw new IllegalArgumentException(
                    "O tipo do lançamento deve coincidir com o tipo da categoria selecionada."
            );
        }

        return category;
    }

    private Subcategory resolveAllowedSubcategory(
            Long subcategoryId,
            Category category,
            Long userId,
            Long currentSubcategoryId
    ) {
        if (subcategoryId == null) {
            return null;
        }
        Subcategory subcategory = subcategoryRepository.findByIdWithCategory(subcategoryId)
                .orElseThrow(() -> new SubcategoryNotFoundException(subcategoryId));

        Category parent = subcategory.getCategory();
        if (!parent.isGlobal() && !parent.getUser().getId().equals(userId)) {
            log.warn("Acesso negado: usuário {} tentou vincular lançamento à subcategoria ID {} de outro usuário",
                    userId, subcategoryId);
            throw new SubcategoryNotFoundException(subcategoryId);
        }

        if (!parent.getId().equals(category.getId())) {
            throw new IllegalArgumentException("A subcategoria informada não pertence à categoria selecionada.");
        }

        boolean keepingSameSubcategory = Objects.equals(subcategory.getId(), currentSubcategoryId);
        if (!keepingSameSubcategory && !Boolean.TRUE.equals(subcategory.getActive())) {
            throw new IllegalArgumentException("Não é permitido vincular lançamento a uma subcategoria desativada.");
        }

        return subcategory;
    }

    private FinancialAccount resolveAllowedAccount(Long accountId, Long userId, Long currentAccountId) {
        if (accountId == null) {
            return null;
        }
        FinancialAccount account = financialAccountRepository.findByIdAndUser_Id(accountId, userId)
                .orElseThrow(() -> new FinancialAccountNotFoundException(accountId));

        boolean keepingSameAccount = Objects.equals(account.getId(), currentAccountId);
        if (!keepingSameAccount && !Boolean.TRUE.equals(account.getActive())) {
            throw new IllegalArgumentException("Não é permitido vincular lançamento a uma conta financeira desativada.");
        }

        return account;
    }

    private Pageable sanitizePageable(Pageable pageable) {
        if (pageable == null) {
            return PageRequest.of(0, 10, Sort.by(Sort.Order.desc("referenceDate"), Sort.Order.desc("id")));
        }

        Sort sort = pageable.getSort();
        if (sort.isSorted()) {
            for (Sort.Order order : sort) {
                if (!ALLOWED_SORT_PROPERTIES.contains(order.getProperty())) {
                    throw new IllegalArgumentException(String.format(
                            "Campo de ordenação não permitido: '%s'. Campos permitidos: %s",
                            order.getProperty(), ALLOWED_SORT_PROPERTIES
                    ));
                }
            }
        } else {
            sort = Sort.by(Sort.Order.desc("referenceDate"), Sort.Order.desc("id"));
        }

        int boundedSize = Math.min(pageable.getPageSize(), MAX_PAGE_SIZE);
        return PageRequest.of(pageable.getPageNumber(), boundedSize, sort);
    }

    private String normalizeDescription(String description) {
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("A descrição do lançamento é obrigatória");
        }
        String trimmed = description.trim();
        if (trimmed.length() > 255) {
            throw new IllegalArgumentException("A descrição deve ter no máximo 255 caracteres");
        }
        return trimmed;
    }

    private BigDecimal validateAndNormalizeAmount(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("O valor do lançamento deve ser maior que zero");
        }
        return amount.setScale(2, RoundingMode.HALF_UP);
    }

    private void validateRequiredFields(TransactionType type, LocalDate referenceDate) {
        if (type == null) {
            throw new IllegalArgumentException("O tipo do lançamento é obrigatório");
        }
        if (referenceDate == null) {
            throw new IllegalArgumentException("A data de referência é obrigatória");
        }
    }

    private String validateReferenceMonth(String month) {
        if (!REFERENCE_MONTH_PATTERN.matcher(month.trim()).matches()) {
            throw new IllegalArgumentException("O mês de planejamento deve estar no formato YYYY-MM");
        }
        return month.trim();
    }

    private String formatReferenceMonth(LocalDate referenceDate) {
        return YearMonth.from(referenceDate).toString();
    }

    private record BudgetContext(Long categoryId, String referenceMonth) {
    }
}
