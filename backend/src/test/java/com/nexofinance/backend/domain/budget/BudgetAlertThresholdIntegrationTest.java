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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Faixas de alerta de ponta a ponta (Issue #83): percentuais configuráveis e o caso de 100%,
 * com despesas PENDING e PAID somando no teto pelo HTTP real.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class BudgetAlertThresholdIntegrationTest {

    private static final String MONTH = "2026-09";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TokenService tokenService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CategoryRepository categoryRepository;

    private String token;
    private Category category;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.builder()
                .name("Usuário faixas")
                .email("thresholds." + System.nanoTime() + "@threshold-test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());
        token = "Bearer " + tokenService.generateToken(user);
        category = categoryRepository.save(Category.builder().user(user).name("Mercado faixas").type(CategoryType.EXPENSE).active(true).build());
    }

    @ParameterizedTest(name = "alerta em {0}%")
    @CsvSource({"50, 499.99", "70, 699.99", "90, 899.99"})
    @DisplayName("Percentuais configuráveis: abaixo do aviso é NORMAL, no aviso é WARNING, no teto LIMIT_REACHED e acima EXCEEDED")
    void configurablePercentages(String percentage, String justBelow) throws Exception {
        budget(percentage);
        expense(justBelow, "PENDING");
        alertIs("NORMAL");
        expense("0.01", "PAID");
        alertIs("WARNING");
        expense(new java.math.BigDecimal("1000.00").subtract(new java.math.BigDecimal(justBelow)).subtract(new java.math.BigDecimal("0.01")).toPlainString(), "PENDING");
        alertIs("LIMIT_REACHED").andExpect(jsonPath("$[0].spentAmount").value(1000.00));
        expense("0.01", "PAID");
        alertIs("EXCEEDED").andExpect(jsonPath("$[0].remainingAmount").value(-0.01));
    }

    @Test
    @DisplayName("Alerta em 100%: abaixo do teto fica NORMAL, nunca WARNING; no teto exato LIMIT_REACHED; acima EXCEEDED")
    void alertAtOneHundredPercent() throws Exception {
        budget("100");
        expense("500.00", "PAID");
        expense("499.99", "PENDING");
        alertIs("NORMAL").andExpect(jsonPath("$[0].reachedPercentage").value(100.00));
        expense("0.01", "PAID");
        alertIs("LIMIT_REACHED");
        expense("0.01", "PENDING");
        alertIs("EXCEEDED");
    }

    private void budget(String percentage) throws Exception {
        mockMvc.perform(json(post("/api/v1/budgets"),
                        "{\"categoryId\":" + category.getId() + ",\"referenceMonth\":\"" + MONTH + "\",\"limitAmount\":1000.00,\"alertPercentage\":" + percentage + "}"))
                .andExpect(status().isCreated());
    }

    private void expense(String amount, String transactionStatus) throws Exception {
        mockMvc.perform(json(post("/api/v1/transactions"),
                        "{\"type\":\"EXPENSE\",\"description\":\"Compra\",\"amount\":" + amount + ",\"referenceDate\":\"2026-09-10\",\"planningMonth\":\"" + MONTH
                                + "\",\"categoryId\":" + category.getId() + ",\"status\":\"" + transactionStatus + "\""
                                + ("PAID".equals(transactionStatus) ? ",\"paymentDate\":\"2026-09-10\"" : "") + "}"))
                .andExpect(status().isCreated());
    }

    private ResultActions alertIs(String expected) throws Exception {
        return mockMvc.perform(get("/api/v1/budgets?month=" + MONTH).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].alertStatus").value(expected));
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, String body) {
        return builder.contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token).contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
