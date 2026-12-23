package com.nexofinance.backend.domain.budget;

import com.nexofinance.backend.domain.auth.TokenService;
import com.nexofinance.backend.domain.budget.dto.BudgetDetailResponseDTO;
import com.nexofinance.backend.domain.budget.dto.BudgetRequestDTO;
import com.nexofinance.backend.domain.category.Category;
import com.nexofinance.backend.domain.category.CategoryRepository;
import com.nexofinance.backend.domain.category.CategoryType;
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
import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class BudgetRecurringIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CategoryBudgetRepository categoryBudgetRepository;

    @Autowired
    private CategoryAlertRepository categoryAlertRepository;

    @Autowired
    private EntityManager entityManager;

    private User user1;
    private User user2;
    private String tokenUser1;
    private String tokenUser2;
    private Category categoryA;
    private Category categoryB;

    @BeforeEach
    void setUp() {
        user1 = createUser("recurring1");
        user2 = createUser("recurring2");
        tokenUser1 = tokenService.generateToken(user1);
        tokenUser2 = tokenService.generateToken(user2);
        categoryA = createCategory(user1, "Mercado rec");
        categoryB = createCategory(user1, "Lazer rec");
        entityManager.flush();
    }

    @Test
    @DisplayName("Mês novo abre com os tetos do último mês preparado, e o gasto já conta")
    void newMonthCarriesBudgetsOver() throws Exception {
        createBudget(tokenUser1, categoryA.getId(), "2026-12", "500.00", "70.00");
        insertExpense(user1.getId(), categoryA.getId(), new BigDecimal("400.00"), LocalDate.of(2027, 2, 5));
        entityManager.flush();

        // Pula janeiro: fevereiro copia de dezembro
        listMonth(tokenUser1, "2027-02")
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].budget.limitAmount").value(500.00))
                .andExpect(jsonPath("$[0].budget.alertPercentage").value(70.00))
                .andExpect(jsonPath("$[0].alertStatus").value("WARNING"));

        // O outro usuário não recebe nada
        listMonth(tokenUser2, "2027-02").andExpect(jsonPath("$", hasSize(0)));
        // Um mês antes do primeiro teto continua vazio
        listMonth(tokenUser1, "2026-10").andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    @DisplayName("Editar vale para o mês e os seguintes; os anteriores ficam como estavam")
    void editAppliesForward() throws Exception {
        BudgetDetailResponseDTO nov = createBudget(tokenUser1, categoryA.getId(), "2026-11", "300.00", null);
        listMonth(tokenUser1, "2026-12");
        listMonth(tokenUser1, "2027-03");
        Long decId = categoryBudgetRepository.findByUserIdAndReferenceMonthOrderByCategoryName(user1.getId(), "2026-12").get(0).getId();

        mockMvc.perform(put("/api/v1/budgets/" + decId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"limitAmount\": 450.00, \"alertPercentage\": 90}"))
                .andExpect(status().isOk());

        listMonth(tokenUser1, "2026-11").andExpect(jsonPath("$[0].budget.limitAmount").value(300.00));
        listMonth(tokenUser1, "2027-03").andExpect(jsonPath("$[0].budget.limitAmount").value(450.00));
        // Janeiro ainda não tinha sido aberto: copia do último preparado antes dele (dezembro)
        listMonth(tokenUser1, "2027-01").andExpect(jsonPath("$[0].budget.limitAmount").value(450.00));
        assertThat(nov.budget().limitAmount()).isEqualByComparingTo("300.00");
    }

    @Test
    @DisplayName("Remover vale para o mês e os seguintes, e um mês esvaziado não volta a ser preenchido")
    void deleteAppliesForward() throws Exception {
        createBudget(tokenUser1, categoryA.getId(), "2026-11", "300.00", null);
        createBudget(tokenUser1, categoryB.getId(), "2026-11", "100.00", null);
        listMonth(tokenUser1, "2026-12");
        listMonth(tokenUser1, "2027-02");
        Long decA = categoryBudgetRepository.findByUserIdAndReferenceMonthOrderByCategoryName(user1.getId(), "2026-12").stream()
                .filter(b -> b.getCategory().getId().equals(categoryA.getId())).findFirst().orElseThrow().getId();

        mockMvc.perform(delete("/api/v1/budgets/" + decA).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isNoContent());

        listMonth(tokenUser1, "2026-11").andExpect(jsonPath("$", hasSize(2)));
        listMonth(tokenUser1, "2026-12").andExpect(jsonPath("$", hasSize(1)));
        listMonth(tokenUser1, "2027-01").andExpect(jsonPath("$", hasSize(1)));
        listMonth(tokenUser1, "2027-02").andExpect(jsonPath("$", hasSize(1)));
        listMonth(tokenUser1, "2027-02").andExpect(jsonPath("$[0].budget.categoryId").value(categoryB.getId()));
    }

    @Test
    @DisplayName("Criar vale para o mês e os seguintes já abertos")
    void createAppliesForward() throws Exception {
        listMonth(tokenUser1, "2026-12");
        listMonth(tokenUser1, "2027-04");
        createBudget(tokenUser1, categoryA.getId(), "2026-12", "250.00", null);

        listMonth(tokenUser1, "2027-04").andExpect(jsonPath("$[0].budget.limitAmount").value(250.00));
        listMonth(tokenUser1, "2026-11").andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    @DisplayName("Lançamento num mês ainda não aberto já conta no teto e gera alerta")
    void expenseInFutureMonthTriggersAlert() throws Exception {
        createBudget(tokenUser1, categoryA.getId(), "2026-12", "100.00", null);
        mockMvc.perform(post("/api/v1/transactions")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"EXPENSE\",\"description\":\"Parcela\",\"amount\":120.00,"
                                + "\"referenceDate\":\"2027-03-10\",\"categoryId\":" + categoryA.getId() + "}"))
                .andExpect(status().isCreated());

        entityManager.clear();
        assertThat(categoryAlertRepository.findByUser_IdAndCategory_IdAndReferenceMonth(user1.getId(), categoryA.getId(), "2027-03"))
                .get().extracting(CategoryAlert::getAlertStatus).isEqualTo(AlertStatus.EXCEEDED);
    }

    private org.springframework.test.web.servlet.ResultActions listMonth(String token, String month) throws Exception {
        return mockMvc.perform(get("/api/v1/budgets")
                        .contextPath("/api/v1")
                        .param("month", month)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk());
    }

    private BudgetDetailResponseDTO createBudget(String token, Long categoryId, String month, String limit, String alert) throws Exception {
        String body = mockMvc.perform(post("/api/v1/budgets")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new BudgetRequestDTO(
                                categoryId, month, new BigDecimal(limit), alert != null ? new BigDecimal(alert) : null))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readValue(body, BudgetDetailResponseDTO.class);
    }

    private void saveBudget(Category category, String month, String limit, String alert) {
        categoryBudgetRepository.save(CategoryBudget.builder()
                .user(user1)
                .category(category)
                .referenceMonth(month)
                .limitAmount(new BigDecimal(limit))
                .alertPercentage(alert != null ? new BigDecimal(alert) : null)
                .build());
    }

    private Category createCategory(User owner, String name) {
        return categoryRepository.save(Category.builder()
                .user(owner)
                .name(name)
                .type(CategoryType.EXPENSE)
                .active(true)
                .build());
    }

    private void insertExpense(Long userId, Long categoryId, BigDecimal amount, LocalDate referenceDate) {
        entityManager.createNativeQuery("""
                INSERT INTO transactions (
                    user_id, type, description, amount, reference_date, planning_month, category_id, transaction_status
                ) VALUES (
                    :userId, 'EXPENSE', 'Lançamento de teste', :amount, :referenceDate, :planningMonth, :categoryId, 'PAID'
                )
                """)
                .setParameter("userId", userId)
                .setParameter("amount", amount)
                .setParameter("referenceDate", referenceDate)
                .setParameter("planningMonth", YearMonth.from(referenceDate).toString())
                .setParameter("categoryId", categoryId)
                .executeUpdate();
    }

    private User createUser(String prefix) {
        return userRepository.save(User.builder()
                .name("Usuário " + prefix)
                .email(prefix + "." + System.nanoTime() + "@budget-test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());
    }
}
