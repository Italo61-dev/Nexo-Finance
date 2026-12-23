package com.nexofinance.backend.domain.category;

import com.nexofinance.backend.domain.auth.TokenService;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Archive (logical deactivation), restore and permanent deletion of categories and subcategories (#89).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CategoryArchiveIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TokenService tokenService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private SubcategoryRepository subcategoryRepository;
    @Autowired
    private EntityManager entityManager;

    private User user1;
    private User user2;
    private String token1;
    private String token2;
    private Category pets;
    private Subcategory racao;
    private Category globalCategory;

    @BeforeEach
    void setUp() {
        user1 = createUser("archive1");
        user2 = createUser("archive2");
        token1 = "Bearer " + tokenService.generateToken(user1);
        token2 = "Bearer " + tokenService.generateToken(user2);
        pets = categoryRepository.save(Category.builder().user(user1).name("Pets").type(CategoryType.EXPENSE).active(true).build());
        racao = subcategoryRepository.save(Subcategory.builder().category(pets).name("Ração").active(true).build());
        globalCategory = categoryRepository.findAll().stream().filter(Category::isGlobal).findFirst().orElseThrow();
        entityManager.flush();
    }

    @Test
    @DisplayName("Archived categories leave the main list, appear in the archived list and can be restored")
    void shouldArchiveListAndRestoreCategory() throws Exception {
        mockMvc.perform(delete("/api/v1/categories/" + pets.getId()).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/categories").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$[?(@.id == " + pets.getId() + ")]").isEmpty());

        mockMvc.perform(get("/api/v1/categories").param("archived", "true").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("Pets"))
                .andExpect(jsonPath("$[0].active").value(false));

        // Another user does not see it and cannot restore it
        mockMvc.perform(get("/api/v1/categories").param("archived", "true").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token2))
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(put("/api/v1/categories/" + pets.getId() + "/restore").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token2))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/api/v1/categories/" + pets.getId() + "/restore").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));

        // Subcategories come back with the restored category
        mockMvc.perform(get("/api/v1/categories/" + pets.getId() + "/subcategories").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$[0].name").value("Ração"));
    }

    @Test
    @DisplayName("System categories cannot be restored or deleted")
    void shouldBlockGlobalCategory() throws Exception {
        mockMvc.perform(put("/api/v1/categories/" + globalCategory.getId() + "/restore").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/categories/" + globalCategory.getId() + "/permanent").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Permanently deletes a never-used category together with its subcategories")
    void shouldDeleteUnusedCategoryPermanently() throws Exception {
        mockMvc.perform(delete("/api/v1/categories/" + pets.getId() + "/permanent").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token2))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/categories/" + pets.getId() + "/permanent").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isNoContent());

        entityManager.clear();
        assertThat(categoryRepository.findById(pets.getId())).isEmpty();
        assertThat(subcategoryRepository.findById(racao.getId())).isEmpty();
    }

    @Test
    @DisplayName("Refuses to delete a category used by transactions and keeps it intact")
    void shouldRefuseDeletingUsedCategory() throws Exception {
        insertTransaction(pets.getId(), null);

        mockMvc.perform(delete("/api/v1/categories/" + pets.getId() + "/permanent").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("Arquive-a")));

        entityManager.clear();
        assertThat(categoryRepository.findById(pets.getId())).isPresent();
    }

    @Test
    @DisplayName("Refuses to delete a category with a monthly ceiling")
    void shouldRefuseDeletingCategoryWithBudget() throws Exception {
        entityManager.createNativeQuery("""
                INSERT INTO category_budgets (user_id, category_id, reference_month, limit_amount)
                VALUES (:userId, :categoryId, :month, 100.00)
                """)
                .setParameter("userId", user1.getId())
                .setParameter("categoryId", pets.getId())
                .setParameter("month", YearMonth.now().toString())
                .executeUpdate();

        mockMvc.perform(delete("/api/v1/categories/" + pets.getId() + "/permanent").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Archived subcategories are listed, restored and, when unused, permanently deleted")
    void shouldArchiveRestoreAndDeleteSubcategory() throws Exception {
        mockMvc.perform(delete("/api/v1/subcategories/" + racao.getId()).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/subcategories/archived").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].categoryId").value(pets.getId()));
        mockMvc.perform(get("/api/v1/subcategories/archived").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token2))
                .andExpect(jsonPath("$.length()").value(0));

        mockMvc.perform(put("/api/v1/subcategories/" + racao.getId() + "/restore").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));

        mockMvc.perform(delete("/api/v1/subcategories/" + racao.getId() + "/permanent").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token2))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/subcategories/" + racao.getId() + "/permanent").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isNoContent());
        entityManager.clear();
        assertThat(subcategoryRepository.findById(racao.getId())).isEmpty();
    }

    @Test
    @DisplayName("A subcategory cannot be restored while its category is archived")
    void shouldRequireActiveCategoryToRestoreSubcategory() throws Exception {
        mockMvc.perform(delete("/api/v1/subcategories/" + racao.getId()).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1));
        mockMvc.perform(delete("/api/v1/categories/" + pets.getId()).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1));

        mockMvc.perform(put("/api/v1/subcategories/" + racao.getId() + "/restore").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("Restaure a categoria")));
    }

    @Test
    @DisplayName("Refuses to delete a subcategory used by transactions")
    void shouldRefuseDeletingUsedSubcategory() throws Exception {
        insertTransaction(pets.getId(), racao.getId());

        mockMvc.perform(delete("/api/v1/subcategories/" + racao.getId() + "/permanent").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isConflict());
        entityManager.clear();
        assertThat(subcategoryRepository.findById(racao.getId())).isPresent();
    }

    @Test
    @DisplayName("Duplicate name message is in Portuguese and mentions archived items")
    void shouldExplainDuplicateNameInPortuguese() throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/categories")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, token1)
                        .contentType("application/json")
                        .content("{\"name\":\"pets\",\"type\":\"EXPENSE\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Já existe uma categoria de despesa chamada 'pets' (inclusive entre as arquivadas)"));
    }

    private void insertTransaction(Long categoryId, Long subcategoryId) {
        LocalDate today = LocalDate.now();
        entityManager.createNativeQuery("""
                INSERT INTO transactions (
                    user_id, type, description, amount, reference_date, planning_month, category_id, subcategory_id, transaction_status
                ) VALUES (
                    :userId, 'EXPENSE', 'Lançamento de teste', :amount, :referenceDate, :planningMonth, :categoryId, :subcategoryId, 'PAID'
                )
                """)
                .setParameter("userId", user1.getId())
                .setParameter("amount", new BigDecimal("10.00"))
                .setParameter("referenceDate", today)
                .setParameter("planningMonth", YearMonth.from(today).toString())
                .setParameter("categoryId", categoryId)
                .setParameter("subcategoryId", subcategoryId)
                .executeUpdate();
    }

    private User createUser(String prefix) {
        return userRepository.save(User.builder()
                .name("Usuário " + prefix)
                .email(prefix + "." + System.nanoTime() + "@archive-test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());
    }
}
