package com.nexofinance.backend.domain.account.controller;

import com.nexofinance.backend.common.exception.GlobalExceptionHandler;
import com.nexofinance.backend.domain.account.AccountType;
import com.nexofinance.backend.domain.account.FinancialAccountService;
import com.nexofinance.backend.domain.account.dto.FinancialAccountRequestDTO;
import com.nexofinance.backend.domain.account.dto.FinancialAccountResponseDTO;
import com.nexofinance.backend.domain.account.exception.FinancialAccountAlreadyExistsException;
import com.nexofinance.backend.domain.account.exception.FinancialAccountNotFoundException;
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

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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
class FinancialAccountControllerTest {

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock
    private FinancialAccountService financialAccountService;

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

        FinancialAccountController controller = new FinancialAccountController(financialAccountService, userRepository);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(authPrincipalResolver)
                .build();
    }

    @Test
    @DisplayName("GET lists active accounts by default and optionally includes inactive ones")
    void shouldListAccountsWithOptionalInactiveAccounts() throws Exception {
        when(financialAccountService.listAccounts(1L, false)).thenReturn(List.of(response(10L, true)));
        when(financialAccountService.listAccounts(1L, true)).thenReturn(List.of(response(10L, false)));

        mockMvc.perform(get("/api/v1/accounts").contextPath("/api/v1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].active").value(true));

        mockMvc.perform(get("/api/v1/accounts")
                        .contextPath("/api/v1")
                        .param("includeInactive", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].active").value(false));
    }

    @Test
    @DisplayName("GET by ID returns the authenticated user's account")
    void shouldFindAccountById() throws Exception {
        when(financialAccountService.findById(25L, 1L)).thenReturn(response(25L, true));

        mockMvc.perform(get("/api/v1/accounts/25").contextPath("/api/v1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(25L))
                .andExpect(jsonPath("$.name").value("Wallet"));
    }

    @Test
    @DisplayName("POST creates an account for the authenticated user")
    void shouldCreateAccount() throws Exception {
        FinancialAccountRequestDTO request = new FinancialAccountRequestDTO("Wallet", "Bank", AccountType.WALLET);
        when(financialAccountService.createAccount(any(FinancialAccountRequestDTO.class), eq(currentUser)))
                .thenReturn(response(25L, true));

        mockMvc.perform(post("/api/v1/accounts")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/v1/accounts/25"))
                .andExpect(jsonPath("$.userId").value(1L))
                .andExpect(jsonPath("$.name").value("Wallet"))
                .andExpect(jsonPath("$.institution").value("Bank"))
                .andExpect(jsonPath("$.type").value("WALLET"));

        verify(financialAccountService).createAccount(any(FinancialAccountRequestDTO.class), eq(currentUser));
    }

    @Test
    @DisplayName("PUT updates an account and DELETE only deactivates it")
    void shouldUpdateAndDeactivateAccount() throws Exception {
        FinancialAccountRequestDTO request = new FinancialAccountRequestDTO("Updated account", null, AccountType.SAVINGS);
        when(financialAccountService.updateAccount(eq(30L), any(FinancialAccountRequestDTO.class), eq(1L)))
                .thenReturn(response(30L, true));

        mockMvc.perform(put("/api/v1/accounts/30")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/v1/accounts/30")
                        .contextPath("/api/v1"))
                .andExpect(status().isNoContent());

        verify(financialAccountService).deactivateAccount(30L, 1L);
    }

    @Test
    @DisplayName("PUT reactivation exposes the logical service operation")
    void shouldReactivateAccount() throws Exception {
        when(financialAccountService.reactivateAccount(40L, 1L)).thenReturn(response(40L, true));

        mockMvc.perform(put("/api/v1/accounts/40/reactivate")
                        .contextPath("/api/v1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    @DisplayName("Returns 404 Not Found when account is missing or belongs to another user")
    void shouldReturnNotFoundWhenAccountDoesNotExist() throws Exception {
        when(financialAccountService.findById(99L, 1L)).thenThrow(new FinancialAccountNotFoundException(99L));
        doThrow(new FinancialAccountNotFoundException(99L)).when(financialAccountService).deactivateAccount(99L, 1L);

        mockMvc.perform(get("/api/v1/accounts/99").contextPath("/api/v1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"));

        mockMvc.perform(delete("/api/v1/accounts/99").contextPath("/api/v1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @DisplayName("Returns 409 Conflict when account name already exists")
    void shouldReturnConflictWhenAccountAlreadyExists() throws Exception {
        FinancialAccountRequestDTO request = new FinancialAccountRequestDTO("Wallet", null, AccountType.WALLET);
        when(financialAccountService.createAccount(any(FinancialAccountRequestDTO.class), eq(currentUser)))
                .thenThrow(new FinancialAccountAlreadyExistsException("Wallet"));

        mockMvc.perform(post("/api/v1/accounts")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"));
    }

    @Test
    @DisplayName("Rejects an institution longer than the schema limit")
    void shouldRejectInstitutionLongerThanOneHundredCharacters() throws Exception {
        FinancialAccountRequestDTO request = new FinancialAccountRequestDTO("Wallet", "x".repeat(101), AccountType.WALLET);

        mockMvc.perform(post("/api/v1/accounts")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors[0].field").value("institution"));
    }

    @Test
    @DisplayName("Rejects blank name and invalid account type with 400 Bad Request")
    void shouldRejectBlankNameAndInvalidAccountType() throws Exception {
        FinancialAccountRequestDTO blankName = new FinancialAccountRequestDTO("  ", null, AccountType.WALLET);

        mockMvc.perform(post("/api/v1/accounts")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(blankName)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors[0].field").value("name"));

        String invalidEnumJson = """
                {
                    "name": "Wallet",
                    "type": "INVALID_TYPE"
                }
                """;

        mockMvc.perform(post("/api/v1/accounts")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidEnumJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"));
    }

    private FinancialAccountResponseDTO response(Long id, boolean active) {
        LocalDateTime now = LocalDateTime.now();
        return new FinancialAccountResponseDTO(
                id,
                1L,
                "Wallet",
                "Bank",
                AccountType.WALLET,
                active,
                now,
                now
        );
    }
}
