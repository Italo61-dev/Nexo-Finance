package com.nexofinance.backend.domain.card;

import com.nexofinance.backend.domain.auth.TokenService;
import com.nexofinance.backend.domain.category.Category;
import com.nexofinance.backend.domain.category.CategoryRepository;
import com.nexofinance.backend.domain.category.CategoryType;
import com.nexofinance.backend.domain.user.AuthProvider;
import com.nexofinance.backend.domain.user.Role;
import com.nexofinance.backend.domain.user.User;
import com.nexofinance.backend.domain.user.UserRepository;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Compra parcelada no cartão (Issue #112). Cartão com vencimento dia 1 e fechamento 11 dias antes:
 * a fatura de julho vai de 20/05 a 19/06 e é planejada em junho; a de agosto, em julho; a de setembro, em agosto.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class InstallmentIntegrationTest {

    private static final String CARD = """
            {"name":"Cartão fatura","bank":"NUBANK","lastFourDigits":"1234","creditLimit":5000.00,"dueDay":1,"closingDaysBeforeDue":%d}
            """;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TokenService tokenService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CategoryRepository categoryRepository;

    private String token1;
    private String token2;
    private Category food;
    private long accountId;

    @BeforeEach
    void setUp() throws Exception {
        User user1 = createUser("inst1");
        token1 = "Bearer " + tokenService.generateToken(user1);
        token2 = "Bearer " + tokenService.generateToken(createUser("inst2"));
        food = categoryRepository.save(Category.builder().user(user1).name("Alimentação parcelas").type(CategoryType.EXPENSE).active(true).build());
        String body = mockMvc.perform(json(post("/api/v1/credit-cards"), token1, CARD.formatted(11)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        accountId = Long.parseLong(body.replaceAll("(?s).*\"accountId\":(\\d+).*", "$1"));
    }

    @Test
    @DisplayName("R$ 1.200 em 3x gera três parcelas de R$ 400 em três faturas seguidas, cada uma no teto do mês da fatura")
    void threeInstallments() throws Exception {
        budget("2026-06", "1000.00");
        installments("2026-06-10", "1200.00", 3)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount").value(400.00))
                .andExpect(jsonPath("$.installmentNumber").value(1))
                .andExpect(jsonPath("$.installmentCount").value(3))
                .andExpect(jsonPath("$.installmentTotalAmount").value(1200.00))
                .andExpect(jsonPath("$.installmentPurchaseDate").value("2026-06-10"))
                .andExpect(jsonPath("$.planningMonth").value("2026-06"));

        invoices()
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-07')].totalAmount").value(400.00))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-08')].totalAmount").value(400.00))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-09')].totalAmount").value(400.00));
        month("2026-07")
                .andExpect(jsonPath("$.content[0].installmentNumber").value(2))
                .andExpect(jsonPath("$.content[0].referenceDate").value("2026-07-10"));
        budgets("2026-06").andExpect(jsonPath("$[0].spentAmount").value(400.00));
        budgets("2026-07").andExpect(jsonPath("$[0].spentAmount").value(400.00));
        budgets("2026-08").andExpect(jsonPath("$[0].spentAmount").value(400.00));
    }

    @Test
    @DisplayName("Compra de hoje em 10x: a lista mostra as 10 faturas e termina na da última parcela (#157)")
    void listShowsEveryInstallmentInvoice() throws Exception {
        invoices().andExpect(jsonPath("$[?(@.upcoming == true)]", org.hamcrest.Matchers.hasSize(0)));

        String today = LocalDate.now(ZoneId.of("America/Sao_Paulo")).toString();
        installments(today, "1000.00", 10).andExpect(status().isCreated());

        invoices()
                .andExpect(jsonPath("$[?(@.totalAmount == 100.0)]", org.hamcrest.Matchers.hasSize(10)))
                .andExpect(jsonPath("$[?(@.upcoming == true && @.totalAmount == 0.0)]", org.hamcrest.Matchers.hasSize(0)))
                .andExpect(jsonPath("$[-1].totalAmount").value(100.00));
    }

    @Test
    @DisplayName("Os centavos que sobram ficam na 1ª parcela e somam exatamente o total")
    void centsGoToFirstInstallment() throws Exception {
        installments("2026-06-10", "100.00", 3).andExpect(jsonPath("$.amount").value(33.34));
        invoices()
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-07')].totalAmount").value(33.34))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-08')].totalAmount").value(33.33))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-09')].totalAmount").value(33.33));
    }

    @Test
    @DisplayName("Editar uma parcela atualiza a compra inteira; excluir uma parcela exclui todas")
    void editAndDeleteWholePurchase() throws Exception {
        long first = idOf(installments("2026-06-10", "1200.00", 3));
        long second = idOf(month("2026-07").andExpect(jsonPath("$.content[0].installmentNumber").value(2)));

        mockMvc.perform(json(put("/api/v1/transactions/" + second), token1, body("2026-06-10", "900.00", 2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(second))
                .andExpect(jsonPath("$.amount").value(450.00))
                .andExpect(jsonPath("$.installmentCount").value(2));
        invoices()
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-07')].totalAmount").value(450.00))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-08')].totalAmount").value(450.00))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-09')].totalAmount").value(0.0));

        mockMvc.perform(delete("/api/v1/transactions/" + first).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isNoContent());
        invoices()
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-07')].totalAmount").value(0.0))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-08')].totalAmount").value(0.0));
    }

    @Test
    @DisplayName("Parcelar só no cartão, só despesa e de 1 a 24 vezes; com estorno, não edita")
    void validation() throws Exception {
        mockMvc.perform(json(post("/api/v1/transactions"), token1,
                        "{\"type\":\"EXPENSE\",\"description\":\"Dinheiro\",\"amount\":100.00,\"referenceDate\":\"2026-06-10\",\"categoryId\":"
                                + food.getId() + ",\"status\":\"PAID\",\"installments\":3}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Parcelamento só vale para compras no cartão de crédito."));
        mockMvc.perform(json(post("/api/v1/transactions"), token1, body("2026-06-10", "100.00", 25)))
                .andExpect(status().isBadRequest());

        long first = idOf(installments("2026-06-10", "300.00", 3));
        mockMvc.perform(json(post("/api/v1/transactions/" + first + "/refunds"), token1, "{\"amount\":50.00,\"refundDate\":\"2026-06-11\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(json(put("/api/v1/transactions/" + first), token1, body("2026-06-10", "300.00", 2)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Esta compra tem estorno: exclua o estorno antes de editar a compra."));
    }

    @Test
    @DisplayName("Mudar o fechamento do cartão recoloca as parcelas futuras, uma em cada fatura")
    void settingsChangeReschedulesFutureInstallments() throws Exception {
        String today = LocalDate.now(ZoneId.of("America/Sao_Paulo")).toString();
        String open = invoiceMonthOpenToday();
        installments(today, "30.00", 3);
        mockMvc.perform(json(put("/api/v1/credit-cards/" + accountId), token1, CARD.formatted(5)))
                .andExpect(status().isOk());

        java.time.YearMonth openMonth = java.time.YearMonth.parse(open);
        invoices()
                .andExpect(jsonPath("$[?(@.dueMonth == '" + openMonth + "')].totalAmount").value(10.00))
                .andExpect(jsonPath("$[?(@.dueMonth == '" + openMonth.plusMonths(1) + "')].totalAmount").value(10.00))
                .andExpect(jsonPath("$[?(@.dueMonth == '" + openMonth.plusMonths(2) + "')].totalAmount").value(10.00));
    }

    @Test
    @DisplayName("Outro usuário não edita nem exclui a compra parcelada")
    void isolation() throws Exception {
        long first = idOf(installments("2026-06-10", "300.00", 3));
        mockMvc.perform(delete("/api/v1/transactions/" + first).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token2))
                .andExpect(status().isNotFound());
        mockMvc.perform(json(put("/api/v1/transactions/" + first), token2, body("2026-06-10", "300.00", 2)))
                .andExpect(status().isNotFound());
        invoices().andExpect(jsonPath("$[?(@.dueMonth == '2026-08')].totalAmount").value(100.00));
    }

    private ResultActions installments(String date, String amount, int count) throws Exception {
        return mockMvc.perform(json(post("/api/v1/transactions"), token1, body(date, amount, count)))
                .andExpect(status().isCreated());
    }

    private String body(String date, String amount, int count) {
        return "{\"type\":\"EXPENSE\",\"description\":\"TV\",\"amount\":" + amount + ",\"referenceDate\":\"" + date
                + "\",\"categoryId\":" + food.getId() + ",\"financialAccountId\":" + accountId + ",\"status\":\"PAID\",\"installments\":" + count + "}";
    }

    private ResultActions month(String month) throws Exception {
        return mockMvc.perform(get("/api/v1/transactions").param("month", month).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk());
    }

    private long idOf(ResultActions result) throws Exception {
        String json = result.andReturn().getResponse().getContentAsString();
        return Long.parseLong(json.replaceAll("(?s)^\\{(?:\"content\":\\[\\{)?\"id\":(\\d+).*", "$1"));
    }

    private void budget(String month, String limit) throws Exception {
        mockMvc.perform(json(post("/api/v1/budgets"), token1,
                        "{\"categoryId\":" + food.getId() + ",\"referenceMonth\":\"" + month + "\",\"limitAmount\":" + limit + "}"))
                .andExpect(status().isCreated());
    }

    private ResultActions budgets(String month) throws Exception {
        return mockMvc.perform(get("/api/v1/budgets").param("month", month).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk());
    }

    private String invoiceMonthOpenToday() throws Exception {
        return invoices().andReturn().getResponse().getContentAsString()
                .replaceAll("(?s).*\"dueMonth\":\"([0-9-]+)\"[^}]*\"current\":true.*", "$1");
    }


    private ResultActions invoices() throws Exception {
        return mockMvc.perform(get("/api/v1/credit-cards/" + accountId + "/invoices").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk());
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder json(
            org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder builder, String token, String body) {
        return builder.contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private User createUser(String prefix) {
        return userRepository.save(User.builder()
                .name("Usuário " + prefix)
                .email(prefix + "." + System.nanoTime() + "@refund-test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());
    }

}
