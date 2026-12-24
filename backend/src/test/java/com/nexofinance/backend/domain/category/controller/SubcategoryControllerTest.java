package com.nexofinance.backend.domain.category.controller;

import com.nexofinance.backend.common.exception.GlobalExceptionHandler;
import com.nexofinance.backend.domain.category.SubcategoryService;
import com.nexofinance.backend.domain.category.dto.SubcategoryRequestDTO;
import com.nexofinance.backend.domain.category.dto.SubcategoryResponseDTO;
import com.nexofinance.backend.domain.category.exception.GlobalCategoryModificationException;
import com.nexofinance.backend.domain.category.exception.SubcategoryAlreadyExistsException;
import com.nexofinance.backend.domain.category.exception.SubcategoryNotFoundException;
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
class SubcategoryControllerTest {

    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock
    private SubcategoryService subcategoryService;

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

        SubcategoryController controller = new SubcategoryController(subcategoryService, userRepository);

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(authPrincipalResolver)
                .build();
    }

    @Test
    @DisplayName("PUT /api/v1/subcategories/{id} - Should update private subcategory and return 200 OK")
    void shouldUpdateSubcategorySuccessfully() throws Exception {
        SubcategoryRequestDTO requestDTO = new SubcategoryRequestDTO("New Sub Name");
        SubcategoryResponseDTO responseDTO = new SubcategoryResponseDTO(
                50L, 10L, "New Sub Name", true, LocalDateTime.now(), LocalDateTime.now(), null
        );

        when(subcategoryService.updateSubcategory(eq(50L), any(SubcategoryRequestDTO.class), eq(1L)))
                .thenReturn(responseDTO);

        mockMvc.perform(put("/api/v1/subcategories/50")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDTO)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(50L))
                .andExpect(jsonPath("$.name").value("New Sub Name"));
    }

    @Test
    @DisplayName("PUT /api/v1/subcategories/{id} - Should return 400 Bad Request when name is blank")
    void shouldReturnBadRequestWhenUpdatingWithBlankName() throws Exception {
        SubcategoryRequestDTO invalidDTO = new SubcategoryRequestDTO("");

        mockMvc.perform(put("/api/v1/subcategories/50")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidDTO)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.validationErrors").isArray());
    }

    @Test
    @DisplayName("PUT /api/v1/subcategories/{id} - Should return 403 Forbidden when updating subcategory in global category")
    void shouldReturnForbiddenWhenUpdatingInGlobalCategory() throws Exception {
        SubcategoryRequestDTO requestDTO = new SubcategoryRequestDTO("Forbidden Update");

        when(subcategoryService.updateSubcategory(eq(50L), any(), eq(1L)))
                .thenThrow(new GlobalCategoryModificationException("Não é permitido alterar subcategorias de categorias do sistema."));

        mockMvc.perform(put("/api/v1/subcategories/50")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDTO)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    @DisplayName("PUT /api/v1/subcategories/{id} - Should return 404 Not Found for nonexistent or another user's subcategory")
    void shouldReturnNotFoundWhenUpdatingNonExistentSubcategory() throws Exception {
        SubcategoryRequestDTO requestDTO = new SubcategoryRequestDTO("New Name");

        when(subcategoryService.updateSubcategory(eq(99L), any(), eq(1L)))
                .thenThrow(new SubcategoryNotFoundException(99L));

        mockMvc.perform(put("/api/v1/subcategories/99")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDTO)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @DisplayName("PUT /api/v1/subcategories/{id} - Should return 409 Conflict when name duplicates within category")
    void shouldReturnConflictWhenSubcategoryNameDuplicates() throws Exception {
        SubcategoryRequestDTO requestDTO = new SubcategoryRequestDTO("Existing Name");

        when(subcategoryService.updateSubcategory(eq(50L), any(), eq(1L)))
                .thenThrow(new SubcategoryAlreadyExistsException("Existing Name"));

        mockMvc.perform(put("/api/v1/subcategories/50")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDTO)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    @DisplayName("DELETE /api/v1/subcategories/{id} - Should logically deactivate subcategory and return 204 No Content")
    void shouldDeactivateSubcategorySuccessfully() throws Exception {
        doNothing().when(subcategoryService).deactivateSubcategory(50L, 1L);

        mockMvc.perform(delete("/api/v1/subcategories/50")
                        .contextPath("/api/v1"))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("DELETE /api/v1/subcategories/{id} - Should return 403 Forbidden when deactivating subcategory in global category")
    void shouldReturnForbiddenWhenDeactivatingInGlobalCategory() throws Exception {
        doThrow(new GlobalCategoryModificationException("Não é permitido desativar subcategorias de categorias do sistema."))
                .when(subcategoryService).deactivateSubcategory(50L, 1L);

        mockMvc.perform(delete("/api/v1/subcategories/50")
                        .contextPath("/api/v1"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    @DisplayName("DELETE /api/v1/subcategories/{id} - Should return 404 Not Found when deactivating another user's subcategory")
    void shouldReturnNotFoundWhenDeactivatingAnotherUserSubcategory() throws Exception {
        doThrow(new SubcategoryNotFoundException(99L))
                .when(subcategoryService).deactivateSubcategory(99L, 1L);

        mockMvc.perform(delete("/api/v1/subcategories/99")
                        .contextPath("/api/v1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }
}
