package com.nexofinance.backend.config.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "app.cors.allowed-origin-patterns=http://localhost:*,http://127.0.0.1:*")
class SecurityCorsTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("Deve permitir preflight CORS de qualquer porta em localhost")
    void shouldAllowCorsPreflightFromAnyLocalhostPort() throws Exception {
        mockMvc.perform(options("/api/v1/auth/login")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.ORIGIN, "http://localhost:4201")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Content-Type"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:4201"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"));
    }

    @Test
    @DisplayName("Deve permitir preflight CORS de qualquer porta em 127.0.0.1")
    void shouldAllowCorsPreflightFromLoopbackIp() throws Exception {
        mockMvc.perform(options("/api/v1/auth/login")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.ORIGIN, "http://127.0.0.1:4201")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://127.0.0.1:4201"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"));
    }

    @Test
    @DisplayName("Deve rejeitar preflight CORS de origem externa não autorizada")
    void shouldRejectCorsPreflightFromUnauthorizedOrigin() throws Exception {
        mockMvc.perform(options("/api/v1/auth/login")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.ORIGIN, "https://evil.example.com")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }
}
