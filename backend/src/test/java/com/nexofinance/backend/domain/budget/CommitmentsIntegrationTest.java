package com.nexofinance.backend.domain.budget;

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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Compromissos futuros (Issue #86): o que já está comprometido nos próximos meses de planejamento. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CommitmentsIntegrationTest {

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
    private Category home;
    private long cardId;
    private YearMonth current;

    @BeforeEach
    void setUp() throws Exception {
        User user1 = createUser("commit1");
        token1 = "Bearer " + tokenService.generateToken(user1);
        token2 = "Bearer " + tokenService.generateToken(createUser("commit2"));
        food = categoryRepository.save(Category.builder().user(user1).name("Alimentação compromissos").type(CategoryType.EXPENSE).active(true).build());
        home = categoryRepository.save(Category.builder().user(user1).name("Casa compromissos").type(CategoryType.EXPENSE).active(true).build());
        String body = mockMvc.perform(json(post("/api/v1/credit-cards"), token1,
                        "{\"name\":\"Cartão compromissos\",\"bank\":\"NUBANK\",\"lastFourDigits\":\"4321\",\"creditLimit\":5000.00,\"dueDay\":10,\"closingDaysBeforeDue\":7}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        cardId = Long.parseLong(body.replaceAll("(?s).*\"accountId\":(\\d+).*", "$1"));
        current = YearMonth.now(ZoneId.of("America/Sao_Paulo"));
    }

    @Test
    @DisplayName("Soma por mês e categoria as parcelas e contas futuras, desconta estorno e ignora o mês atual e cancelados")
    void listsFutureCommitments() throws Exception {
        String today = LocalDate.now(ZoneId.of("America/Sao_Paulo")).toString();
        String body = mockMvc.perform(json(post("/api/v1/transactions"), token1,
                        "{\"type\":\"EXPENSE\",\"description\":\"TV\",\"amount\":1200.00,\"referenceDate\":\"" + today
                                + "\",\"categoryId\":" + home.getId() + ",\"financialAccountId\":" + cardId + ",\"installments\":3}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        YearMonth first = YearMonth.parse(body.replaceAll("(?s).*\"planningMonth\":\"([0-9-]+)\".*", "$1"));

        String next = current.plusMonths(1).toString();
        String later = current.plusMonths(4).toString();
        expense("Aluguel", "1500.00", home, current.plusMonths(4));
        expense("Feira", "200.00", food, current.plusMonths(4));
        expense("Mês atual", "999.00", food, current);
        long canceled = expense("Cancelada", "777.00", food, current.plusMonths(4));
        mockMvc.perform(delete("/api/v1/transactions/" + canceled).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isNoContent());

        // As parcelas da TV que caem depois do mês atual aparecem uma por mês.
        String lastInstallment = first.plusMonths(2).toString();

        mockMvc.perform(get("/api/v1/budgets/commitments").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.planningMonth == '" + current + "')]").isEmpty())
                .andExpect(jsonPath("$[?(@.planningMonth == '" + later + "')].totalAmount").value(1700.00))
                .andExpect(jsonPath("$[?(@.planningMonth == '" + later + "')].itemCount").value(2))
                .andExpect(jsonPath("$[?(@.planningMonth == '" + later + "')].categories[0].categoryName").value("Casa compromissos"))
                .andExpect(jsonPath("$[?(@.planningMonth == '" + later + "')].categories[0].amount").value(1500.00))
                .andExpect(jsonPath("$[?(@.planningMonth == '" + lastInstallment + "')].installmentCount").value(1))
                .andExpect(jsonPath("$[?(@.planningMonth == '" + lastInstallment + "')].categories[0].amount").value(400.00));

        // Parcelas podem ir até 24 meses: a janela máxima também
        mockMvc.perform(get("/api/v1/budgets/commitments?months=24").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/budgets/commitments?months=1").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].planningMonth").value(next));
    }

    @Test
    @DisplayName("Estorno avulso depois do fechamento entra no mês seguinte e desconta do compromisso")
    void refundReducesCommitment() throws Exception {
        LocalDate today = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
        // Cartão que já fechou: o que for lançado hoje vai para a próxima fatura (mês futuro). Feriados e fins de
        // semana mudam o vencimento e o fechamento, então procura um vencimento em que a compra de hoje caia
        // num mês futuro, em vez de depender do dia em que o teste roda.
        long closedCard = -1;
        String month = null;
        for (int offset = 6; offset <= 20 && month == null; offset++) {
            LocalDate due = today.plusDays(offset);
            if (due.getDayOfMonth() > 28) continue;
            String card = mockMvc.perform(json(post("/api/v1/credit-cards"), token1,
                            "{\"name\":\"Cartão fechado " + offset + "\",\"bank\":\"NUBANK\",\"lastFourDigits\":\"9999\",\"creditLimit\":5000.00,\"dueDay\":"
                                    + due.getDayOfMonth() + ",\"closingDaysBeforeDue\":" + (offset + 1) + "}"))
                    .andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString();
            long cardId = Long.parseLong(card.replaceAll("(?s).*\"accountId\":(\\d+).*", "$1"));
            String purchase = mockMvc.perform(json(post("/api/v1/transactions"), token1,
                            "{\"type\":\"EXPENSE\",\"description\":\"Shopee\",\"amount\":300.00,\"referenceDate\":\"" + today
                                    + "\",\"categoryId\":" + food.getId() + ",\"financialAccountId\":" + cardId + "}"))
                    .andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString();
            String planned = purchase.replaceAll("(?s).*\"planningMonth\":\"([0-9-]+)\".*", "$1");
            long purchaseId = Long.parseLong(purchase.replaceAll("(?s)^\\{\"id\":(\\d+).*", "$1"));
            if (YearMonth.parse(planned).isAfter(current)) {
                closedCard = cardId;
                month = planned;
            } else {
                mockMvc.perform(delete("/api/v1/transactions/" + purchaseId).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                        .andExpect(status().isNoContent());
            }
        }
        org.junit.jupiter.api.Assumptions.assumeTrue(month != null, "nenhum vencimento próximo deixa a compra de hoje num mês futuro");

        mockMvc.perform(json(post("/api/v1/transactions"), token1,
                        "{\"type\":\"EXPENSE\",\"description\":\"Devolução\",\"amount\":50.00,\"referenceDate\":\"" + today
                                + "\",\"categoryId\":" + food.getId() + ",\"financialAccountId\":" + closedCard + ",\"refund\":true}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.planningMonth").value(month));

        mockMvc.perform(get("/api/v1/budgets/commitments").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$[?(@.planningMonth == '" + month + "')].totalAmount").value(250.00))
                .andExpect(jsonPath("$[?(@.planningMonth == '" + month + "')].itemCount").value(1));
    }

    @Test
    @DisplayName("Cada usuário vê só os seus compromissos; meses fora de 1 a 24 são recusados")
    void isolationAndValidation() throws Exception {
        expense("Aluguel", "1500.00", home, current.plusMonths(1));
        mockMvc.perform(get("/api/v1/budgets/commitments").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token2))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
        mockMvc.perform(get("/api/v1/budgets/commitments?months=0").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/budgets/commitments?months=25").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/budgets/commitments").contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());
    }

    private long expense(String description, String amount, Category category, YearMonth planningMonth) throws Exception {
        String body = mockMvc.perform(json(post("/api/v1/transactions"), token1,
                        "{\"type\":\"EXPENSE\",\"description\":\"" + description + "\",\"amount\":" + amount + ",\"referenceDate\":\""
                                + planningMonth.atDay(5) + "\",\"planningMonth\":\"" + planningMonth + "\",\"categoryId\":" + category.getId() + "}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return Long.parseLong(body.replaceAll("(?s)^\\{\"id\":(\\d+).*", "$1"));
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, String token, String body) {
        return builder.contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private User createUser(String prefix) {
        return userRepository.save(User.builder()
                .name("Usuário " + prefix)
                .email(prefix + "." + System.nanoTime() + "@commitments-test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());
    }
}
