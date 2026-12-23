package com.nexofinance.backend.domain.user;

import com.nexofinance.backend.domain.auth.TokenService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Tela de perfil (Issue #136): cada um vê e muda só os próprios dados. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProfileIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TokenService tokenService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JdbcTemplate jdbc;

    private User local;
    private User google;
    private String localToken;
    private String googleToken;

    @BeforeEach
    void setUp() {
        local = userRepository.saveAndFlush(User.builder().name("Ana Local").email("ana." + System.nanoTime() + "@profile-test.com")
                .passwordHash(passwordEncoder.encode("Atual@123")).authProvider(AuthProvider.LOCAL).role(Role.ROLE_USER).active(true).build());
        google = userRepository.saveAndFlush(User.builder().name("Bia Google").email("bia." + System.nanoTime() + "@profile-test.com")
                .passwordHash(null).authProvider(AuthProvider.GOOGLE).role(Role.ROLE_USER).active(true).build());
        localToken = "Bearer " + tokenService.generateToken(local);
        googleToken = "Bearer " + tokenService.generateToken(google);
    }

    @AfterEach
    void cleanUp() {
        for (User user : List.of(local, google)) {
            jdbc.update("DELETE FROM categories WHERE user_id = ?", user.getId());
            jdbc.update("DELETE FROM users WHERE id = ?", user.getId());
        }
    }

    @Test
    @DisplayName("Vê o próprio perfil e muda só o nome; o e-mail fica igual")
    void readAndRename() throws Exception {
        mockMvc.perform(get("/api/v1/users/me").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, localToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Ana Local"))
                .andExpect(jsonPath("$.email").value(local.getEmail()))
                .andExpect(jsonPath("$.authProvider").value("LOCAL"))
                .andExpect(jsonPath("$.hasPassword").value(true))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        mockMvc.perform(json(put("/api/v1/users/me"), localToken, "{\"name\":\"  Ana Souza \",\"email\":\"outro@x.com\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Ana Souza"))
                .andExpect(jsonPath("$.email").value(local.getEmail()));
        assertThat(userRepository.findById(local.getId()).orElseThrow().getEmail()).isEqualTo(local.getEmail());
        assertThat(userRepository.findById(google.getId()).orElseThrow().getName()).isEqualTo("Bia Google");

        mockMvc.perform(json(put("/api/v1/users/me"), localToken, "{\"name\":\"A\"}")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/users/me").contextPath("/api/v1")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Troca a senha com a atual certa e o login passa a usar a nova")
    void changePassword() throws Exception {
        mockMvc.perform(json(put("/api/v1/users/me/password"), localToken, "{\"currentPassword\":\"Errada@123\",\"newPassword\":\"Nova@1234\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("A senha atual está incorreta."));
        mockMvc.perform(json(put("/api/v1/users/me/password"), localToken, "{\"currentPassword\":\"Atual@123\",\"newPassword\":\"fraca\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(json(put("/api/v1/users/me/password"), localToken, "{\"currentPassword\":\"Atual@123\",\"newPassword\":\"Nova@1234\"}"))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/v1/auth/login").contextPath("/api/v1").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + local.getEmail() + "\",\"password\":\"Atual@123\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/auth/login").contextPath("/api/v1").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + local.getEmail() + "\",\"password\":\"Nova@1234\"}"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Quem só entrou com o Google cria uma senha e passa a entrar também com ela")
    void googleUserCreatesPassword() throws Exception {
        mockMvc.perform(get("/api/v1/users/me").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, googleToken))
                .andExpect(jsonPath("$.hasPassword").value(false))
                .andExpect(jsonPath("$.authProvider").value("GOOGLE"));
        mockMvc.perform(json(put("/api/v1/users/me/password"), googleToken, "{\"newPassword\":\"Nova@1234\"}"))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/auth/login").contextPath("/api/v1").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + google.getEmail() + "\",\"password\":\"Nova@1234\"}"))
                .andExpect(status().isOk());
        assertThat(passwordEncoder.matches("Atual@123", userRepository.findById(local.getId()).orElseThrow().getPasswordHash())).isTrue();
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, String token, String body) {
        return builder.contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token).contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
