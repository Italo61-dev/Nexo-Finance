package com.nexofinance.backend.domain.account;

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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Permanent deletion of financial accounts: only allowed when the account was never used.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class FinancialAccountDeleteIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TokenService tokenService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private FinancialAccountRepository accountRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private EntityManager entityManager;

    private User user1;
    private String token1;
    private String token2;
    private FinancialAccount nubank;

    @BeforeEach
    void setUp() {
        user1 = createUser("acc1");
        User user2 = createUser("acc2");
        token1 = "Bearer " + tokenService.generateToken(user1);
        token2 = "Bearer " + tokenService.generateToken(user2);
        nubank = accountRepository.save(FinancialAccount.builder()
                .user(user1).name("Nubank").institution("Nu").type(AccountType.CHECKING).active(true).build());
        entityManager.flush();
    }

    @Test
    @DisplayName("Permanently deletes a never-used account, only for its owner")
    void shouldDeleteUnusedAccount() throws Exception {
        mockMvc.perform(delete("/api/v1/accounts/" + nubank.getId() + "/permanent").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token2))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/accounts/" + nubank.getId() + "/permanent").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isNoContent());

        entityManager.clear();
        assertThat(accountRepository.findById(nubank.getId())).isEmpty();
    }

    @Test
    @DisplayName("Refuses to delete an account used by transactions and keeps it")
    void shouldRefuseDeletingUsedAccount() throws Exception {
        insertTransaction(nubank.getId());

        mockMvc.perform(delete("/api/v1/accounts/" + nubank.getId() + "/permanent").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("Arquive-a")));

        entityManager.clear();
        assertThat(accountRepository.findById(nubank.getId())).isPresent();
    }

    @Test
    @DisplayName("Duplicate name message is in Portuguese and mentions archived accounts")
    void shouldExplainDuplicateName() throws Exception {
        nubank.setActive(false);
        accountRepository.saveAndFlush(nubank);

        mockMvc.perform(post("/api/v1/accounts").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"nubank\",\"type\":\"CHECKING\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("arquivadas")));
    }

    private void insertTransaction(Long accountId) {
        LocalDate today = LocalDate.now();
        Category category = categoryRepository.findAll().stream().filter(Category::isGlobal).findFirst().orElseThrow();
        entityManager.createNativeQuery("""
                INSERT INTO transactions (
                    user_id, type, description, amount, reference_date, planning_month, category_id, financial_account_id, transaction_status
                ) VALUES (
                    :userId, 'EXPENSE', 'Lançamento de teste', :amount, :referenceDate, :planningMonth, :categoryId, :accountId, 'PAID'
                )
                """)
                .setParameter("userId", user1.getId())
                .setParameter("amount", new BigDecimal("10.00"))
                .setParameter("referenceDate", today)
                .setParameter("planningMonth", YearMonth.from(today).toString())
                .setParameter("categoryId", category.getId())
                .setParameter("accountId", accountId)
                .executeUpdate();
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
