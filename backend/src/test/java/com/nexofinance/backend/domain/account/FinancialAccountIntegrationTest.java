package com.nexofinance.backend.domain.account;

import com.nexofinance.backend.domain.account.dto.FinancialAccountRequestDTO;
import com.nexofinance.backend.domain.account.dto.FinancialAccountResponseDTO;
import com.nexofinance.backend.domain.account.exception.FinancialAccountAlreadyExistsException;
import com.nexofinance.backend.domain.account.exception.FinancialAccountNotFoundException;
import com.nexofinance.backend.domain.auth.TokenService;
import com.nexofinance.backend.domain.category.Category;
import com.nexofinance.backend.domain.category.CategoryRepository;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
class FinancialAccountIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private FinancialAccountService financialAccountService;

    @Autowired
    private FinancialAccountRepository financialAccountRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EntityManager entityManager;

    private User user1;
    private User user2;
    private String tokenUser1;
    private String tokenUser2;

    @BeforeEach
    void setUp() {
        user1 = createUser("account1");
        user2 = createUser("account2");
        tokenUser1 = tokenService.generateToken(user1);
        tokenUser2 = tokenService.generateToken(user2);
    }

    @Test
    @DisplayName("Persists accounts with user isolation and name ordering")
    void shouldPersistAccountsIsolatedAndOrderedByName() {
        financialAccountService.createAccount(new FinancialAccountRequestDTO("Zeta", "Bank Z", AccountType.OTHER), user1);
        financialAccountService.createAccount(new FinancialAccountRequestDTO("Other account", null, AccountType.WALLET), user2);
        financialAccountService.createAccount(new FinancialAccountRequestDTO("Alpha", null, AccountType.CHECKING), user1);
        entityManager.flush();
        entityManager.clear();

        List<FinancialAccountResponseDTO> user1Accounts = financialAccountService.listAccounts(user1.getId(), false);
        List<FinancialAccountResponseDTO> user2Accounts = financialAccountService.listAccounts(user2.getId(), false);

        assertThat(user1Accounts).extracting(FinancialAccountResponseDTO::name).containsExactly("Alpha", "Zeta");
        assertThat(user1Accounts.get(1).institution()).isEqualTo("Bank Z");
        assertThat(user2Accounts).extracting(FinancialAccountResponseDTO::name).containsExactly("Other account");
    }

    @Test
    @DisplayName("Deactivates and reactivates an account in PostgreSQL without removing it from history")
    void shouldSoftDeleteAndReactivateAccount() {
        FinancialAccountResponseDTO created = financialAccountService.createAccount(
                new FinancialAccountRequestDTO("Historical account", null, AccountType.SAVINGS),
                user1
        );
        entityManager.flush();

        financialAccountService.deactivateAccount(created.id(), user1.getId());
        entityManager.flush();
        entityManager.clear();

        assertThat(financialAccountService.listAccounts(user1.getId(), false)).isEmpty();
        assertThat(financialAccountService.listAccounts(user1.getId(), true))
                .singleElement()
                .extracting(FinancialAccountResponseDTO::active)
                .isEqualTo(false);

        FinancialAccountResponseDTO reactivated = financialAccountService.reactivateAccount(created.id(), user1.getId());
        entityManager.flush();
        entityManager.clear();

        assertThat(reactivated.active()).isTrue();
        assertThat(financialAccountRepository.findById(created.id()))
                .get()
                .extracting(FinancialAccount::getActive)
                .isEqualTo(true);
    }

    @Test
    @DisplayName("Rejects case-insensitive duplicate names (active and inactive) and cross-tenant operations")
    void shouldEnforceUniqueNamesAndTenantOwnership() {
        FinancialAccountResponseDTO created = financialAccountService.createAccount(
                new FinancialAccountRequestDTO("Nubank", null, AccountType.CHECKING),
                user1
        );
        FinancialAccountResponseDTO second = financialAccountService.createAccount(
                new FinancialAccountRequestDTO("Itaú", null, AccountType.SAVINGS),
                user1
        );
        entityManager.flush();

        assertThatThrownBy(() -> financialAccountService.createAccount(
                new FinancialAccountRequestDTO("NUBANK", null, AccountType.OTHER),
                user1
        )).isInstanceOf(FinancialAccountAlreadyExistsException.class);

        assertThatThrownBy(() -> financialAccountService.updateAccount(
                second.id(),
                new FinancialAccountRequestDTO("  nubank  ", null, AccountType.SAVINGS),
                user1.getId()
        )).isInstanceOf(FinancialAccountAlreadyExistsException.class);

        financialAccountService.deactivateAccount(created.id(), user1.getId());
        entityManager.flush();

        assertThatThrownBy(() -> financialAccountService.createAccount(
                new FinancialAccountRequestDTO("nubank", null, AccountType.CHECKING),
                user1
        )).isInstanceOf(FinancialAccountAlreadyExistsException.class);

        assertThatThrownBy(() -> financialAccountService.findById(created.id(), user2.getId()))
                .isInstanceOf(FinancialAccountNotFoundException.class);
        assertThatThrownBy(() -> financialAccountService.deactivateAccount(created.id(), user2.getId()))
                .isInstanceOf(FinancialAccountNotFoundException.class);
        assertThatThrownBy(() -> financialAccountService.reactivateAccount(created.id(), user2.getId()))
                .isInstanceOf(FinancialAccountNotFoundException.class);
    }

    @Test
    @DisplayName("Deactivating an account preserves linked historical transactions without foreign key violations")
    void shouldPreserveHistoricalTransactionsWhenDeactivatingAccount() {
        FinancialAccountResponseDTO account = financialAccountService.createAccount(
                new FinancialAccountRequestDTO("Conta Principal", "Banco Nexo", AccountType.CHECKING),
                user1
        );
        Category category = categoryRepository.findAll().stream()
                .filter(Category::isGlobal)
                .findFirst()
                .orElseThrow();
        entityManager.flush();

        entityManager.createNativeQuery("""
                INSERT INTO transactions (
                    user_id, type, description, amount, reference_date, planning_month,
                    category_id, financial_account_id, payment_method, transaction_status
                ) VALUES (
                    :userId, 'EXPENSE', 'Supermercado histórico', :amount, :referenceDate, '2026-12',
                    :categoryId, :accountId, :paymentMethod, 'PAID'
                )
                """)
                .setParameter("userId", user1.getId())
                .setParameter("amount", new BigDecimal("150.00"))
                .setParameter("referenceDate", LocalDate.of(2026, 12, 14))
                .setParameter("categoryId", category.getId())
                .setParameter("accountId", account.id())
                .setParameter("paymentMethod", PaymentMethod.PIX.name())
                .executeUpdate();
        entityManager.flush();

        financialAccountService.deactivateAccount(account.id(), user1.getId());
        entityManager.flush();
        entityManager.clear();

        FinancialAccount persistedAccount = financialAccountRepository.findById(account.id()).orElseThrow();
        assertThat(persistedAccount.getActive()).isFalse();

        Number linkedTransactions = (Number) entityManager.createNativeQuery(
                        "SELECT COUNT(*) FROM transactions WHERE financial_account_id = :accountId")
                .setParameter("accountId", account.id())
                .getSingleResult();
        assertThat(linkedTransactions.longValue()).isEqualTo(1L);
    }

    @Test
    @DisplayName("Real HTTP Security: Unauthenticated requests to account endpoints return 401 Unauthorized")
    void shouldEnforceHttpAuthenticationOnAccountEndpoints() throws Exception {
        String payload = objectMapper.writeValueAsString(
                new FinancialAccountRequestDTO("Anonymous", null, AccountType.WALLET)
        );

        mockMvc.perform(get("/api/v1/accounts").contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/accounts/1").contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/accounts")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(put("/api/v1/accounts/1")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(delete("/api/v1/accounts/1").contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(put("/api/v1/accounts/1/reactivate").contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Real HTTP Security: Authenticated user manages own accounts end-to-end with JWT")
    void shouldManageOwnAccountsEndToEndViaHttpWithJwt() throws Exception {
        String createPayload = objectMapper.writeValueAsString(
                new FinancialAccountRequestDTO("Nubank", "Nu Pagamentos", AccountType.CHECKING)
        );

        String createBody = mockMvc.perform(post("/api/v1/accounts")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayload))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/v1/accounts/")))
                .andExpect(jsonPath("$.name").value("Nubank"))
                .andExpect(jsonPath("$.institution").value("Nu Pagamentos"))
                .andExpect(jsonPath("$.type").value("CHECKING"))
                .andExpect(jsonPath("$.active").value(true))
                .andReturn().getResponse().getContentAsString();

        FinancialAccountResponseDTO created = objectMapper.readValue(createBody, FinancialAccountResponseDTO.class);
        Long accountId = created.id();

        mockMvc.perform(get("/api/v1/accounts/" + accountId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(accountId))
                .andExpect(jsonPath("$.name").value("Nubank"));

        mockMvc.perform(post("/api/v1/accounts")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new FinancialAccountRequestDTO("nubank", null, AccountType.WALLET))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        mockMvc.perform(put("/api/v1/accounts/" + accountId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new FinancialAccountRequestDTO("Nubank Principal", "Nubank", AccountType.SAVINGS))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Nubank Principal"))
                .andExpect(jsonPath("$.type").value("SAVINGS"));

        mockMvc.perform(delete("/api/v1/accounts/" + accountId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/accounts")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        mockMvc.perform(get("/api/v1/accounts")
                        .contextPath("/api/v1")
                        .param("includeInactive", "true")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(accountId))
                .andExpect(jsonPath("$[0].active").value(false));

        mockMvc.perform(put("/api/v1/accounts/" + accountId + "/reactivate")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    @DisplayName("Real HTTP Security: Accessing or modifying another user's account returns 404 Not Found")
    void shouldBlockCrossTenantAccessViaHttp() throws Exception {
        FinancialAccountResponseDTO user2Account = financialAccountService.createAccount(
                new FinancialAccountRequestDTO("Conta Privada User 2", "Banco Privado", AccountType.INVESTMENT),
                user2
        );
        entityManager.flush();

        Long accountId = user2Account.id();

        mockMvc.perform(get("/api/v1/accounts/" + accountId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/api/v1/accounts/" + accountId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new FinancialAccountRequestDTO("Intrusão", null, AccountType.OTHER))))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/accounts/" + accountId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/api/v1/accounts/" + accountId + "/reactivate")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/accounts/" + accountId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser2))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Conta Privada User 2"))
                .andExpect(jsonPath("$.active").value(true));
    }

    private User createUser(String prefix) {
        return userRepository.save(User.builder()
                .name("Usuário " + prefix)
                .email(prefix + "." + System.nanoTime() + "@account-test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());
    }
}
