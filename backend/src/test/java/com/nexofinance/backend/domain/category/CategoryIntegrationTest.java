package com.nexofinance.backend.domain.category;

import com.nexofinance.backend.domain.auth.TokenService;
import com.nexofinance.backend.domain.category.dto.CategoryRequestDTO;
import com.nexofinance.backend.domain.category.dto.CategoryResponseDTO;
import com.nexofinance.backend.domain.category.dto.SubcategoryRequestDTO;
import com.nexofinance.backend.domain.category.dto.SubcategoryResponseDTO;
import com.nexofinance.backend.domain.category.exception.CategoryAlreadyExistsException;
import com.nexofinance.backend.domain.category.exception.CategoryNotFoundException;
import com.nexofinance.backend.domain.category.exception.GlobalCategoryModificationException;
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

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CategoryIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private SubcategoryRepository subcategoryRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CategoryService categoryService;

    @Autowired
    private SubcategoryService subcategoryService;

    @Autowired
    private EntityManager entityManager;

    private User user1;
    private User user2;
    private String tokenUser1;
    private String tokenUser2;

    @BeforeEach
    void setUp() {
        user1 = userRepository.save(User.builder()
                .name("Integration User 1")
                .email("integ1." + System.currentTimeMillis() + "@test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());

        user2 = userRepository.save(User.builder()
                .name("Integration User 2")
                .email("integ2." + System.currentTimeMillis() + "@test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());

        tokenUser1 = tokenService.generateToken(user1);
        tokenUser2 = tokenService.generateToken(user2);
    }

    // ==========================================
    // 1. DEFAULT GLOBAL CATEGORIES SEED
    // ==========================================

    @Test
    @DisplayName("1. Seed execution: Should verify presence of the 10 default global categories")
    void shouldVerifyDefaultGlobalCategoriesFromSeed() {
        List<Category> globalCategories = categoryRepository.findAll().stream()
                .filter(Category::isGlobal)
                .toList();

        Set<String> globalNames = globalCategories.stream()
                .map(Category::getName)
                .collect(Collectors.toSet());

        Set<String> expectedNames = Set.of(
                "Moradia", "Alimentação", "Transporte", "Saúde", "Lazer",
                "Pessoal", "Casa", "Educação", "Investimentos", "Dívidas"
        );

        assertThat(globalNames).containsAll(expectedNames);

        globalCategories.stream()
                .filter(c -> expectedNames.contains(c.getName()))
                .forEach(c -> {
                    assertThat(c.getType()).isEqualTo(CategoryType.EXPENSE);
                    assertThat(c.getActive()).isTrue();
                    assertThat(c.getUser()).isNull();
                });
    }

    // ==========================================
    // 2. JPA MAPPING AND PERSISTENCE
    // ==========================================

    @Test
    @DisplayName("2. JPA mapping and persistence: Should persist and retrieve category and subcategory with timestamps and relations")
    void shouldPersistAndRetrieveCategoryAndSubcategory() {
        Category category = Category.builder()
                .user(user1)
                .name("Persistence Category")
                .type(CategoryType.INCOME)
                .active(true)
                .build();

        Category saved = categoryRepository.save(category);
        entityManager.flush();

        Subcategory subcategory = Subcategory.builder()
                .category(saved)
                .name("Persistence Subcategory")
                .active(true)
                .build();

        Subcategory savedSub = subcategoryRepository.save(subcategory);
        entityManager.flush();
        entityManager.clear();

        Category reloaded = categoryRepository.findById(saved.getId()).orElseThrow();
        assertThat(reloaded.getName()).isEqualTo("Persistence Category");
        assertThat(reloaded.getCreatedAt()).isNotNull();
        assertThat(reloaded.getUpdatedAt()).isNotNull();

        Subcategory reloadedSub = subcategoryRepository.findById(savedSub.getId()).orElseThrow();
        assertThat(reloadedSub.getName()).isEqualTo("Persistence Subcategory");
        assertThat(reloadedSub.getCategory().getId()).isEqualTo(reloaded.getId());
    }

    // ==========================================
    // 3. MULTI-TENANT ISOLATION AND GLOBAL RESOURCES
    // ==========================================

    @Test
    @DisplayName("3. Multi-tenant isolation: Category queries must not expose other users' private categories")
    void shouldIsolateCategoriesBetweenUsers() {
        categoryRepository.save(Category.builder()
                .user(user1)
                .name("Private User 1")
                .type(CategoryType.EXPENSE)
                .active(true)
                .build());

        categoryRepository.save(Category.builder()
                .user(user2)
                .name("Private User 2")
                .type(CategoryType.EXPENSE)
                .active(true)
                .build());

        entityManager.flush();

        List<CategoryResponseDTO> list1 = categoryService.listCategories(user1.getId(), null);
        List<CategoryResponseDTO> list2 = categoryService.listCategories(user2.getId(), null);

        Set<String> namesList1 = list1.stream().map(CategoryResponseDTO::name).collect(Collectors.toSet());
        Set<String> namesList2 = list2.stream().map(CategoryResponseDTO::name).collect(Collectors.toSet());

        assertThat(namesList1).contains("Private User 1");
        assertThat(namesList1).doesNotContain("Private User 2");

        assertThat(namesList2).contains("Private User 2");
        assertThat(namesList2).doesNotContain("Private User 1");

        // Categorias do sistema não entram na lista: são sugestões (#108)
        assertThat(namesList1).doesNotContain("Alimentação", "Transporte");
        assertThat(categoryService.listSuggestions(user1.getId(), CategoryType.EXPENSE))
                .extracting(CategoryResponseDTO::name).contains("Alimentação", "Transporte");
    }

    // ==========================================
    // 4. INACTIVE PARENT CATEGORY AND SUBCATEGORIES
    // ==========================================

    @Test
    @DisplayName("4. Inactive parent category: Subcategories must be hidden from selection while preserving their original active flag")
    void shouldHideSubcategoriesWhenParentCategoryIsDeactivatedWithoutCascadingActiveFlag() {
        Category activeCategory = categoryRepository.save(Category.builder()
                .user(user1)
                .name("Active Home Expenses")
                .type(CategoryType.EXPENSE)
                .active(true)
                .build());

        Subcategory activeSub = subcategoryRepository.save(Subcategory.builder()
                .category(activeCategory)
                .name("Maintenance")
                .active(true)
                .build());

        entityManager.flush();

        // 1. Before deactivation: active subcategory is listed
        List<SubcategoryResponseDTO> subs = subcategoryService.listSubcategories(activeCategory.getId(), user1.getId());
        assertThat(subs).hasSize(1);
        assertThat(subs.get(0).name()).isEqualTo("Maintenance");

        // 2. Deactivate parent category
        categoryService.deactivateCategory(activeCategory.getId(), user1.getId());
        entityManager.flush();
        entityManager.clear();

        // 3. Listing returns empty (unavailable for selection)
        List<SubcategoryResponseDTO> subsAfterDeactivation = subcategoryService.listSubcategories(activeCategory.getId(), user1.getId());
        assertThat(subsAfterDeactivation).isEmpty();

        // 4. Subcategory active flag remains true in database
        Subcategory subInDb = subcategoryRepository.findById(activeSub.getId()).orElseThrow();
        assertThat(subInDb.getActive()).isTrue();
    }

    @Test
    @DisplayName("4.1 Inactive parent category: Creating a new subcategory under an inactive category must remain blocked")
    void shouldBlockSubcategoryCreationWhenParentCategoryIsInactive() {
        Category inactiveCategory = categoryRepository.save(Category.builder()
                .user(user1)
                .name("Previously Deactivated Category")
                .type(CategoryType.EXPENSE)
                .active(false)
                .build());
        entityManager.flush();

        assertThatThrownBy(() -> subcategoryService.createSubcategory(
                inactiveCategory.getId(),
                new SubcategoryRequestDTO("Invalid Subcategory"),
                user1.getId()
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Não é permitido adicionar subcategorias a uma categoria desativada.");
    }

    // ==========================================
    // 5. PREVENTIVE UNIQUENESS (SERVICES)
    // ==========================================

    @Test
    @DisplayName("5. Service preventive validation: Case-insensitive uniqueness even for inactive records")
    void shouldEnforceCaseInsensitiveUniquenessEvenForDeactivatedRecordsViaService() {
        categoryService.createCategory(new CategoryRequestDTO("Fixed Costs", CategoryType.EXPENSE), user1);
        entityManager.flush();

        // Case-insensitive duplicate attempt while active
        assertThatThrownBy(() -> categoryService.createCategory(new CategoryRequestDTO("  fixed costs  ", CategoryType.EXPENSE), user1))
                .isInstanceOf(CategoryAlreadyExistsException.class);

        // Deactivate category
        Category created = categoryRepository.findAll().stream()
                .filter(c -> user1.getId().equals(c.getUser() != null ? c.getUser().getId() : null))
                .filter(c -> "Fixed Costs".equalsIgnoreCase(c.getName()))
                .findFirst().orElseThrow();

        categoryService.deactivateCategory(created.getId(), user1.getId());
        entityManager.flush();

        // Even while inactive, preventive uniqueness must prevent reusing the same name and type
        assertThatThrownBy(() -> categoryService.createCategory(new CategoryRequestDTO("fixed costs", CategoryType.EXPENSE), user1))
                .isInstanceOf(CategoryAlreadyExistsException.class);
    }

    // ==========================================
    // 6. PERSISTED LOGICAL DEACTIVATION
    // ==========================================

    @Test
    @DisplayName("6. Persisted logical deactivation: Record stays in database with active = false without physical deletion")
    void shouldPersistLogicalDeactivationWithoutPhysicalDeletion() {
        CategoryResponseDTO created = categoryService.createCategory(
                new CategoryRequestDTO("Temporary Category", CategoryType.EXPENSE), user1
        );
        Long id = created.id();
        entityManager.flush();

        categoryService.deactivateCategory(id, user1.getId());
        entityManager.flush();
        entityManager.clear();

        Category categoryInDb = categoryRepository.findById(id).orElseThrow();
        assertThat(categoryInDb.getActive()).isFalse();
    }

    // ==========================================
    // 7. SERVICE AUTHORIZATION (ISOLATION AND GLOBAL PROTECTION)
    // ==========================================

    @Test
    @DisplayName("7. Service authorization: Should validate user isolation and global resource protection directly in services")
    void shouldValidateServiceAuthorizationBetweenUsersAndGlobalProtection() {
        Category global = categoryRepository.findAll().stream()
                .filter(Category::isGlobal)
                .findFirst().orElseThrow();

        assertThatThrownBy(() -> categoryService.updateCategory(global.getId(), new CategoryRequestDTO("Attempt", CategoryType.EXPENSE), user1.getId()))
                .isInstanceOf(GlobalCategoryModificationException.class);

        assertThatThrownBy(() -> categoryService.deactivateCategory(global.getId(), user1.getId()))
                .isInstanceOf(GlobalCategoryModificationException.class);

        assertThatThrownBy(() -> subcategoryService.createSubcategory(global.getId(), new SubcategoryRequestDTO("Sub"), user1.getId()))
                .isInstanceOf(GlobalCategoryModificationException.class);

        CategoryResponseDTO user2Category = categoryService.createCategory(
                new CategoryRequestDTO("User 2 Secrets", CategoryType.EXPENSE), user2
        );

        assertThatThrownBy(() -> categoryService.findById(user2Category.id(), user1.getId()))
                .isInstanceOf(CategoryNotFoundException.class);

        assertThatThrownBy(() -> categoryService.updateCategory(user2Category.id(), new CategoryRequestDTO("Intrusion", CategoryType.EXPENSE), user1.getId()))
                .isInstanceOf(CategoryNotFoundException.class);

        assertThatThrownBy(() -> categoryService.deactivateCategory(user2Category.id(), user1.getId()))
                .isInstanceOf(CategoryNotFoundException.class);

        assertThatThrownBy(() -> subcategoryService.createSubcategory(user2Category.id(), new SubcategoryRequestDTO("Intruder Sub"), user1.getId()))
                .isInstanceOf(CategoryNotFoundException.class);
    }

    // ==========================================
    // 8. HTTP INTEGRATION TESTS WITH REAL SECURITY (MOCKMVC + JWT + TWO USERS)
    // ==========================================

    @Test
    @DisplayName("8.1 Real HTTP Security: Unauthenticated requests must return 401 Unauthorized")
    void shouldEnforceHttpAuthenticationOnCategoryAndSubcategoryEndpoints() throws Exception {
        mockMvc.perform(get("/api/v1/categories")
                        .contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/categories/1")
                        .contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/categories")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CategoryRequestDTO("Anonymous", CategoryType.EXPENSE))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(put("/api/v1/categories/1")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CategoryRequestDTO("Anonymous", CategoryType.EXPENSE))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(delete("/api/v1/categories/1")
                        .contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/categories/1/subcategories")
                        .contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/categories/1/subcategories")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubcategoryRequestDTO("Anonymous"))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(put("/api/v1/subcategories/1")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubcategoryRequestDTO("Anonymous"))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(delete("/api/v1/subcategories/1")
                        .contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("8.2 Real HTTP Security: Authorized user can access and manage own resources via JWT")
    void shouldAllowAuthorizedUserToAccessAndManageOwnResourcesViaHttp() throws Exception {
        // 1. User 1 creates private category: POST /api/v1/categories
        String payloadCat = objectMapper.writeValueAsString(new CategoryRequestDTO("Monthly Rent", CategoryType.EXPENSE));

        String responseCat = mockMvc.perform(post("/api/v1/categories")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payloadCat))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.containsString("/api/v1/categories/")))
                .andExpect(jsonPath("$.name").value("Monthly Rent"))
                .andExpect(jsonPath("$.type").value("EXPENSE"))
                .andExpect(jsonPath("$.global").value(false))
                .andReturn().getResponse().getContentAsString();

        CategoryResponseDTO createdCat = objectMapper.readValue(responseCat, CategoryResponseDTO.class);
        Long catId = createdCat.id();

        // 2. User 1 lists categories: GET /api/v1/categories
        mockMvc.perform(get("/api/v1/categories")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name == 'Monthly Rent')]").exists())
                .andExpect(jsonPath("$[?(@.name == 'Moradia')]").doesNotExist());

        // 3. User 1 gets details of own category: GET /api/v1/categories/{id}
        mockMvc.perform(get("/api/v1/categories/" + catId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(catId))
                .andExpect(jsonPath("$.name").value("Monthly Rent"));

        // 4. User 1 creates subcategory under parent category: POST /api/v1/categories/{id}/subcategories
        String payloadSub = objectMapper.writeValueAsString(new SubcategoryRequestDTO("HOA Fee"));

        String responseSub = mockMvc.perform(post("/api/v1/categories/" + catId + "/subcategories")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payloadSub))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.containsString("/api/v1/subcategories/")))
                .andExpect(jsonPath("$.name").value("HOA Fee"))
                .andExpect(jsonPath("$.categoryId").value(catId))
                .andReturn().getResponse().getContentAsString();

        SubcategoryResponseDTO createdSub = objectMapper.readValue(responseSub, SubcategoryResponseDTO.class);
        Long subId = createdSub.id();

        // 5. User 1 lists subcategories of parent category: GET /api/v1/categories/{id}/subcategories
        mockMvc.perform(get("/api/v1/categories/" + catId + "/subcategories")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(subId))
                .andExpect(jsonPath("$[0].name").value("HOA Fee"));

        // 6. User 1 updates subcategory: PUT /api/v1/subcategories/{id}
        String payloadSubUpdate = objectMapper.writeValueAsString(new SubcategoryRequestDTO("HOA Fee and Property Tax"));
        mockMvc.perform(put("/api/v1/subcategories/" + subId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payloadSubUpdate))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(subId))
                .andExpect(jsonPath("$.name").value("HOA Fee and Property Tax"));

        // 7. User 1 deactivates subcategory: DELETE /api/v1/subcategories/{id}
        mockMvc.perform(delete("/api/v1/subcategories/" + subId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isNoContent());

        // 8. User 1 deactivates category: DELETE /api/v1/categories/{id}
        mockMvc.perform(delete("/api/v1/categories/" + catId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("8.3 Real HTTP Security: Accessing or modifying another user's private resources returns 404")
    void shouldBlockAccessAndModificationOfOtherUserPrivateResourcesViaHttp() throws Exception {
        Category user2Category = categoryRepository.save(Category.builder()
                .user(user2)
                .name("Exclusive Private User 2")
                .type(CategoryType.EXPENSE)
                .active(true)
                .build());

        Subcategory user2Sub = subcategoryRepository.save(Subcategory.builder()
                .category(user2Category)
                .name("Sub User 2")
                .active(true)
                .build());
        entityManager.flush();

        Long user2CatId = user2Category.getId();
        Long user2SubId = user2Sub.getId();

        mockMvc.perform(get("/api/v1/categories/" + user2CatId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/api/v1/categories/" + user2CatId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CategoryRequestDTO("Intrusion", CategoryType.EXPENSE))))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/categories/" + user2CatId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/categories/" + user2CatId + "/subcategories")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/categories/" + user2CatId + "/subcategories")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubcategoryRequestDTO("Intruder Sub"))))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/api/v1/subcategories/" + user2SubId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubcategoryRequestDTO("Modified Sub"))))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/subcategories/" + user2SubId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("8.4 Real HTTP Security: Modifying or creating subcategories under global categories returns 403")
    void shouldBlockModificationOfGlobalCategoriesViaHttp() throws Exception {
        Category global = categoryRepository.findAll().stream()
                .filter(Category::isGlobal)
                .findFirst().orElseThrow();

        Long globalId = global.getId();

        mockMvc.perform(put("/api/v1/categories/" + globalId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CategoryRequestDTO("Modified Global", CategoryType.EXPENSE))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Categorias do sistema são somente-leitura e não podem ser alteradas."));

        mockMvc.perform(delete("/api/v1/categories/" + globalId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Categorias do sistema são somente-leitura e não podem ser desativadas."));

        mockMvc.perform(post("/api/v1/categories/" + globalId + "/subcategories")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubcategoryRequestDTO("Sub under Global"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Não é permitido criar subcategorias em categorias do sistema."));
    }

    @Test
    @DisplayName("8.5 Real HTTP Security: PUT and DELETE on a global subcategory test fixture must return 403")
    void shouldBlockModificationAndDeactivationOfGlobalSubcategoryViaHttp() throws Exception {
        Category global = categoryRepository.findAll().stream()
                .filter(Category::isGlobal)
                .findFirst().orElseThrow();

        Subcategory globalSubcategoryFixture = subcategoryRepository.save(Subcategory.builder()
                .category(global)
                .name("Test-Only Global Subcategory")
                .active(true)
                .build());
        entityManager.flush();

        Long globalSubId = globalSubcategoryFixture.getId();

        mockMvc.perform(put("/api/v1/subcategories/" + globalSubId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubcategoryRequestDTO("Global Update Attempt"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Não é permitido alterar subcategorias de categorias do sistema."));

        mockMvc.perform(delete("/api/v1/subcategories/" + globalSubId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Não é permitido desativar subcategorias de categorias do sistema."));
    }
}
