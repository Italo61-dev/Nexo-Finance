package com.nexofinance.backend.domain.transaction;

import com.nexofinance.backend.domain.account.AccountType;
import com.nexofinance.backend.domain.account.FinancialAccountService;
import com.nexofinance.backend.domain.account.PaymentMethod;
import com.nexofinance.backend.domain.account.dto.FinancialAccountRequestDTO;
import com.nexofinance.backend.domain.account.dto.FinancialAccountResponseDTO;
import com.nexofinance.backend.domain.auth.TokenService;
import com.nexofinance.backend.domain.budget.AlertStatus;
import com.nexofinance.backend.domain.budget.BudgetService;
import com.nexofinance.backend.domain.budget.dto.BudgetDetailResponseDTO;
import com.nexofinance.backend.domain.budget.dto.BudgetRequestDTO;
import com.nexofinance.backend.domain.category.Category;
import com.nexofinance.backend.domain.category.CategoryRepository;
import com.nexofinance.backend.domain.category.CategoryType;
import com.nexofinance.backend.domain.category.Subcategory;
import com.nexofinance.backend.domain.category.SubcategoryRepository;
import com.nexofinance.backend.domain.transaction.dto.TransactionRequestDTO;
import com.nexofinance.backend.domain.transaction.dto.TransactionResponseDTO;
import com.nexofinance.backend.domain.user.AuthProvider;
import com.nexofinance.backend.domain.user.Role;
import com.nexofinance.backend.domain.user.User;
import com.nexofinance.backend.domain.user.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class TransactionIntegrationTest {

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
    private SubcategoryRepository subcategoryRepository;

    @Autowired
    private FinancialAccountService financialAccountService;

    @Autowired
    private BudgetService budgetService;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private EntityManager entityManager;

    private User user1;
    private User user2;
    private String tokenUser1;
    private String tokenUser2;
    private Category globalFoodCategory;
    private Category globalTransportCategory;
    private Category user1IncomeCategory;
    private Category user1PrivateExpenseCategory;
    private Subcategory user1Subcategory;
    private Category user2PrivateCategory;
    private FinancialAccountResponseDTO user1Account;
    private FinancialAccountResponseDTO user2Account;

    @BeforeEach
    void setUp() {
        user1 = createUser("tx1");
        user2 = createUser("tx2");
        tokenUser1 = tokenService.generateToken(user1);
        tokenUser2 = tokenService.generateToken(user2);

        List<Category> globalExpense = categoryRepository.findAll().stream()
                .filter(c -> c.isGlobal() && c.getType() == CategoryType.EXPENSE)
                .toList();
        globalFoodCategory = globalExpense.get(0);
        globalTransportCategory = globalExpense.get(1);

        user1IncomeCategory = categoryRepository.save(Category.builder()
                .user(user1).name("Salário").type(CategoryType.INCOME).active(true).build());
        user1PrivateExpenseCategory = categoryRepository.save(Category.builder()
                .user(user1).name("Assinaturas").type(CategoryType.EXPENSE).active(true).build());
        user1Subcategory = subcategoryRepository.save(Subcategory.builder()
                .category(user1PrivateExpenseCategory).name("Streaming").active(true).build());
        user2PrivateCategory = categoryRepository.save(Category.builder()
                .user(user2).name("Privada U2").type(CategoryType.EXPENSE).active(true).build());

        user1Account = financialAccountService.createAccount(
                new FinancialAccountRequestDTO("Nubank U1", "Nu Pagamentos", AccountType.CHECKING), user1);
        user2Account = financialAccountService.createAccount(
                new FinancialAccountRequestDTO("Itaú U2", "Itaú", AccountType.CHECKING), user2);

        entityManager.flush();
    }

    @Test
    @DisplayName("Real HTTP Security: Unauthenticated requests to transaction endpoints return 401")
    void shouldEnforceHttpAuthenticationOnTransactionEndpoints() throws Exception {
        String payload = objectMapper.writeValueAsString(new TransactionRequestDTO(
                TransactionType.EXPENSE, "Teste", new BigDecimal("50.00"),
                LocalDate.of(2026, 12, 10), null, globalFoodCategory.getId(), null, null, null, null
        ));

        mockMvc.perform(get("/api/v1/transactions").contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/transactions/1").contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/transactions").contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/v1/transactions/1").contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/v1/transactions/1").contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("End-to-end HTTP + Budget sync: create, move category/month, cancel logically, and filter")
    void shouldManageTransactionsAndSynchronizeBudgetsAtomicallyViaHttp() throws Exception {
        BudgetDetailResponseDTO decFoodBudget = budgetService.createBudget(
                new BudgetRequestDTO(globalFoodCategory.getId(), "2026-12", new BigDecimal("1000.00"), new BigDecimal("80.00")),
                user1
        );
        BudgetDetailResponseDTO janTransportBudget = budgetService.createBudget(
                new BudgetRequestDTO(globalTransportCategory.getId(), "2027-01", new BigDecimal("500.00"), new BigDecimal("80.00")),
                user1
        );
        entityManager.flush();

        // 1. Create EXPENSE of 850.00 in globalFoodCategory (2026-12) -> budget immediately transitions to WARNING
        String createBody = mockMvc.perform(post("/api/v1/transactions")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TransactionRequestDTO(
                                TransactionType.EXPENSE,
                                "Compra supermercado",
                                new BigDecimal("850.00"),
                                LocalDate.of(2026, 12, 12),
                                LocalDate.of(2026, 12, 12),
                                globalFoodCategory.getId(),
                                null,
                                user1Account.id(),
                                PaymentMethod.PIX,
                                TransactionStatus.PAID
                        ))))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/v1/transactions/")))
                .andExpect(jsonPath("$.amount").value(850.00))
                .andExpect(jsonPath("$.financialAccountName").value("Nubank U1"))
                .andReturn().getResponse().getContentAsString();

        TransactionResponseDTO created = objectMapper.readValue(createBody, TransactionResponseDTO.class);

        BudgetDetailResponseDTO foodAfterCreate = budgetService.findById(decFoodBudget.budget().id(), user1.getId());
        assertThat(foodAfterCreate.spentAmount()).isEqualByComparingTo("850.00");
        assertThat(foodAfterCreate.alertStatus()).isEqualTo(AlertStatus.WARNING);

        // 2. Create EXPENSE in category WITHOUT budget -> succeeds cleanly (201)
        mockMvc.perform(post("/api/v1/transactions")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TransactionRequestDTO(
                                TransactionType.EXPENSE,
                                "Netflix",
                                new BigDecimal("55.90"),
                                LocalDate.of(2026, 12, 15),
                                null,
                                user1PrivateExpenseCategory.getId(),
                                user1Subcategory.getId(),
                                null,
                                PaymentMethod.CREDIT_CARD,
                                TransactionStatus.PENDING
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.subcategoryName").value("Streaming"));

        // 3. Follow Location GET /api/v1/transactions/{id}
        mockMvc.perform(get("/api/v1/transactions/" + created.id())
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Compra supermercado"));

        // 4. Edit transaction moving from (Food, 2026-12) -> (Transport, 2027-01) -> BOTH budgets recalculated!
        mockMvc.perform(put("/api/v1/transactions/" + created.id())
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TransactionRequestDTO(
                                TransactionType.EXPENSE,
                                "Passagem aérea",
                                new BigDecimal("850.00"),
                                LocalDate.of(2027, 1, 8),
                                LocalDate.of(2027, 1, 8),
                                globalTransportCategory.getId(),
                                null,
                                user1Account.id(),
                                PaymentMethod.PIX,
                                TransactionStatus.PAID
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categoryId").value(globalTransportCategory.getId()));

        BudgetDetailResponseDTO foodAfterMove = budgetService.findById(decFoodBudget.budget().id(), user1.getId());
        BudgetDetailResponseDTO transportAfterMove = budgetService.findById(janTransportBudget.budget().id(), user1.getId());
        assertThat(foodAfterMove.spentAmount()).isEqualByComparingTo("0.00");
        assertThat(foodAfterMove.alertStatus()).isEqualTo(AlertStatus.NORMAL);
        assertThat(transportAfterMove.spentAmount()).isEqualByComparingTo("850.00");
        assertThat(transportAfterMove.remainingAmount()).isEqualByComparingTo("-350.00");
        assertThat(transportAfterMove.alertStatus()).isEqualTo(AlertStatus.EXCEEDED);

        // 5. DELETE (logical cancel) removes impact from Transport 2027-01 budget while keeping record CANCELED
        mockMvc.perform(delete("/api/v1/transactions/" + created.id())
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isNoContent());

        Transaction persisted = transactionRepository.findById(created.id()).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(TransactionStatus.CANCELED);

        BudgetDetailResponseDTO transportAfterCancel = budgetService.findById(janTransportBudget.budget().id(), user1.getId());
        assertThat(transportAfterCancel.spentAmount()).isEqualByComparingTo("0.00");
        assertThat(transportAfterCancel.alertStatus()).isEqualTo(AlertStatus.NORMAL);

        // 6. Paginated & filtered GET /api/v1/transactions
        mockMvc.perform(get("/api/v1/transactions")
                        .contextPath("/api/v1")
                        .param("month", "2027-01")
                        .param("status", "CANCELED")
                        .param("type", "EXPENSE")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(created.id()));
    }

    @Test
    @DisplayName("Validates type coherence, subcategory parent, and multi-tenant isolation via HTTP")
    void shouldEnforceCoherenceAndMultiTenancyViaHttp() throws Exception {
        // 1. EXPENSE with INCOME category -> 400 Bad Request
        mockMvc.perform(post("/api/v1/transactions")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TransactionRequestDTO(
                                TransactionType.EXPENSE, "Incompatível", new BigDecimal("100.00"),
                                LocalDate.of(2026, 12, 1), null, user1IncomeCategory.getId(), null, null, null, null
                        ))))
                .andExpect(status().isBadRequest());

        // 2. Subcategory belonging to another category -> 400 Bad Request
        mockMvc.perform(post("/api/v1/transactions")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TransactionRequestDTO(
                                TransactionType.EXPENSE, "Sub errada", new BigDecimal("100.00"),
                                LocalDate.of(2026, 12, 1), null, globalFoodCategory.getId(), user1Subcategory.getId(), null, null, null
                        ))))
                .andExpect(status().isBadRequest());

        // 3. Linking User2's private category or financial account -> 404 Not Found
        mockMvc.perform(post("/api/v1/transactions")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TransactionRequestDTO(
                                TransactionType.EXPENSE, "Cat U2", new BigDecimal("100.00"),
                                LocalDate.of(2026, 12, 1), null, user2PrivateCategory.getId(), null, null, null, null
                        ))))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/transactions")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TransactionRequestDTO(
                                TransactionType.EXPENSE, "Conta U2", new BigDecimal("100.00"),
                                LocalDate.of(2026, 12, 1), null, globalFoodCategory.getId(), null, user2Account.id(), null, null
                        ))))
                .andExpect(status().isNotFound());

        // 4. User2 creates transaction; User1 tries GET/PUT/DELETE on it -> all 404 Not Found
        String u2Body = mockMvc.perform(post("/api/v1/transactions")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser2)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TransactionRequestDTO(
                                TransactionType.EXPENSE, "Privado U2", new BigDecimal("75.00"),
                                LocalDate.of(2026, 12, 1), null, user2PrivateCategory.getId(), null, user2Account.id(), null, TransactionStatus.PAID
                        ))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        TransactionResponseDTO u2Tx = objectMapper.readValue(u2Body, TransactionResponseDTO.class);

        mockMvc.perform(get("/api/v1/transactions/" + u2Tx.id())
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/api/v1/transactions/" + u2Tx.id())
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TransactionRequestDTO(
                                TransactionType.EXPENSE, "Intrusão", new BigDecimal("1.00"),
                                LocalDate.of(2026, 12, 1), null, globalFoodCategory.getId(), null, null, null, null
                        ))))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/transactions/" + u2Tx.id())
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Reordena os lançamentos de um dia; não aceita outro dia nem lançamento de outra pessoa (#160)")
    void shouldReorderTransactionsWithinTheSameDay() throws Exception {
        LocalDate day = LocalDate.of(2026, 12, 14);
        TransactionResponseDTO first = createFor(tokenUser1, "Padaria", day, globalFoodCategory.getId(), user1Account.id());
        TransactionResponseDTO second = createFor(tokenUser1, "Mercado", day, globalFoodCategory.getId(), user1Account.id());
        TransactionResponseDTO third = createFor(tokenUser1, "Farmácia", day, globalFoodCategory.getId(), user1Account.id());
        TransactionResponseDTO otherDay = createFor(tokenUser1, "Cinema", day.plusDays(1), globalFoodCategory.getId(), user1Account.id());
        TransactionResponseDTO otherUser = createFor(tokenUser2, "Privado", day, user2PrivateCategory.getId(), user2Account.id());

        mockMvc.perform(reorder(tokenUser1, day, List.of(second.id(), third.id(), first.id())))
                .andExpect(status().isNoContent());
        entityManager.flush();
        entityManager.clear();

        assertThat(transactionRepository.findById(second.id()).orElseThrow().getDayPosition()).isZero();
        assertThat(transactionRepository.findById(third.id()).orElseThrow().getDayPosition()).isEqualTo(1);
        assertThat(transactionRepository.findById(first.id()).orElseThrow().getDayPosition()).isEqualTo(2);
        mockMvc.perform(get("/api/v1/transactions/" + first.id()).contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(jsonPath("$.dayPosition").value(2));

        // Outro dia na lista: recusa e não muda nada
        mockMvc.perform(reorder(tokenUser1, day, List.of(first.id(), otherDay.id())))
                .andExpect(status().isBadRequest());
        // Lançamento de outra pessoa: como se não existisse
        mockMvc.perform(reorder(tokenUser1, day, List.of(otherUser.id(), first.id())))
                .andExpect(status().isNotFound());
        // Ids repetidos
        mockMvc.perform(reorder(tokenUser1, day, List.of(first.id(), first.id())))
                .andExpect(status().isBadRequest());
        entityManager.clear();
        assertThat(transactionRepository.findById(first.id()).orElseThrow().getDayPosition()).isEqualTo(2);

        // Mudou de dia na edição: perde a posição escolhida
        mockMvc.perform(put("/api/v1/transactions/" + first.id()).contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TransactionRequestDTO(
                                TransactionType.EXPENSE, "Padaria", new BigDecimal("10.00"),
                                day.plusDays(2), null, globalFoodCategory.getId(), null, user1Account.id(), null, null
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dayPosition").doesNotExist());
    }

    private TransactionResponseDTO createFor(String token, String description, LocalDate day, Long categoryId, Long accountId) throws Exception {
        String body = mockMvc.perform(post("/api/v1/transactions").contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TransactionRequestDTO(
                                TransactionType.EXPENSE, description, new BigDecimal("10.00"),
                                day, null, categoryId, null, accountId, null, null
                        ))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readValue(body, TransactionResponseDTO.class);
    }

    private org.springframework.test.web.servlet.RequestBuilder reorder(String token, LocalDate day, List<Long> ids) throws Exception {
        return put("/api/v1/transactions/day-order").contextPath("/api/v1")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        new com.nexofinance.backend.domain.transaction.dto.DayOrderRequestDTO(day, ids)));
    }

    private User createUser(String prefix) {
        return userRepository.save(User.builder()
                .name("Usuário " + prefix)
                .email(prefix + "." + System.nanoTime() + "@transaction-test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());
    }
}
