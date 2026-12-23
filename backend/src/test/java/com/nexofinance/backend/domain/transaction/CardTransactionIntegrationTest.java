package com.nexofinance.backend.domain.transaction;

import com.nexofinance.backend.domain.category.Category;
import com.nexofinance.backend.domain.category.CategoryRepository;
import com.nexofinance.backend.domain.category.CategoryType;
import com.nexofinance.backend.domain.user.AuthProvider;
import com.nexofinance.backend.domain.user.Role;
import com.nexofinance.backend.domain.user.User;
import com.nexofinance.backend.domain.user.UserRepository;
import com.nexofinance.backend.domain.auth.TokenService;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Compra no cartão conta no mês de planejamento da fatura, e não no mês da compra (#86). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CardTransactionIntegrationTest {

    // Vence dia 1, fecha 11 dias antes: em 2027, fatura de fevereiro vence 01/02 e fecha 21/01.
    private static final String CARD = """
            {"name":"Roxinho","bank":"NUBANK","lastFourDigits":"1234","creditLimit":5000.00,"dueDay":1,"closingDaysBeforeDue":11}
            """;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TokenService tokenService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private ObjectMapper objectMapper;

    private String token;
    private Long foodCategoryId;
    private Long cardAccountId;
    private Long checkingAccountId;

    @BeforeEach
    void setUp() throws Exception {
        User user = userRepository.save(User.builder()
                .name("Usuário cartão")
                .email("cardtx." + System.nanoTime() + "@card-test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());
        token = "Bearer " + tokenService.generateToken(user);
        foodCategoryId = categoryRepository.findAll().stream()
                .filter(c -> c.isGlobal() && c.getType() == CategoryType.EXPENSE)
                .map(Category::getId)
                .findFirst()
                .orElseThrow();
        cardAccountId = read(mockMvc.perform(json(post("/api/v1/credit-cards"), CARD))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("accountId").asLong();
        checkingAccountId = read(mockMvc.perform(json(post("/api/v1/accounts"),
                        "{\"name\":\"Conta salário\",\"institution\":null,\"type\":\"CHECKING\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    @Test
    @DisplayName("Compra antes do fechamento conta no mês da fatura; no dia do fechamento ou depois, no mês seguinte")
    void cardPurchaseUsesInvoicePlanningMonth() throws Exception {
        mockMvc.perform(json(post("/api/v1/transactions"), expense("2027-01-20", cardAccountId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.planningMonth").value("2027-01"))
                .andExpect(jsonPath("$.paymentMethod").value("CREDIT_CARD"));

        mockMvc.perform(json(post("/api/v1/transactions"), expense("2027-01-21", cardAccountId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.planningMonth").value("2027-02"));
    }

    @Test
    @DisplayName("Ignora o mês de planejamento enviado quando a compra é no cartão")
    void cardPurchaseIgnoresRequestedPlanningMonth() throws Exception {
        String body = expense("2027-01-25", cardAccountId).replace("}", ",\"planningMonth\":\"2026-11\"}");
        mockMvc.perform(json(post("/api/v1/transactions"), body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.planningMonth").value("2027-02"));
    }

    @Test
    @DisplayName("Conta comum segue o mês da data; ao trocar para o cartão, o mês passa a ser o da fatura")
    void switchingAccountRecomputesPlanningMonth() throws Exception {
        Long id = read(mockMvc.perform(json(post("/api/v1/transactions"), expense("2027-01-25", checkingAccountId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.planningMonth").value("2027-01"))
                .andReturn().getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(json(put("/api/v1/transactions/" + id), expense("2027-01-25", cardAccountId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planningMonth").value("2027-02"));

        mockMvc.perform(json(put("/api/v1/transactions/" + id), expense("2027-01-25", checkingAccountId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planningMonth").value("2027-01"));
    }

    @Test
    @DisplayName("Mostra a fatura em que uma compra entra antes de salvar")
    void showsInvoiceForPurchaseDate() throws Exception {
        mockMvc.perform(get("/api/v1/credit-cards/" + cardAccountId + "/cycle").param("date", "2027-01-21")
                        .contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.closingDate").value("2027-02-18"))
                .andExpect(jsonPath("$.dueDate").value("2027-03-01"))
                .andExpect(jsonPath("$.planningMonth").value("2027-02"));
    }

    private String expense(String date, Long accountId) {
        return """
                {"type":"EXPENSE","description":"Mercado","amount":120.50,"referenceDate":"%s","categoryId":%d,"financialAccountId":%d}
                """.formatted(date, foodCategoryId, accountId);
    }

    private JsonNode read(String json) throws Exception {
        return objectMapper.readTree(json);
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, String body) {
        return builder.contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
