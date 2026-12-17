package com.nexofinance.backend.domain.onboarding.controller;

import com.nexofinance.backend.common.exception.GlobalExceptionHandler;
import com.nexofinance.backend.domain.budget.exception.BudgetAlreadyExistsException;
import com.nexofinance.backend.domain.onboarding.OnboardingService;
import com.nexofinance.backend.domain.onboarding.dto.OnboardingRequestDTO;
import com.nexofinance.backend.domain.onboarding.dto.OnboardingStatusResponseDTO;
import com.nexofinance.backend.domain.onboarding.dto.OnboardingSummaryResponseDTO;
import com.nexofinance.backend.domain.user.Role;
import com.nexofinance.backend.domain.user.User;
import com.nexofinance.backend.domain.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import java.math.BigDecimal;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class OnboardingControllerTest {

    private MockMvc mockMvc;

    @Mock
    private OnboardingService onboardingService;

    @Mock
    private UserRepository userRepository;

    private User currentUser;

    @BeforeEach
    void setUp() {
        currentUser = User.builder()
                .id(1L)
                .name("Usuário")
                .email("usuario@test.com")
                .role(Role.ROLE_USER)
                .active(true)
                .build();

        HandlerMethodArgumentResolver authPrincipalResolver = new HandlerMethodArgumentResolver() {
            @Override
            public boolean supportsParameter(MethodParameter parameter) {
                return parameter.hasParameterAnnotation(AuthenticationPrincipal.class)
                        && UserDetails.class.isAssignableFrom(parameter.getParameterType());
            }

            @Override
            public Object resolveArgument(
                    MethodParameter parameter,
                    ModelAndViewContainer mavContainer,
                    NativeWebRequest webRequest,
                    WebDataBinderFactory binderFactory
            ) {
                return currentUser;
            }
        };

        mockMvc = MockMvcBuilders.standaloneSetup(new OnboardingController(onboardingService, userRepository))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(authPrincipalResolver)
                .build();
    }

    @Test
    @DisplayName("GET /onboarding/status returns the authenticated user's status")
    void shouldReturnStatus() throws Exception {
        when(onboardingService.checkStatus(1L)).thenReturn(new OnboardingStatusResponseDTO(false, 1L));

        mockMvc.perform(get("/api/v1/onboarding/status").contextPath("/api/v1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onboardingCompleted").value(false))
                .andExpect(jsonPath("$.userId").value(1L));
    }

    @Test
    @DisplayName("POST /onboarding submits the configuration and returns the summary")
    void shouldSubmitOnboarding() throws Exception {
        when(onboardingService.processOnboarding(eq(currentUser), any(OnboardingRequestDTO.class)))
                .thenReturn(summary(true));

        mockMvc.perform(post("/api/v1/onboarding")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"monthlyIncome": 5000.00, "hasExtraIncome": false,
                                 "fixedExpenses": [{"description": "Aluguel", "amount": 1500.00}],
                                 "limits": [{"categoryId": 3, "limitAmount": 800.00}],
                                 "accounts": [{"name": "Nubank", "type": "CHECKING"}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onboardingCompleted").value(true))
                .andExpect(jsonPath("$.estimatedFreeBalance").value(3500.00));
    }

    @Test
    @DisplayName("POST /onboarding rejects invalid nested items with 400 without calling the service")
    void shouldRejectInvalidRequest() throws Exception {
        mockMvc.perform(post("/api/v1/onboarding")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"monthlyIncome": -1,
                                 "fixedExpenses": [{"description": "", "amount": 0}],
                                 "limits": [{"limitAmount": 10}],
                                 "accounts": [{"name": "Conta"}]}
                                """))
                .andExpect(status().isBadRequest());

        verify(onboardingService, never()).processOnboarding(any(), any());
    }

    @Test
    @DisplayName("POST /onboarding requires monthlyIncome")
    void shouldRequireMonthlyIncome() throws Exception {
        mockMvc.perform(post("/api/v1/onboarding")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /onboarding maps an existing ceiling in the planning month to 409")
    void shouldMapBudgetConflictTo409() throws Exception {
        when(onboardingService.processOnboarding(eq(currentUser), any(OnboardingRequestDTO.class)))
                .thenThrow(new BudgetAlreadyExistsException("Alimentação", "2026-12"));

        mockMvc.perform(post("/api/v1/onboarding")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"monthlyIncome\": 5000}"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("GET /onboarding/summary returns the consolidated configuration")
    void shouldReturnSummary() throws Exception {
        when(onboardingService.getSummary(1L)).thenReturn(summary(true));

        mockMvc.perform(get("/api/v1/onboarding/summary").contextPath("/api/v1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planningMonth").value("2026-12"))
                .andExpect(jsonPath("$.totalIncome").value(5000.00));
    }

    private OnboardingSummaryResponseDTO summary(boolean completed) {
        return new OnboardingSummaryResponseDTO(
                1L, completed, "2026-12",
                new BigDecimal("5000.00"), new BigDecimal("0.00"), new BigDecimal("5000.00"), new BigDecimal("80.00"),
                List.of(), new BigDecimal("1500.00"), new BigDecimal("3500.00"),
                List.of(), new BigDecimal("0.00"), List.of()
        );
    }
}
