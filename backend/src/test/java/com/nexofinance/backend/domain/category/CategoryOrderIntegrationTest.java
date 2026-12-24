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
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Ordem das categorias e subcategorias escolhida arrastando (#160). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CategoryOrderIntegrationTest {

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

    private String token1;
    private String token2;
    private Category casa;
    private Category lazer;
    private Category pets;
    private Category other;
    private Subcategory aluguel;
    private Subcategory luz;
    private Subcategory cinema;

    @BeforeEach
    void setUp() {
        User user1 = createUser("order1");
        User user2 = createUser("order2");
        token1 = "Bearer " + tokenService.generateToken(user1);
        token2 = "Bearer " + tokenService.generateToken(user2);
        casa = save(user1, "Casa");
        lazer = save(user1, "Lazer");
        pets = save(user1, "Pets");
        other = save(user2, "Outra pessoa");
        aluguel = subcategoryRepository.save(Subcategory.builder().category(casa).name("Aluguel").active(true).build());
        luz = subcategoryRepository.save(Subcategory.builder().category(casa).name("Luz").active(true).build());
        cinema = subcategoryRepository.save(Subcategory.builder().category(lazer).name("Cinema").active(true).build());
        entityManager.flush();
    }

    @Test
    @DisplayName("Categorias seguem a ordem escolhida; as sem ordem vão para o fim, por nome")
    void shouldReorderCategories() throws Exception {
        mockMvc.perform(order("/api/v1/categories/order", token1, pets.getId(), casa.getId()))
                .andExpect(status().isNoContent());
        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(get("/api/v1/categories").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Pets"))
                .andExpect(jsonPath("$[0].sortPosition").value(0))
                .andExpect(jsonPath("$[1].name").value("Casa"))
                .andExpect(jsonPath("$[2].name").value("Lazer"));

        // Categoria de outra pessoa ou do sistema: como se não existisse
        mockMvc.perform(order("/api/v1/categories/order", token1, other.getId(), casa.getId()))
                .andExpect(status().isNotFound());
        mockMvc.perform(order("/api/v1/categories/order", token1, casa.getId(), casa.getId()))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Subcategorias só se reordenam dentro da própria categoria")
    void shouldReorderSubcategoriesWithinTheirCategory() throws Exception {
        String url = "/api/v1/categories/" + casa.getId() + "/subcategories/order";
        mockMvc.perform(order(url, token1, luz.getId(), aluguel.getId()))
                .andExpect(status().isNoContent());
        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(get("/api/v1/categories/" + casa.getId() + "/subcategories").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$[0].name").value("Luz"))
                .andExpect(jsonPath("$[1].name").value("Aluguel"));

        mockMvc.perform(order(url, token1, cinema.getId(), luz.getId()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(order(url, token2, luz.getId(), aluguel.getId()))
                .andExpect(status().isNotFound());
    }

    private RequestBuilder order(String url, String token, Long... ids) {
        String body = "{\"ids\":[" + List.of(ids).stream().map(String::valueOf).collect(Collectors.joining(",")) + "]}";
        return put(url).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private Category save(User user, String name) {
        return categoryRepository.save(Category.builder().user(user).name(name).type(CategoryType.EXPENSE).active(true).build());
    }

    private User createUser(String prefix) {
        return userRepository.save(User.builder()
                .name("Usuário " + prefix)
                .email(prefix + "." + System.nanoTime() + "@category-order-test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());
    }
}
