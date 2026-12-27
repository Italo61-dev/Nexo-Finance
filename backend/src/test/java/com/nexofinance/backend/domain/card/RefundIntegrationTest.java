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
 * Estorno de compras no cartão (Issue #106). Cartão com vencimento dia 1 e fechamento 11 dias antes:
 * a fatura de julho fecha em 20/06 e é planejada em junho; a de agosto é planejada em julho.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class RefundIntegrationTest {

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
        User user1 = createUser("refund1");
        token1 = "Bearer " + tokenService.generateToken(user1);
        token2 = "Bearer " + tokenService.generateToken(createUser("refund2"));
        food = categoryRepository.save(Category.builder().user(user1).name("Alimentação estorno").type(CategoryType.EXPENSE).active(true).build());
        String body = mockMvc.perform(json(post("/api/v1/credit-cards"), token1, CARD.formatted(11)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        accountId = Long.parseLong(body.replaceAll("(?s).*\"accountId\":(\\d+).*", "$1"));
    }

    @Test
    @DisplayName("Posto R$ 10 e estorno do posto R$ 10 deixam a categoria e a fatura em zero; a compra continua registrada")
    void fullRefundZeroesCategory() throws Exception {
        long id = idOf(purchase("2026-06-10", "10.00"));
        budget("2026-06", "100.00");

        refund(id, "10.00", "2026-06-12")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.refundOfId").value(id))
                .andExpect(jsonPath("$.planningMonth").value("2026-06"))
                .andExpect(jsonPath("$.description").value("Estorno: Compra"));

        budgets("2026-06").andExpect(jsonPath("$[0].spentAmount").value(0.0));
        invoices()
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-07')].totalAmount").value(0.0))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-07')].purchaseCount").value(1));
        transaction(id)
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.amount").value(10.00))
                .andExpect(jsonPath("$.refundedAmount").value(10.00));
    }

    @Test
    @DisplayName("Estorno antes do fechamento entra na fatura atual; depois, na seguinte, e libera o teto daquele mês")
    void refundFollowsInvoiceClosing() throws Exception {
        long early = idOf(purchase("2026-06-05", "50.00"));
        long late = idOf(purchase("2026-06-10", "40.00"));
        purchase("2026-06-25", "100.00");
        budget("2026-06", "500.00");

        refund(early, "50.00", "2026-06-19").andExpect(jsonPath("$.planningMonth").value("2026-06"));
        refund(late, "40.00", "2026-06-21").andExpect(jsonPath("$.planningMonth").value("2026-07"));

        invoices()
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-07')].totalAmount").value(40.00))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-08')].totalAmount").value(60.00));
        budgets("2026-06").andExpect(jsonPath("$[0].spentAmount").value(40.00));
        budgets("2026-07").andExpect(jsonPath("$[0].spentAmount").value(60.00));
    }

    @Test
    @DisplayName("Não estorna mais que a compra, nem estorno, nem compra fora do cartão, nem com data inválida")
    void refundValidation() throws Exception {
        long id = idOf(purchase("2026-06-10", "10.00"));
        long first = idOf(refund(id, "7.00", "2026-06-11").andExpect(status().isCreated()));
        refund(id, "4.00", "2026-06-11")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("O estorno passa do valor da compra. Ainda dá para estornar R$ 3,00."));
        refund(id, "3.00", "2026-06-11").andExpect(status().isCreated());
        refund(id, "0.01", "2026-06-11").andExpect(status().isBadRequest());
        refund(first, "1.00", "2026-06-11").andExpect(status().isBadRequest());

        long other = idOf(purchase("2026-06-10", "10.00"));
        refund(other, "1.00", "2026-06-09").andExpect(status().isBadRequest());
        refund(other, "1.00", LocalDate.now(ZoneId.of("America/Sao_Paulo")).plusDays(1).toString()).andExpect(status().isBadRequest());

        long cash = idOf(mockMvc.perform(json(post("/api/v1/transactions"), token1,
                        "{\"type\":\"EXPENSE\",\"description\":\"Dinheiro\",\"amount\":10.00,\"referenceDate\":\"2026-06-10\",\"categoryId\":"
                                + food.getId() + ",\"status\":\"PAID\"}"))
                .andExpect(status().isCreated()));
        refund(cash, "1.00", "2026-06-11")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Só compras no cartão de crédito podem ser estornadas."));
    }

    @Test
    @DisplayName("Excluir a compra exclui os estornos; estorno não se edita; compra não fica menor que o estornado")
    void editAndCancelRules() throws Exception {
        long id = idOf(purchase("2026-06-10", "10.00"));
        long refundId = idOf(refund(id, "6.00", "2026-06-11"));
        budget("2026-06", "100.00");

        mockMvc.perform(json(put("/api/v1/transactions/" + refundId), token1, purchaseBody("2026-06-11", "6.00")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(json(put("/api/v1/transactions/" + id), token1, purchaseBody("2026-06-10", "5.00")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(json(put("/api/v1/transactions/" + id), token1, purchaseBody("2026-06-10", "12.00")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refundedAmount").value(6.00));
        budgets("2026-06").andExpect(jsonPath("$[0].spentAmount").value(6.00));

        mockMvc.perform(delete("/api/v1/transactions/" + id).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isNoContent());
        transaction(refundId).andExpect(jsonPath("$.status").value("CANCELED"));
        budgets("2026-06").andExpect(jsonPath("$[0].spentAmount").value(0.0));
        refund(id, "1.00", "2026-06-11").andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Outro usuário não estorna compra alheia")
    void isolation() throws Exception {
        long id = idOf(purchase("2026-06-10", "10.00"));
        mockMvc.perform(json(post("/api/v1/transactions/" + id + "/refunds"), token2, "{\"amount\":1.00,\"refundDate\":\"2026-06-11\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/transactions/" + id + "/refunds").contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":1.00,\"refundDate\":\"2026-06-11\"}"))
                .andExpect(status().isUnauthorized());
        transaction(id).andExpect(jsonPath("$.refundedAmount").value(0));
    }

    @Test
    @DisplayName("Estorno avulso no cartão (#116): R$ 50 com categoria desconta da fatura e libera o teto, sem compra ligada")
    void standaloneRefund() throws Exception {
        purchase("2026-06-10", "250.00");
        budget("2026-06", "500.00");

        standalone("2026-06-12", "50.00")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.refund").value(true))
                .andExpect(jsonPath("$.refundOfId").doesNotExist())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.planningMonth").value("2026-06"));

        invoices()
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-07')].totalAmount").value(200.00))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-07')].purchaseCount").value(1));
        budgets("2026-06").andExpect(jsonPath("$[0].spentAmount").value(200.00));
    }

    @Test
    @DisplayName("Estorno avulso depois do fechamento entra na fatura seguinte")
    void standaloneRefundAfterClosing() throws Exception {
        purchase("2026-06-25", "100.00");
        standalone("2026-06-21", "30.00").andExpect(jsonPath("$.planningMonth").value("2026-07"));
        invoices().andExpect(jsonPath("$[?(@.dueMonth == '2026-08')].totalAmount").value(70.00));
    }

    @Test
    @DisplayName("Estorno avulso só no cartão, sem parcelas e sem data futura; edita sem virar compra")
    void standaloneRefundRules() throws Exception {
        mockMvc.perform(json(post("/api/v1/transactions"), token1,
                        "{\"type\":\"EXPENSE\",\"description\":\"Devolução\",\"amount\":10.00,\"referenceDate\":\"2026-06-10\",\"categoryId\":"
                                + food.getId() + ",\"refund\":true}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Estorno só pode ser lançado num cartão de crédito."));
        mockMvc.perform(json(post("/api/v1/transactions"), token1, standaloneBody("2026-06-10", "10.00").replace("}", ",\"installments\":2}")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(json(post("/api/v1/transactions"), token1,
                        standaloneBody(LocalDate.now(ZoneId.of("America/Sao_Paulo")).plusDays(1).toString(), "10.00")))
                .andExpect(status().isBadRequest());

        long refundId = idOf(standalone("2026-06-12", "50.00"));
        mockMvc.perform(json(put("/api/v1/transactions/" + refundId), token1, standaloneBody("2026-06-12", "30.00")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(30.00))
                .andExpect(jsonPath("$.refund").value(true));
        mockMvc.perform(json(put("/api/v1/transactions/" + refundId), token1, purchaseBody("2026-06-12", "30.00")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refund").value(true));

        long purchaseId = idOf(purchase("2026-06-10", "40.00"));
        mockMvc.perform(json(put("/api/v1/transactions/" + purchaseId), token1, standaloneBody("2026-06-10", "40.00")))
                .andExpect(status().isBadRequest());

        mockMvc.perform(delete("/api/v1/transactions/" + refundId).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token2))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/transactions/" + refundId).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isNoContent());
        invoices().andExpect(jsonPath("$[?(@.dueMonth == '2026-07')].totalAmount").value(40.00));
    }

    @Test
    @DisplayName("#183: estornar a compra inteira de R$ 300 em 3x zera as 3 faturas, os tetos e devolve o limite")
    void refundWholeInstallmentPurchase() throws Exception {
        long first = idOf(installments("2026-06-10", "300.00", 3));
        budget("2026-06", "500.00");

        options(first)
                .andExpect(jsonPath("$.installment").value(100.00))
                .andExpect(jsonPath("$.purchase").value(300.00))
                .andExpect(jsonPath("$.purchaseCount").value(3));
        scoped(first, null, "2026-06-12", "PURCHASE")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.refundOfId").value(first))
                .andExpect(jsonPath("$.description").value("Estorno: Parcelada (1/3)"))
                // #192: meses em que os estornos entraram; as parcelas 2 e 3 ficam na fatura delas
                .andExpect(jsonPath("$.refundMonths", org.hamcrest.Matchers.containsInAnyOrder("2026-06", "2026-07", "2026-08")));

        invoices()
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-07')].totalAmount").value(0.0))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-08')].totalAmount").value(0.0))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-09')].totalAmount").value(0.0));
        budgets("2026-06").andExpect(jsonPath("$[0].spentAmount").value(0.0));
        budgets("2026-07").andExpect(jsonPath("$[0].spentAmount").value(0.0));
        budgets("2026-08").andExpect(jsonPath("$[0].spentAmount").value(0.0));
        mockMvc.perform(get("/api/v1/credit-cards/" + accountId).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableLimit").value(5000.00));
        scoped(first, null, "2026-06-12", "PURCHASE")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Esta compra já foi estornada por inteiro."));
    }

    @Test
    @DisplayName("#183: parcela não estornada pode ser estornada depois, só ela ou ela e as próximas, na própria fatura")
    void refundInstallmentsLater() throws Exception {
        long first = idOf(installments("2026-06-10", "300.00", 3));
        long second = parcel(first, 2);

        scoped(first, "100.00", "2026-06-12", "INSTALLMENT").andExpect(status().isCreated());
        scoped(first, "1.00", "2026-06-12", "INSTALLMENT")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Esta parcela já foi estornada por inteiro."));
        options(second)
                .andExpect(jsonPath("$.installment").value(100.00))
                .andExpect(jsonPath("$.remaining").value(200.00))
                .andExpect(jsonPath("$.remainingCount").value(2))
                .andExpect(jsonPath("$.purchase").value(200.00));

        scoped(second, "30.00", "2026-06-12", "INSTALLMENT")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.planningMonth").value("2026-07"));
        scoped(second, null, "2026-06-12", "REMAINING")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount").value(70.00));

        invoices()
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-07')].totalAmount").value(0.0))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-08')].totalAmount").value(0.0))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-09')].totalAmount").value(0.0));
        options(second).andExpect(jsonPath("$.purchase").value(0));
        transaction(second).andExpect(jsonPath("$.refundedAmount").value(100.00));
    }

    @Test
    @DisplayName("#183: o total estornado nunca passa da compra; parcela única não passa da parcela")
    void installmentRefundLimits() throws Exception {
        long first = idOf(installments("2026-06-10", "300.00", 3));
        scoped(first, "100.01", "2026-06-12", "INSTALLMENT")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("O estorno passa do valor da parcela. Ainda dá para estornar R$ 100,00."));
        scoped(first, "40.00", "2026-06-12", null).andExpect(status().isCreated());
        scoped(first, "999.00", "2026-06-12", "PURCHASE").andExpect(status().isCreated());
        options(first).andExpect(jsonPath("$.purchase").value(0));
        invoices()
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-07')].totalAmount").value(0.0))
                .andExpect(jsonPath("$[?(@.dueMonth == '2026-09')].totalAmount").value(0.0));
        scoped(first, null, "2026-06-09", "PURCHASE").andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("#183: mudar o vencimento e o fechamento do cartão leva junto o estorno das parcelas futuras; as faturas seguem zeradas")
    void settingsChangeKeepsFutureRefundsWithParcels() throws Exception {
        String today = LocalDate.now(ZoneId.of("America/Sao_Paulo")).toString();
        long first = idOf(installments(today, "300.00", 6));
        scoped(first, null, today, "PURCHASE").andExpect(status().isCreated());
        invoices().andExpect(jsonPath("$[?(@.totalAmount != 0)]").isEmpty());

        mockMvc.perform(json(put("/api/v1/credit-cards/" + accountId), token1,
                        "{\"name\":\"Cartão fatura\",\"bank\":\"NUBANK\",\"lastFourDigits\":\"1234\",\"creditLimit\":5000.00,\"dueDay\":20,\"closingDaysBeforeDue\":3}"))
                .andExpect(status().isOk());

        invoices().andExpect(jsonPath("$[?(@.totalAmount != 0)]").isEmpty());
    }

    private ResultActions installments(String date, String amount, int count) throws Exception {
        return mockMvc.perform(json(post("/api/v1/transactions"), token1,
                        "{\"type\":\"EXPENSE\",\"description\":\"Parcelada\",\"amount\":" + amount + ",\"referenceDate\":\"" + date
                                + "\",\"categoryId\":" + food.getId() + ",\"financialAccountId\":" + accountId
                                + ",\"status\":\"PAID\",\"installments\":" + count + "}"))
                .andExpect(status().isCreated());
    }

    /** Id da parcela de número {@code number} da mesma compra, pela lista da fatura em que ela cai. */
    private long parcel(long firstId, int number) throws Exception {
        String body = mockMvc.perform(get("/api/v1/transactions").param("month", "2026-0" + (5 + number)).param("size", "100")
                        .contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\\{\"id\":(\\d+)[^{}]*\"installmentNumber\":" + number + "[,}]").matcher(body);
        if (!m.find()) throw new AssertionError("Parcela " + number + " não encontrada: " + body);
        return Long.parseLong(m.group(1));
    }

    private ResultActions options(long id) throws Exception {
        return mockMvc.perform(get("/api/v1/transactions/" + id + "/refunds/options").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk());
    }

    private ResultActions scoped(long id, String amount, String date, String scope) throws Exception {
        return mockMvc.perform(json(post("/api/v1/transactions/" + id + "/refunds"), token1,
                "{\"amount\":" + amount + ",\"refundDate\":\"" + date + "\",\"scope\":" + (scope == null ? "null" : "\"" + scope + "\"") + "}"));
    }

    private ResultActions standalone(String date, String amount) throws Exception {
        return mockMvc.perform(json(post("/api/v1/transactions"), token1, standaloneBody(date, amount)));
    }

    private String standaloneBody(String date, String amount) {
        return "{\"type\":\"EXPENSE\",\"description\":\"Devolução de 1 item\",\"amount\":" + amount + ",\"referenceDate\":\"" + date
                + "\",\"categoryId\":" + food.getId() + ",\"financialAccountId\":" + accountId + ",\"refund\":true}";
    }

    private long idOf(ResultActions result) throws Exception {
        return Long.parseLong(result.andReturn().getResponse().getContentAsString().replaceAll("(?s)^\\{\"id\":(\\d+).*", "$1"));
    }

    private ResultActions refund(long id, String amount, String date) throws Exception {
        return mockMvc.perform(json(post("/api/v1/transactions/" + id + "/refunds"), token1,
                "{\"amount\":" + amount + ",\"refundDate\":\"" + date + "\"}"));
    }

    private String purchaseBody(String date, String amount) {
        return "{\"type\":\"EXPENSE\",\"description\":\"Compra\",\"amount\":" + amount + ",\"referenceDate\":\"" + date
                + "\",\"categoryId\":" + food.getId() + ",\"financialAccountId\":" + accountId + ",\"status\":\"PAID\"}";
    }

    private ResultActions transaction(long id) throws Exception {
        return mockMvc.perform(get("/api/v1/transactions/" + id).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk());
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

    private ResultActions purchase(String date, String amount) throws Exception {
        return mockMvc.perform(json(post("/api/v1/transactions"), token1,
                        "{\"type\":\"EXPENSE\",\"description\":\"Compra\",\"amount\":" + amount + ",\"referenceDate\":\"" + date
                                + "\",\"categoryId\":" + food.getId() + ",\"financialAccountId\":" + accountId + ",\"status\":\"PAID\"}"))
                .andExpect(status().isCreated());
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
