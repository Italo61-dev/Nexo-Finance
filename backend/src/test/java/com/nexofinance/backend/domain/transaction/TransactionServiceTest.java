package com.nexofinance.backend.domain.transaction;

import com.nexofinance.backend.domain.card.BillingCycleCalculator;
import com.nexofinance.backend.domain.card.BusinessDayCalendar;
import com.nexofinance.backend.domain.card.CreditCardRepository;
import com.nexofinance.backend.common.concurrency.ConcurrencyRetryExecutor;
import com.nexofinance.backend.domain.account.AccountType;
import com.nexofinance.backend.domain.account.FinancialAccount;
import com.nexofinance.backend.domain.account.FinancialAccountRepository;
import com.nexofinance.backend.domain.account.PaymentMethod;
import com.nexofinance.backend.domain.account.exception.FinancialAccountNotFoundException;
import com.nexofinance.backend.domain.budget.BudgetCalculationService;
import com.nexofinance.backend.domain.budget.PlanningContext;
import com.nexofinance.backend.domain.category.Category;
import com.nexofinance.backend.domain.category.CategoryRepository;
import com.nexofinance.backend.domain.category.CategoryType;
import com.nexofinance.backend.domain.category.Subcategory;
import com.nexofinance.backend.domain.category.SubcategoryRepository;
import com.nexofinance.backend.domain.category.exception.CategoryNotFoundException;
import com.nexofinance.backend.domain.transaction.dto.TransactionFilterRequestDTO;
import com.nexofinance.backend.domain.transaction.dto.TransactionRequestDTO;
import com.nexofinance.backend.domain.transaction.dto.TransactionResponseDTO;
import com.nexofinance.backend.domain.transaction.exception.TransactionNotFoundException;
import com.nexofinance.backend.domain.user.Role;
import com.nexofinance.backend.domain.user.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private SubcategoryRepository subcategoryRepository;

    @Mock
    private FinancialAccountRepository financialAccountRepository;

    @Mock
    private BudgetCalculationService budgetCalculationService;

    private TransactionService transactionService;

    private User user;
    private User otherUser;
    private Category globalExpenseCategory;
    private Category secondExpenseCategory;
    private Category incomeCategory;
    private Subcategory validSubcategory;
    private Subcategory foreignSubcategory;
    private FinancialAccount activeAccount;

    @BeforeEach
    void setUp() {
        ConcurrencyRetryExecutor passThroughRetry = new ConcurrencyRetryExecutor(mock(PlatformTransactionManager.class)) {
            @Override
            public <T> T executeInTransactionWithRetry(Supplier<T> operation) {
                return operation.get();
            }

            @Override
            public void runInTransactionWithRetry(Runnable operation) {
                operation.run();
            }
        };
        transactionService = new TransactionService(
                transactionRepository,
                categoryRepository,
                subcategoryRepository,
                financialAccountRepository,
                budgetCalculationService,
                mock(CreditCardRepository.class),
                new BillingCycleCalculator(new BusinessDayCalendar()),
                passThroughRetry
        );
        user = User.builder().id(1L).name("Usuário").email("user@test.com").role(Role.ROLE_USER).active(true).build();
        otherUser = User.builder().id(2L).name("Outro").email("other@test.com").role(Role.ROLE_USER).active(true).build();

        globalExpenseCategory = Category.builder()
                .id(10L).user(null).name("Alimentação").type(CategoryType.EXPENSE).active(true).build();
        secondExpenseCategory = Category.builder()
                .id(20L).user(user).name("Transporte").type(CategoryType.EXPENSE).active(true).build();
        incomeCategory = Category.builder()
                .id(30L).user(user).name("Salário").type(CategoryType.INCOME).active(true).build();

        validSubcategory = Subcategory.builder()
                .id(100L).category(secondExpenseCategory).name("Combustível").active(true).build();
        foreignSubcategory = Subcategory.builder()
                .id(101L).category(globalExpenseCategory).name("Supermercado").active(true).build();

        activeAccount = FinancialAccount.builder()
                .id(50L).user(user).name("Nubank").type(AccountType.CHECKING).active(true).build();
    }

    @Test
    @DisplayName("Transaction enums match PostgreSQL CHECK constraints")
    void shouldMatchDatabaseConstraints() {
        assertThat(TransactionType.values()).containsExactly(TransactionType.INCOME, TransactionType.EXPENSE);
        assertThat(TransactionStatus.values()).containsExactly(
                TransactionStatus.PENDING, TransactionStatus.PAID, TransactionStatus.CANCELED
        );
    }

    @Test
    @DisplayName("Creates EXPENSE with global category, defaults status to PENDING, and recalculates budget")
    void shouldCreateExpenseAndRecalculateBudget() {
        TransactionRequestDTO request = new TransactionRequestDTO(
                TransactionType.EXPENSE,
                "  Supermercado mensal  ",
                new BigDecimal("250.5"),
                LocalDate.of(2026, 12, 14),
                null,
                10L,
                null,
                50L,
                PaymentMethod.PIX,
                null
        );

        when(categoryRepository.findById(10L)).thenReturn(Optional.of(globalExpenseCategory));
        when(financialAccountRepository.findByIdAndUser_Id(50L, 1L)).thenReturn(Optional.of(activeAccount));
        when(transactionRepository.saveAndFlush(any(Transaction.class))).thenAnswer(inv -> {
            Transaction saved = inv.getArgument(0);
            saved.setId(500L);
            return saved;
        });

        TransactionResponseDTO response = transactionService.createTransaction(request, user);

        assertThat(response.id()).isEqualTo(500L);
        assertThat(response.description()).isEqualTo("Supermercado mensal");
        assertThat(response.amount()).isEqualByComparingTo("250.50");
        assertThat(response.status()).isEqualTo(TransactionStatus.PENDING);
        assertThat(response.financialAccountId()).isEqualTo(50L);
        assertThat(response.planningMonth()).isEqualTo("2026-12");
        verify(budgetCalculationService).recalculateContexts(1L, List.of(new PlanningContext(10L, "2026-12")));
    }

    @Test
    @DisplayName("Creates INCOME without triggering budget recalculation")
    void shouldCreateIncomeWithoutRecalculatingBudgets() {
        TransactionRequestDTO request = new TransactionRequestDTO(
                TransactionType.INCOME,
                "Salário dezembro",
                new BigDecimal("5000.00"),
                LocalDate.of(2026, 12, 5),
                LocalDate.of(2026, 12, 5),
                30L,
                null,
                null,
                PaymentMethod.TRANSFER,
                TransactionStatus.PAID
        );

        when(categoryRepository.findById(30L)).thenReturn(Optional.of(incomeCategory));
        when(transactionRepository.saveAndFlush(any(Transaction.class))).thenAnswer(inv -> {
            Transaction saved = inv.getArgument(0);
            saved.setId(501L);
            return saved;
        });

        TransactionResponseDTO response = transactionService.createTransaction(request, user);

        assertThat(response.type()).isEqualTo(TransactionType.INCOME);
        verifyNoInteractions(budgetCalculationService);
    }

    @Test
    @DisplayName("Rejects type mismatch between transaction type and category type")
    void shouldRejectTypeMismatch() {
        when(categoryRepository.findById(30L)).thenReturn(Optional.of(incomeCategory));
        when(categoryRepository.findById(10L)).thenReturn(Optional.of(globalExpenseCategory));

        TransactionRequestDTO expenseWithIncomeCat = new TransactionRequestDTO(
                TransactionType.EXPENSE, "Teste", new BigDecimal("10.00"),
                LocalDate.of(2026, 12, 1), null, 30L, null, null, null, null
        );
        TransactionRequestDTO incomeWithExpenseCat = new TransactionRequestDTO(
                TransactionType.INCOME, "Teste", new BigDecimal("10.00"),
                LocalDate.of(2026, 12, 1), null, 10L, null, null, null, null
        );

        assertThatThrownBy(() -> transactionService.createTransaction(expenseWithIncomeCat, user))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("coincidir");
        assertThatThrownBy(() -> transactionService.createTransaction(incomeWithExpenseCat, user))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("coincidir");
        verify(transactionRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("Rejects subcategory that does not belong to the selected category")
    void shouldRejectSubcategoryFromDifferentCategory() {
        when(categoryRepository.findById(20L)).thenReturn(Optional.of(secondExpenseCategory));
        when(subcategoryRepository.findByIdWithCategory(101L)).thenReturn(Optional.of(foreignSubcategory));

        TransactionRequestDTO request = new TransactionRequestDTO(
                TransactionType.EXPENSE, "Uber", new BigDecimal("40.00"),
                LocalDate.of(2026, 12, 10), null, 20L, 101L, null, null, null
        );

        assertThatThrownBy(() -> transactionService.createTransaction(request, user))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("não pertence à categoria");
        verify(transactionRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("Blocks linking another user's private category or financial account, and inactive links on creation")
    void shouldRejectUnauthorizedOrInactiveLinksOnCreate() {
        Category otherCategory = Category.builder()
                .id(40L).user(otherUser).name("Alheia").type(CategoryType.EXPENSE).active(true).build();
        FinancialAccount inactiveAccount = FinancialAccount.builder()
                .id(51L).user(user).name("Antiga").type(AccountType.SAVINGS).active(false).build();

        when(categoryRepository.findById(40L)).thenReturn(Optional.of(otherCategory));
        when(categoryRepository.findById(10L)).thenReturn(Optional.of(globalExpenseCategory));
        when(financialAccountRepository.findByIdAndUser_Id(99L, 1L)).thenReturn(Optional.empty());
        when(financialAccountRepository.findByIdAndUser_Id(51L, 1L)).thenReturn(Optional.of(inactiveAccount));

        assertThatThrownBy(() -> transactionService.createTransaction(new TransactionRequestDTO(
                TransactionType.EXPENSE, "Teste", new BigDecimal("50.00"),
                LocalDate.of(2026, 12, 1), null, 40L, null, null, null, null), user))
                .isInstanceOf(CategoryNotFoundException.class);

        assertThatThrownBy(() -> transactionService.createTransaction(new TransactionRequestDTO(
                TransactionType.EXPENSE, "Teste", new BigDecimal("50.00"),
                LocalDate.of(2026, 12, 1), null, 10L, null, 99L, null, null), user))
                .isInstanceOf(FinancialAccountNotFoundException.class);

        assertThatThrownBy(() -> transactionService.createTransaction(new TransactionRequestDTO(
                TransactionType.EXPENSE, "Teste", new BigDecimal("50.00"),
                LocalDate.of(2026, 12, 1), null, 10L, null, 51L, null, null), user))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("desativada");
    }

    @Test
    @DisplayName("Recalculates both old and new budget contexts in deterministic ascending order on update")
    void shouldRecalculateOldAndNewContextsInDeterministicOrderOnUpdate() {
        Transaction existing = Transaction.builder()
                .id(600L)
                .user(user)
                .type(TransactionType.EXPENSE)
                .description("Original")
                .amount(new BigDecimal("100.00"))
                .referenceDate(LocalDate.of(2026, 12, 10))
                .planningMonth("2026-12")
                .category(secondExpenseCategory) // ID 20
                .subcategory(validSubcategory)
                .status(TransactionStatus.PAID)
                .build();

        // Moving from (cat 20, 2026-12) -> (cat 10, 2027-01)
        TransactionRequestDTO updateRequest = new TransactionRequestDTO(
                TransactionType.EXPENSE,
                "Movido para Alimentação",
                new BigDecimal("150.00"),
                LocalDate.of(2027, 1, 5),
                LocalDate.of(2027, 1, 5),
                10L,
                null,
                null,
                PaymentMethod.DEBIT_CARD,
                TransactionStatus.PAID
        );

        when(transactionRepository.findByIdAndUserIdWithDetails(600L, 1L)).thenReturn(Optional.of(existing));
        when(categoryRepository.findById(10L)).thenReturn(Optional.of(globalExpenseCategory));
        when(transactionRepository.saveAndFlush(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        TransactionResponseDTO updated = transactionService.updateTransaction(600L, updateRequest, 1L);

        assertThat(updated.categoryId()).isEqualTo(10L);
        assertThat(updated.amount()).isEqualByComparingTo("150.00");

        verify(budgetCalculationService).recalculateContexts(
                1L,
                List.of(new PlanningContext(20L, "2026-12"), new PlanningContext(10L, "2027-01"))
        );
    }

    @Test
    @DisplayName("Preserves custom credit-cycle planningMonth on update when planningMonth is omitted and referenceDate month is unchanged")
    void shouldPreserveCustomPlanningMonthWhenOmittedOnSameMonthUpdate() {
        Transaction existing = Transaction.builder()
                .id(601L)
                .user(user)
                .type(TransactionType.EXPENSE)
                .description("Compra após fechamento")
                .amount(new BigDecimal("100.00"))
                .referenceDate(LocalDate.of(2026, 6, 21))
                .planningMonth("2026-07")
                .category(globalExpenseCategory)
                .status(TransactionStatus.PENDING)
                .build();

        // Client edits description/amount without sending planningMonth, keeping June referenceDate
        TransactionRequestDTO updateRequest = new TransactionRequestDTO(
                TransactionType.EXPENSE,
                "Compra após fechamento corrigida",
                new BigDecimal("120.00"),
                LocalDate.of(2026, 6, 21),
                null,
                10L,
                null,
                null,
                PaymentMethod.CREDIT_CARD,
                TransactionStatus.PENDING
        );

        when(transactionRepository.findByIdAndUserIdWithDetails(601L, 1L)).thenReturn(Optional.of(existing));
        when(categoryRepository.findById(10L)).thenReturn(Optional.of(globalExpenseCategory));
        when(transactionRepository.saveAndFlush(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        TransactionResponseDTO updated = transactionService.updateTransaction(601L, updateRequest, 1L);

        assertThat(updated.referenceDate()).isEqualTo(LocalDate.of(2026, 6, 21));
        assertThat(updated.planningMonth()).isEqualTo("2026-07");
        verify(budgetCalculationService).recalculateContexts(
                1L,
                List.of(new PlanningContext(10L, "2026-07"), new PlanningContext(10L, "2026-07"))
        );
    }

    @Test
    @DisplayName("Cancels EXPENSE logically and recalculates budget; idempotent when already canceled")
    void shouldCancelExpenseLogicallyAndBeIdempotent() {
        Transaction existing = Transaction.builder()
                .id(700L)
                .user(user)
                .type(TransactionType.EXPENSE)
                .description("Almoço")
                .amount(new BigDecimal("45.00"))
                .referenceDate(LocalDate.of(2026, 12, 14))
                .planningMonth("2026-12")
                .category(globalExpenseCategory)
                .status(TransactionStatus.PAID)
                .build();

        when(transactionRepository.findByIdAndUserIdWithDetails(700L, 1L)).thenReturn(Optional.of(existing));
        when(transactionRepository.saveAndFlush(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        transactionService.cancelTransaction(700L, 1L);
        assertThat(existing.getStatus()).isEqualTo(TransactionStatus.CANCELED);
        verify(budgetCalculationService).recalculateContexts(1L, List.of(new PlanningContext(10L, "2026-12")));

        // Second cancel does nothing
        transactionService.cancelTransaction(700L, 1L);
        verify(transactionRepository).saveAndFlush(existing);
    }

    @Test
    @DisplayName("Rejects unauthorized sort field, invalid month filter, and missing transaction ID")
    void shouldRejectInvalidSortMonthAndUnknownId() {
        when(transactionRepository.findByIdAndUserIdWithDetails(999L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> transactionService.findById(999L, 1L))
                .isInstanceOf(TransactionNotFoundException.class);

        assertThatThrownBy(() -> transactionService.listTransactions(
                1L,
                new TransactionFilterRequestDTO("2026-13", null, null, null, null),
                PageRequest.of(0, 10)
        )).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("YYYY-MM");

        assertThatThrownBy(() -> transactionService.listTransactions(
                1L,
                new TransactionFilterRequestDTO(null, null, null, null, null),
                PageRequest.of(0, 10, Sort.by("user.passwordHash"))
        )).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("não permitido");
    }
}
