package com.nexofinance.backend.domain.budget.controller;

import com.nexofinance.backend.common.exception.GlobalExceptionHandler;
import com.nexofinance.backend.domain.budget.AlertStatus;
import com.nexofinance.backend.domain.budget.BudgetService;
import com.nexofinance.backend.domain.budget.dto.AlertResponseDTO;
import com.nexofinance.backend.domain.budget.dto.BudgetDetailResponseDTO;
import com.nexofinance.backend.domain.budget.dto.BudgetRequestDTO;
import com.nexofinance.backend.domain.budget.dto.BudgetResponseDTO;
import com.nexofinance.backend.domain.budget.dto.BudgetUpdateRequestDTO;
import com.nexofinance.backend.domain.budget.dto.MonthlyPlanningSummaryResponseDTO;
import com.nexofinance.backend.domain.budget.exception.AlertNotFoundException;
import com.nexofinance.backend.domain.budget.exception.BudgetAlreadyExistsException;
import com.nexofinance.backend.domain.budget.exception.BudgetNotFoundException;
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
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class BudgetControllerTest {

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock
    private BudgetService budgetService;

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

        BudgetController controller = new BudgetController(budgetService, org.mockito.Mockito.mock(com.nexofinance.backend.domain.transaction.RecurringTransactionService.class), userRepository);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(authPrincipalResolver)
                .build();
    }

    @Test
    @DisplayName("GET /api/v1/budgets?month=YYYY-MM lists monthly budgets with consumption and alerts")
    void shouldListBudgetsByMonth() throws Exception {
        when(budgetService.listBudgets(1L, "2026-12")).thenReturn(List.of(detailResponse(15L, AlertStatus.WARNING)));

        mockMvc.perform(get("/api/v1/budgets")
                        .contextPath("/api/v1")
                        .param("month", "2026-12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].budget.id").value(15L))
                .andExpect(jsonPath("$[0].alertStatus").value("WARNING"))
                .andExpect(jsonPath("$[0].spentAmount").value(800.00));
    }

    @Test
    @DisplayName("GET /api/v1/budgets/summary?month=YYYY-MM returns consolidated monthly planning summary")
    void shouldReturnMonthlySummary() throws Exception {
        MonthlyPlanningSummaryResponseDTO summary = new MonthlyPlanningSummaryResponseDTO(
                "2026-12",
                new BigDecimal("5000.00"),
                new BigDecimal("800.00"),
                new BigDecimal("4200.00"),
                new BigDecimal("1000.00"),
                new BigDecimal("800.00"),
                new BigDecimal("200.00"),
                1,
                1,
                List.of(detailResponse(15L, AlertStatus.WARNING))
        );
        when(budgetService.getMonthlySummary(1L, "2026-12")).thenReturn(summary);

        mockMvc.perform(get("/api/v1/budgets/summary")
                        .contextPath("/api/v1")
                        .param("month", "2026-12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planningMonth").value("2026-12"))
                .andExpect(jsonPath("$.totalIncome").value(5000.00))
                .andExpect(jsonPath("$.totalBudgetCommitted").value(800.00))
                .andExpect(jsonPath("$.totalBudgetRemaining").value(200.00))
                .andExpect(jsonPath("$.activeAlertCount").value(1));
    }

    @Test
    @DisplayName("GET /api/v1/budgets/{id} returns 200 OK or 404 Not Found")
    void shouldFindBudgetByIdOrReturnNotFound() throws Exception {
        when(budgetService.findById(15L, 1L)).thenReturn(detailResponse(15L, AlertStatus.NORMAL));
        when(budgetService.findById(99L, 1L)).thenThrow(new BudgetNotFoundException(99L));

        mockMvc.perform(get("/api/v1/budgets/15").contextPath("/api/v1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.budget.id").value(15L));

        mockMvc.perform(get("/api/v1/budgets/99").contextPath("/api/v1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @DisplayName("POST /api/v1/budgets creates a budget and returns 201 Created with Location header")
    void shouldCreateBudget() throws Exception {
        BudgetRequestDTO request = new BudgetRequestDTO(10L, "2026-12", new BigDecimal("1000.00"), new BigDecimal("80.00"));
        when(budgetService.createBudget(any(BudgetRequestDTO.class), eq(currentUser)))
                .thenReturn(detailResponse(25L, AlertStatus.NORMAL));

        mockMvc.perform(post("/api/v1/budgets")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/v1/budgets/25"))
                .andExpect(jsonPath("$.budget.id").value(25L))
                .andExpect(jsonPath("$.budget.referenceMonth").value("2026-12"));
    }

    @Test
    @DisplayName("POST /api/v1/budgets returns 409 Conflict when budget already exists")
    void shouldReturnConflictWhenBudgetAlreadyExists() throws Exception {
        BudgetRequestDTO request = new BudgetRequestDTO(10L, "2026-12", new BigDecimal("1000.00"), null);
        when(budgetService.createBudget(any(BudgetRequestDTO.class), eq(currentUser)))
                .thenThrow(new BudgetAlreadyExistsException("Alimentação", "2026-12"));

        mockMvc.perform(post("/api/v1/budgets")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"));
    }

    @Test
    @DisplayName("POST /api/v1/budgets returns 400 Bad Request for invalid month, limit, or alertPercentage")
    void shouldValidateBudgetRequestPayload() throws Exception {
        BudgetRequestDTO invalidRequest = new BudgetRequestDTO(
                10L, "2026-13", BigDecimal.ZERO, new BigDecimal("120.00")
        );

        mockMvc.perform(post("/api/v1/budgets")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidRequest)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.validationErrors").isArray());
    }

    @Test
    @DisplayName("PUT /api/v1/budgets/{id} updates budget limit and alert percentage")
    void shouldUpdateBudget() throws Exception {
        BudgetUpdateRequestDTO request = new BudgetUpdateRequestDTO(new BigDecimal("1200.00"), new BigDecimal("75.00"));
        when(budgetService.updateBudget(eq(25L), any(BudgetUpdateRequestDTO.class), eq(1L)))
                .thenReturn(detailResponse(25L, AlertStatus.NORMAL));

        mockMvc.perform(put("/api/v1/budgets/25")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.budget.id").value(25L));
    }

    @Test
    @DisplayName("GET /api/v1/budgets?month=invalid returns 400 Bad Request")
    void shouldReturnBadRequestWhenListBudgetsMonthIsInvalid() throws Exception {
        when(budgetService.listBudgets(1L, "2026-99"))
                .thenThrow(new IllegalArgumentException("O mês de planejamento deve estar no formato YYYY-MM"));

        mockMvc.perform(get("/api/v1/budgets")
                        .contextPath("/api/v1")
                        .param("month", "2026-99"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    @DisplayName("GET /api/v1/budgets/alerts and PATCH /api/v1/budgets/alerts/{id}/read work and return 404 when missing")
    void shouldListAndMarkAlertsAsRead() throws Exception {
        AlertResponseDTO alertDTO = alertResponse(30L, true);
        when(budgetService.listAlerts(1L, "2026-12", false)).thenReturn(List.of(alertDTO));
        when(budgetService.listAlerts(1L, null, true)).thenReturn(List.of(alertDTO));
        when(budgetService.markAlertAsRead(30L, 1L)).thenReturn(alertDTO);
        when(budgetService.markAlertAsRead(999L, 1L)).thenThrow(new AlertNotFoundException(999L));

        mockMvc.perform(get("/api/v1/budgets/alerts")
                        .contextPath("/api/v1")
                        .param("month", "2026-12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(30L));

        mockMvc.perform(get("/api/v1/budgets/alerts")
                        .contextPath("/api/v1")
                        .param("includeNormal", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(30L));

        mockMvc.perform(patch("/api/v1/budgets/alerts/30/read").contextPath("/api/v1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true));

        mockMvc.perform(patch("/api/v1/budgets/alerts/999/read").contextPath("/api/v1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    private BudgetDetailResponseDTO detailResponse(Long id, AlertStatus status) {
        LocalDateTime now = LocalDateTime.now();
        BudgetResponseDTO budget = new BudgetResponseDTO(
                id,
                1L,
                10L,
                "Alimentação",
                "2026-12",
                new BigDecimal("1000.00"),
                new BigDecimal("80.00"),
                false,
                now,
                now
        );
        return new BudgetDetailResponseDTO(
                budget,
                new BigDecimal("800.00"),
                new BigDecimal("200.00"),
                new BigDecimal("80.00"),
                status,
                alertResponse(30L, false)
        );
    }

    private AlertResponseDTO alertResponse(Long id, boolean read) {
        LocalDateTime now = LocalDateTime.now();
        return new AlertResponseDTO(
                id,
                1L,
                10L,
                "Alimentação",
                "2026-12",
                AlertStatus.WARNING,
                new BigDecimal("800.00"),
                new BigDecimal("80.00"),
                now,
                read,
                now,
                now
        );
    }
}
