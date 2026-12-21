package com.nexofinance.backend.domain.card;

import com.nexofinance.backend.domain.auth.TokenService;
import com.nexofinance.backend.domain.card.dto.InvoicePaymentRequestDTO;
import com.nexofinance.backend.domain.category.Category;
import com.nexofinance.backend.domain.category.CategoryRepository;
import com.nexofinance.backend.domain.category.CategoryType;
import com.nexofinance.backend.domain.transaction.TransactionService;
import com.nexofinance.backend.domain.transaction.dto.RefundRequestDTO;
import com.nexofinance.backend.domain.user.AuthProvider;
import com.nexofinance.backend.domain.user.Role;
import com.nexofinance.backend.domain.user.User;
import com.nexofinance.backend.domain.user.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Concorrência no cartão (Issue #83): pedidos simultâneos de estorno e de pagamento não passam do valor.
 * Sem @Transactional na classe: cada chamada confirma de verdade no PostgreSQL, como em produção.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CardConcurrencyIntegrationTest {

    private static final int THREADS = 4;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TokenService tokenService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private TransactionService transactionService;
    @Autowired
    private InvoiceService invoiceService;
    @Autowired
    private JdbcTemplate jdbc;

    private User user;
    private String token;
    private long cardId;
    private long purchaseId;
    private LocalDate today;

    @BeforeEach
    void setUp() throws Exception {
        user = userRepository.saveAndFlush(User.builder()
                .name("Usuário concorrência cartão")
                .email("card-conc." + System.nanoTime() + "@concurrency-test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());
        token = "Bearer " + tokenService.generateToken(user);
        Category food = categoryRepository.saveAndFlush(Category.builder()
                .user(user).name("Alimentação concorrência").type(CategoryType.EXPENSE).active(true).build());
        String card = mockMvc.perform(json(post("/api/v1/credit-cards"),
                        "{\"name\":\"Cartão concorrência\",\"bank\":\"NUBANK\",\"lastFourDigits\":\"2468\",\"creditLimit\":5000.00,\"dueDay\":10,\"closingDaysBeforeDue\":7}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        cardId = Long.parseLong(card.replaceAll("(?s).*\"accountId\":(\\d+).*", "$1"));
        today = invoiceService.billingToday();
        String purchase = mockMvc.perform(json(post("/api/v1/transactions"),
                        "{\"type\":\"EXPENSE\",\"description\":\"Shopee\",\"amount\":100.00,\"referenceDate\":\"" + today
                                + "\",\"categoryId\":" + food.getId() + ",\"financialAccountId\":" + cardId + "}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        purchaseId = Long.parseLong(purchase.replaceAll("(?s)^\\{\"id\":(\\d+).*", "$1"));
    }

    @AfterEach
    void cleanUp() {
        Long id = user.getId();
        jdbc.update("DELETE FROM invoice_payments WHERE user_id = ?", id);
        jdbc.update("DELETE FROM card_invoices WHERE user_id = ?", id);
        jdbc.update("DELETE FROM category_alerts WHERE user_id = ?", id);
        jdbc.update("DELETE FROM category_budgets WHERE user_id = ?", id);
        jdbc.update("DELETE FROM budget_months WHERE user_id = ?", id);
        jdbc.update("DELETE FROM transactions WHERE refund_of_id IS NOT NULL AND user_id = ?", id);
        jdbc.update("DELETE FROM transactions WHERE user_id = ?", id);
        jdbc.update("DELETE FROM credit_cards WHERE financial_account_id IN (SELECT id FROM financial_accounts WHERE user_id = ?)", id);
        jdbc.update("DELETE FROM financial_accounts WHERE user_id = ?", id);
        jdbc.update("DELETE FROM categories WHERE user_id = ?", id);
        jdbc.update("DELETE FROM users WHERE id = ?", id);
    }

    @Test
    @DisplayName("4 estornos de R$ 60 ao mesmo tempo numa compra de R$ 100: só um passa e o estornado nunca passa da compra")
    void concurrentRefundsNeverExceedPurchase() throws Exception {
        List<Boolean> results = runConcurrently(() ->
                transactionService.refundTransaction(purchaseId, new RefundRequestDTO(new BigDecimal("60.00"), today), user));

        assertThat(results).containsOnlyOnce(true);
        BigDecimal refunded = jdbc.queryForObject(
                "SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE refund_of_id = ? AND transaction_status <> 'CANCELED'",
                BigDecimal.class, purchaseId);
        assertThat(refunded).isEqualByComparingTo("60.00");
    }

    @Test
    @DisplayName("4 pagamentos de R$ 60 ao mesmo tempo numa fatura de R$ 100: só um passa e o pago nunca passa da fatura")
    void concurrentPaymentsNeverExceedInvoice() throws Exception {
        String body = mockMvc.perform(get("/api/v1/credit-cards/" + cardId + "/invoices").contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String dueMonth = body.replaceAll("(?s).*\"dueMonth\":\"([0-9-]+)\"[^}]*\"current\":true.*", "$1");

        List<Boolean> results = runConcurrently(() ->
                invoiceService.pay(cardId, dueMonth, new InvoicePaymentRequestDTO(new BigDecimal("60.00"), today), user));

        assertThat(results).containsOnlyOnce(true);
        BigDecimal paid = jdbc.queryForObject(
                "SELECT COALESCE(SUM(amount), 0) FROM invoice_payments WHERE user_id = ?", BigDecimal.class, user.getId());
        assertThat(paid).isEqualByComparingTo("60.00");
    }

    /** Dispara a mesma ação em {@link #THREADS} threads ao mesmo tempo; true = deu certo, false = recusada pela regra. */
    private List<Boolean> runConcurrently(Callable<?> action) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(THREADS);
        try {
            CountDownLatch ready = new CountDownLatch(THREADS);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Boolean>> futures = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await(5, TimeUnit.SECONDS);
                    try {
                        action.call();
                        return true;
                    } catch (IllegalArgumentException rejected) {
                        return false;
                    }
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<Boolean> results = new ArrayList<>();
            for (Future<Boolean> future : futures) {
                try {
                    results.add(future.get(20, TimeUnit.SECONDS));
                } catch (ExecutionException unexpected) {
                    throw new AssertionError("Falha inesperada (não era recusa de regra)", unexpected.getCause());
                }
            }
            return results;
        } finally {
            executor.shutdownNow();
        }
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, String body) {
        return builder.contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token).contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
