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
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CategorySuggestionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TokenService tokenService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private EntityManager entityManager;

    private String token1;
    private String token2;
    private Category food;

    @BeforeEach
    void setUp() {
        token1 = "Bearer " + tokenService.generateToken(createUser("sug1"));
        token2 = "Bearer " + tokenService.generateToken(createUser("sug2"));
        food = categoryRepository.findActiveGlobalByType(CategoryType.EXPENSE).stream()
                .filter(c -> c.getName().equals("Alimentação"))
                .findFirst()
                .orElseThrow();
    }

    @Test
    @DisplayName("Usuário novo não tem categorias; as do sistema aparecem como sugestões")
    void newUserSeesOnlySuggestions() throws Exception {
        mockMvc.perform(get("/api/v1/categories").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(get("/api/v1/categories/suggestions").param("type", "EXPENSE").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name", hasItem("Alimentação")))
                .andExpect(jsonPath("$[0].global").value(true));
    }

    @Test
    @DisplayName("Usar sugestão cria categoria própria que aceita subcategoria; a sugestão some e volta ao excluir de vez")
    void usingSuggestionCreatesOwnCategory() throws Exception {
        String body = mockMvc.perform(post("/api/v1/categories/suggestions/" + food.getId()).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Alimentação"))
                .andExpect(jsonPath("$.global").value(false))
                .andReturn().getResponse().getContentAsString();
        long ownId = Long.parseLong(body.replaceAll(".*\"id\":(\\d+).*", "$1"));

        // Usar de novo devolve a mesma
        mockMvc.perform(post("/api/v1/categories/suggestions/" + food.getId()).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ownId));

        mockMvc.perform(post("/api/v1/categories/" + ownId + "/subcategories").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Restaurante\"}"))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/categories").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$[*].name", hasItem("Alimentação")));
        mockMvc.perform(get("/api/v1/categories/suggestions").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$[*].name", not(hasItem("Alimentação"))));

        // O outro usuário continua vendo a sugestão
        mockMvc.perform(get("/api/v1/categories/suggestions").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token2))
                .andExpect(jsonPath("$[*].name", hasItem("Alimentação")));

        // Excluir de vez (nunca usada) faz a sugestão voltar
        mockMvc.perform(delete("/api/v1/categories/" + ownId + "/permanent").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isNoContent());
        entityManager.flush();
        mockMvc.perform(get("/api/v1/categories/suggestions").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$[*].name", hasItem("Alimentação")));
    }

    @Test
    @DisplayName("Criar à mão com o mesmo nome esconde a sugestão; arquivar não a traz de volta")
    void manualCategoryHidesSuggestion() throws Exception {
        String body = mockMvc.perform(post("/api/v1/categories").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"alimentacao\",\"type\":\"EXPENSE\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long ownId = Long.parseLong(body.replaceAll(".*\"id\":(\\d+).*", "$1"));

        mockMvc.perform(get("/api/v1/categories/suggestions").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$[*].name", not(hasItem("Alimentação"))));

        mockMvc.perform(delete("/api/v1/categories/" + ownId).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/categories/suggestions").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$[*].name", not(hasItem("Alimentação"))));

        // Com a própria arquivada, usar a sugestão pede para restaurar
        mockMvc.perform(post("/api/v1/categories/suggestions/" + food.getId()).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Sugestões exigem login e só aceitam categorias do sistema")
    void suggestionsRequireAuthAndSystemCategory() throws Exception {
        mockMvc.perform(get("/api/v1/categories/suggestions").contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());

        String body = mockMvc.perform(post("/api/v1/categories").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token2)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Pets\",\"type\":\"EXPENSE\"}"))
                .andReturn().getResponse().getContentAsString();
        long otherId = Long.parseLong(body.replaceAll(".*\"id\":(\\d+).*", "$1"));
        mockMvc.perform(post("/api/v1/categories/suggestions/" + otherId).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isNotFound());
    }

    private User createUser(String prefix) {
        return userRepository.save(User.builder()
                .name("Usuário " + prefix)
                .email(prefix + "." + System.nanoTime() + "@suggestion-test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());
    }
}
