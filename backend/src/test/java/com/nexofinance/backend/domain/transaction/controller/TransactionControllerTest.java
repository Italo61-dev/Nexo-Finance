package com.nexofinance.backend.domain.transaction.controller;

import com.nexofinance.backend.common.exception.GlobalExceptionHandler;
import com.nexofinance.backend.domain.account.PaymentMethod;
import com.nexofinance.backend.domain.transaction.TransactionService;
import com.nexofinance.backend.domain.transaction.TransactionStatus;
import com.nexofinance.backend.domain.transaction.TransactionType;
import com.nexofinance.backend.domain.transaction.dto.TransactionFilterRequestDTO;
import com.nexofinance.backend.domain.transaction.dto.TransactionRequestDTO;
import com.nexofinance.backend.domain.transaction.dto.TransactionResponseDTO;
import com.nexofinance.backend.domain.transaction.exception.TransactionNotFoundException;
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
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class TransactionControllerTest {

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock
    private TransactionService transactionService;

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

        TransactionController controller = new TransactionController(transactionService, org.mockito.Mockito.mock(com.nexofinance.backend.domain.transaction.RecurringTransactionService.class), userRepository);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(authPrincipalResolver, new PageableHandlerMethodArgumentResolver())
                .build();
    }

    @Test
    @DisplayName("GET /api/v1/transactions lists filtered paginated transactions")
    void shouldListTransactions() throws Exception {
        when(transactionService.listTransactions(eq(1L), any(TransactionFilterRequestDTO.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(response(10L)), PageRequest.of(0, 10), 1));

        mockMvc.perform(get("/api/v1/transactions")
                        .contextPath("/api/v1")
                        .param("month", "2026-12")
                        .param("type", "EXPENSE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(10L))
                .andExpect(jsonPath("$.content[0].description").value("Supermercado"));
    }

    @Test
    @DisplayName("GET /api/v1/transactions/{id} returns 200 OK or 404 Not Found")
    void shouldFindTransactionByIdOrReturnNotFound() throws Exception {
        when(transactionService.findById(10L, 1L)).thenReturn(response(10L));
        when(transactionService.findById(99L, 1L)).thenThrow(new TransactionNotFoundException(99L));

        mockMvc.perform(get("/api/v1/transactions/10").contextPath("/api/v1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(10L));

        mockMvc.perform(get("/api/v1/transactions/99").contextPath("/api/v1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @DisplayName("POST /api/v1/transactions creates transaction and returns 201 Created with Location")
    void shouldCreateTransaction() throws Exception {
        TransactionRequestDTO request = new TransactionRequestDTO(
                TransactionType.EXPENSE,
                "Supermercado",
                new BigDecimal("120.00"),
                LocalDate.of(2026, 12, 14),
                null,
                10L,
                null,
                50L,
                PaymentMethod.PIX,
                TransactionStatus.PAID
        );
        when(transactionService.createTransaction(any(TransactionRequestDTO.class), eq(currentUser)))
                .thenReturn(response(25L));

        mockMvc.perform(post("/api/v1/transactions")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/v1/transactions/25"))
                .andExpect(jsonPath("$.id").value(25L));
    }

    @Test
    @DisplayName("POST /api/v1/transactions returns 400 Bad Request for blank description or non-positive amount")
    void shouldValidateTransactionPayload() throws Exception {
        TransactionRequestDTO invalid = new TransactionRequestDTO(
                TransactionType.EXPENSE,
                "  ",
                BigDecimal.ZERO,
                LocalDate.of(2026, 12, 14),
                null,
                null,
                null,
                null,
                null,
                null
        );

        mockMvc.perform(post("/api/v1/transactions")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.validationErrors").isArray());
    }

    @Test
    @DisplayName("POST /api/v1/transactions returns 400 Bad Request when amount is text instead of a number")
    void shouldRejectTextAmount() throws Exception {
        String body = """
                {"type":"EXPENSE","description":"Mercado","amount":"12abc","referenceDate":"2026-12-14"}
                """;

        mockMvc.perform(post("/api/v1/transactions")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verify(transactionService, org.mockito.Mockito.never()).createTransaction(any(), any());
    }

    @Test
    @DisplayName("PUT /api/v1/transactions/{id} updates transaction and DELETE cancels it")
    void shouldUpdateAndCancelTransaction() throws Exception {
        TransactionRequestDTO request = new TransactionRequestDTO(
                TransactionType.EXPENSE,
                "Supermercado atualizado",
                new BigDecimal("180.00"),
                LocalDate.of(2026, 12, 15),
                LocalDate.of(2026, 12, 15),
                10L,
                null,
                50L,
                PaymentMethod.PIX,
                TransactionStatus.PAID
        );
        when(transactionService.updateTransaction(eq(25L), any(TransactionRequestDTO.class), eq(1L)))
                .thenReturn(response(25L));
        doNothing().when(transactionService).cancelTransaction(25L, 1L);
        doThrow(new TransactionNotFoundException(99L)).when(transactionService).cancelTransaction(99L, 1L);

        mockMvc.perform(put("/api/v1/transactions/25")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(25L));

        mockMvc.perform(delete("/api/v1/transactions/25").contextPath("/api/v1"))
                .andExpect(status().isNoContent());
        verify(transactionService).cancelTransaction(25L, 1L);

        mockMvc.perform(delete("/api/v1/transactions/99").contextPath("/api/v1"))
                .andExpect(status().isNotFound());
    }

    private TransactionResponseDTO response(Long id) {
        LocalDateTime now = LocalDateTime.now();
        return new TransactionResponseDTO(
                id,
                1L,
                TransactionType.EXPENSE,
                "Supermercado",
                new BigDecimal("120.00"),
                LocalDate.of(2026, 12, 14),
                "2026-12",
                LocalDate.of(2026, 12, 14),
                10L,
                "Alimentação",
                null,
                null,
                50L,
                "Nubank",
                PaymentMethod.PIX,
                TransactionStatus.PAID,
                now,
                now,
                null,
                BigDecimal.ZERO,
                null,
                null,
                null,
                null,
                null,
                false,
                null,
                null,
                false,
                false
        );
    }
}
