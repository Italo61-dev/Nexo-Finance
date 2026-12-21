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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class BudgetDeleteCopyIntegrationTest {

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
        user1 = createUser("budgetcopy1");
        user2 = createUser("budgetcopy2");
        tokenUser1 = tokenService.generateToken(user1);
        tokenUser2 = tokenService.generateToken(user2);
        categoryA = createCategory(user1, "Mercado copy");
        categoryB = createCategory(user1, "Lazer copy");
        entityManager.flush();
    }

    @Test
    @DisplayName("DELETE /budgets/{id} remove o teto e o alerta, e não deixa outro usuário remover")
    void shouldDeleteBudgetAndItsAlert() throws Exception {
        insertExpense(user1.getId(), categoryA.getId(), new BigDecimal("90.00"), LocalDate.of(2026, 12, 3));
        entityManager.flush();
        BudgetDetailResponseDTO created = createBudget(tokenUser1, categoryA.getId(), "2026-12", "100.00", null);
        assertThat(created.alert()).isNotNull();

        mockMvc.perform(delete("/api/v1/budgets/" + created.budget().id())
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser2))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/budgets/" + created.budget().id())
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isNoContent());

        entityManager.clear();
        assertThat(categoryBudgetRepository.findById(created.budget().id())).isEmpty();
        assertThat(categoryAlertRepository.findById(created.alert().id())).isEmpty();

        mockMvc.perform(delete("/api/v1/budgets/" + created.budget().id())
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isNotFound());

        // Depois de remover, dá para criar de novo no mesmo mês
        createBudget(tokenUser1, categoryA.getId(), "2026-12", "150.00", null);
    }

    @Test
    @DisplayName("POST /budgets/copy copia tetos sem duplicar, recalcula o gasto e ignora categorias arquivadas")
    void shouldCopyBudgetsWithoutDuplicates() throws Exception {
        Category archived = createCategory(user1, "Arquivada copy");
        // Gravados direto, sem marcar os meses como preparados, para testar só a cópia manual
        saveBudget(categoryA, "2026-11", "500.00", "70.00");
        saveBudget(categoryB, "2026-11", "200.00", null);
        saveBudget(archived, "2026-11", "300.00", null);
        archived.setActive(false);
        categoryRepository.saveAndFlush(archived);

        // Categoria B já tem teto no destino: não pode ser sobrescrita
        saveBudget(categoryB, "2026-12", "999.00", null);
        insertExpense(user1.getId(), categoryA.getId(), new BigDecimal("400.00"), LocalDate.of(2026, 12, 8));
        entityManager.flush();

        mockMvc.perform(post("/api/v1/budgets/copy")
                        .contextPath("/api/v1")
                        .param("from", "2026-11")
                        .param("to", "2026-12")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].budget.categoryId").value(categoryA.getId()))
                .andExpect(jsonPath("$[0].budget.referenceMonth").value("2026-12"))
                .andExpect(jsonPath("$[0].budget.limitAmount").value(500.00))
                .andExpect(jsonPath("$[0].budget.alertPercentage").value(70.00))
                .andExpect(jsonPath("$[0].spentAmount").value(400.00))
                .andExpect(jsonPath("$[0].alertStatus").value("WARNING"));

        mockMvc.perform(get("/api/v1/budgets")
                        .contextPath("/api/v1")
                        .param("month", "2026-12")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[?(@.budget.categoryId == " + categoryB.getId() + ")].budget.limitAmount").value(999.00));

        // Copiar de novo não cria nada
        mockMvc.perform(post("/api/v1/budgets/copy")
                        .contextPath("/api/v1")
                        .param("from", "2026-11")
                        .param("to", "2026-12")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    @DisplayName("POST /budgets/copy só copia os tetos do próprio usuário")
    void shouldIsolateCopyBetweenUsers() throws Exception {
        createBudget(tokenUser1, categoryA.getId(), "2026-11", "500.00", null);

        mockMvc.perform(post("/api/v1/budgets/copy")
                        .contextPath("/api/v1")
                        .param("from", "2026-11")
                        .param("to", "2026-12")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser2))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        assertThat(categoryBudgetRepository.findByUserIdAndReferenceMonthOrderByCategoryName(user2.getId(), "2026-12")).isEmpty();
        assertThat(categoryBudgetRepository.findByUserIdAndReferenceMonthOrderByCategoryName(user1.getId(), "2026-12")).isEmpty();
    }

    @Test
    @DisplayName("POST /budgets/copy recusa meses inválidos ou iguais, e exige login")
    void shouldValidateCopyParameters() throws Exception {
        mockMvc.perform(post("/api/v1/budgets/copy")
                        .contextPath("/api/v1")
                        .param("from", "2026-12")
                        .param("to", "2026-12")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/budgets/copy")
                        .contextPath("/api/v1")
                        .param("from", "2026-13")
                        .param("to", "2026-12")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/budgets/copy")
                        .contextPath("/api/v1")
                        .param("from", "2026-11")
                        .param("to", "2026-12"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(delete("/api/v1/budgets/1").contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());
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
