package com.nexofinance.backend.domain.category.controller;

import com.nexofinance.backend.common.exception.GlobalExceptionHandler;
import com.nexofinance.backend.domain.category.SubcategoriaService;
import com.nexofinance.backend.domain.category.dto.SubcategoriaRequestDTO;
import com.nexofinance.backend.domain.category.dto.SubcategoriaResponseDTO;
import com.nexofinance.backend.domain.category.exception.CategoriaGlobalModificationException;
import com.nexofinance.backend.domain.category.exception.SubcategoriaAlreadyExistsException;
import com.nexofinance.backend.domain.category.exception.SubcategoriaNotFoundException;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class SubcategoriaControllerTest {

    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock
    private SubcategoriaService subcategoriaService;

    @Mock
    private UserRepository userRepository;

    private User currentUser;

    @BeforeEach
    void setUp() {
        currentUser = User.builder()
                .id(1L)
                .name("Ítalo")
                .email("italo@nexofinance.com")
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
            public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
                                          NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
                return currentUser;
            }
        };

        SubcategoriaController controller = new SubcategoriaController(subcategoriaService, userRepository);

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(authPrincipalResolver)
                .build();
    }

    @Test
    @DisplayName("PUT /api/v1/subcategorias/{id} - Deve atualizar subcategoria particular e retornar 200 OK")
    void shouldUpdateSubcategoriaSuccessfully() throws Exception {
        SubcategoriaRequestDTO requestDTO = new SubcategoriaRequestDTO("Novo Nome Sub");
        SubcategoriaResponseDTO responseDTO = new SubcategoriaResponseDTO(
                50L, 10L, "Novo Nome Sub", true, LocalDateTime.now(), LocalDateTime.now()
        );

        when(subcategoriaService.atualizarSubcategoria(eq(50L), any(SubcategoriaRequestDTO.class), eq(1L)))
                .thenReturn(responseDTO);

        mockMvc.perform(put("/api/v1/subcategorias/50")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDTO)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(50L))
                .andExpect(jsonPath("$.nome").value("Novo Nome Sub"));
    }

    @Test
    @DisplayName("PUT /api/v1/subcategorias/{id} - Deve retornar 400 Bad Request quando nome for vazio")
    void shouldReturnBadRequestWhenUpdatingWithBlankName() throws Exception {
        SubcategoriaRequestDTO invalidDTO = new SubcategoriaRequestDTO("");

        mockMvc.perform(put("/api/v1/subcategorias/50")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidDTO)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.validationErrors").isArray());
    }

    @Test
    @DisplayName("PUT /api/v1/subcategorias/{id} - Deve retornar 403 Forbidden ao tentar alterar subcategoria em categoria global")
    void shouldReturnForbiddenWhenUpdatingInGlobalCategory() throws Exception {
        SubcategoriaRequestDTO requestDTO = new SubcategoriaRequestDTO("Update Proibido");

        when(subcategoriaService.atualizarSubcategoria(eq(50L), any(), eq(1L)))
                .thenThrow(new CategoriaGlobalModificationException("Não é permitido alterar subcategorias de categorias do sistema."));

        mockMvc.perform(put("/api/v1/subcategorias/50")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDTO)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    @DisplayName("PUT /api/v1/subcategorias/{id} - Deve retornar 404 Not Found para subcategoria inexistente ou alheia")
    void shouldReturnNotFoundWhenUpdatingNonExistentSubcategoria() throws Exception {
        SubcategoriaRequestDTO requestDTO = new SubcategoriaRequestDTO("Novo Nome");

        when(subcategoriaService.atualizarSubcategoria(eq(99L), any(), eq(1L)))
                .thenThrow(new SubcategoriaNotFoundException(99L));

        mockMvc.perform(put("/api/v1/subcategorias/99")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDTO)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @DisplayName("PUT /api/v1/subcategorias/{id} - Deve retornar 409 Conflict quando nome duplicar na categoria")
    void shouldReturnConflictWhenSubcategoriaNameDuplicates() throws Exception {
        SubcategoriaRequestDTO requestDTO = new SubcategoriaRequestDTO("Nome Existente");

        when(subcategoriaService.atualizarSubcategoria(eq(50L), any(), eq(1L)))
                .thenThrow(new SubcategoriaAlreadyExistsException("Nome Existente"));

        mockMvc.perform(put("/api/v1/subcategorias/50")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDTO)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    @DisplayName("DELETE /api/v1/subcategorias/{id} - Deve desativar logicamente e retornar 204 No Content")
    void shouldDeactivateSubcategoriaSuccessfully() throws Exception {
        doNothing().when(subcategoriaService).desativarSubcategoria(50L, 1L);

        mockMvc.perform(delete("/api/v1/subcategorias/50")
                        .contextPath("/api/v1"))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("DELETE /api/v1/subcategorias/{id} - Deve retornar 403 Forbidden ao tentar desativar em categoria global")
    void shouldReturnForbiddenWhenDeactivatingInGlobalCategory() throws Exception {
        doThrow(new CategoriaGlobalModificationException("Não é permitido desativar subcategorias de categorias do sistema."))
                .when(subcategoriaService).desativarSubcategoria(50L, 1L);

        mockMvc.perform(delete("/api/v1/subcategorias/50")
                        .contextPath("/api/v1"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    @DisplayName("DELETE /api/v1/subcategorias/{id} - Deve retornar 404 Not Found ao tentar desativar subcategoria alheia")
    void shouldReturnNotFoundWhenDeactivatingAnotherUserSubcategoria() throws Exception {
        doThrow(new SubcategoriaNotFoundException(99L))
                .when(subcategoriaService).desativarSubcategoria(99L, 1L);

        mockMvc.perform(delete("/api/v1/subcategorias/99")
                        .contextPath("/api/v1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }
}
