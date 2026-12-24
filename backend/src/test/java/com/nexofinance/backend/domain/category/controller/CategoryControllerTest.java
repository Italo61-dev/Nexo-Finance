package com.nexofinance.backend.domain.category.controller;

import com.nexofinance.backend.common.exception.GlobalExceptionHandler;
import com.nexofinance.backend.domain.category.CategoryService;
import com.nexofinance.backend.domain.category.CategoryType;
import com.nexofinance.backend.domain.category.SubcategoryService;
import com.nexofinance.backend.domain.category.dto.CategoryRequestDTO;
import com.nexofinance.backend.domain.category.dto.CategoryResponseDTO;
import com.nexofinance.backend.domain.category.dto.SubcategoryRequestDTO;
import com.nexofinance.backend.domain.category.dto.SubcategoryResponseDTO;
import com.nexofinance.backend.domain.category.exception.CategoryAlreadyExistsException;
import com.nexofinance.backend.domain.category.exception.CategoryNotFoundException;
import com.nexofinance.backend.domain.category.exception.GlobalCategoryModificationException;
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
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class CategoryControllerTest {

    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock
    private CategoryService categoryService;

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

        CategoryController controller = new CategoryController(categoryService, subcategoryService, userRepository);

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(authPrincipalResolver)
                .build();
    }

    @Test
    @DisplayName("GET /api/v1/categories - Should list available categories and return 200 OK")
    void shouldListCategoriesSuccessfully() throws Exception {
        CategoryResponseDTO dto = new CategoryResponseDTO(
                10L, null, "Alimentação", CategoryType.EXPENSE, true, true,
                LocalDateTime.now(), LocalDateTime.now(), null
        );

        when(categoryService.listCategories(1L, null)).thenReturn(List.of(dto));

        mockMvc.perform(get("/api/v1/categories")
                        .contextPath("/api/v1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].id").value(10L))
                .andExpect(jsonPath("$[0].name").value("Alimentação"))
                .andExpect(jsonPath("$[0].global").value(true));
    }

    @Test
    @DisplayName("GET /api/v1/categories/{id} - Should find category by ID and return 200 OK")
    void shouldFindCategoryByIdSuccessfully() throws Exception {
        CategoryResponseDTO dto = new CategoryResponseDTO(
                10L, 1L, "Private Education", CategoryType.EXPENSE, false, true,
                LocalDateTime.now(), LocalDateTime.now(), null
        );

        when(categoryService.findById(10L, 1L)).thenReturn(dto);

        mockMvc.perform(get("/api/v1/categories/10")
                        .contextPath("/api/v1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(10L))
                .andExpect(jsonPath("$.name").value("Private Education"));
    }

    @Test
    @DisplayName("GET /api/v1/categories/{id} - Should return 404 Not Found when category does not exist or belongs to another user")
    void shouldReturnNotFoundWhenCategoryDoesNotExist() throws Exception {
        when(categoryService.findById(99L, 1L)).thenThrow(new CategoryNotFoundException(99L));

        mockMvc.perform(get("/api/v1/categories/99")
                        .contextPath("/api/v1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"));
    }

    @Test
    @DisplayName("POST /api/v1/categories - Should create private category and return 201 Created with Location header")
    void shouldCreateCategorySuccessfully() throws Exception {
        CategoryRequestDTO requestDTO = new CategoryRequestDTO("Personal Investments", CategoryType.EXPENSE);
        CategoryResponseDTO responseDTO = new CategoryResponseDTO(
                25L, 1L, "Personal Investments", CategoryType.EXPENSE, false, true,
                LocalDateTime.now(), LocalDateTime.now(), null
        );

        when(categoryService.createCategory(any(CategoryRequestDTO.class), eq(currentUser)))
                .thenReturn(responseDTO);

        mockMvc.perform(post("/api/v1/categories")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDTO)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/v1/categories/25"))
                .andExpect(jsonPath("$.id").value(25L))
                .andExpect(jsonPath("$.name").value("Personal Investments"));
    }

    @Test
    @DisplayName("POST /api/v1/categories - Should return 400 Bad Request when payload has blank name")
    void shouldReturnBadRequestWhenCreatingWithBlankName() throws Exception {
        CategoryRequestDTO invalidDTO = new CategoryRequestDTO("", CategoryType.EXPENSE);

        mockMvc.perform(post("/api/v1/categories")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidDTO)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.validationErrors").isArray());
    }

    @Test
    @DisplayName("POST /api/v1/categories - Should return 400 Bad Request when enum value is invalid")
    void shouldReturnBadRequestWhenEnumIsInvalid() throws Exception {
        String invalidJson = """
                {
                    "name": "Test Category",
                    "type": "INVALID_TYPE"
                }
                """;

        mockMvc.perform(post("/api/v1/categories")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"));
    }

    @Test
    @DisplayName("POST /api/v1/categories - Should return 409 Conflict when category already exists")
    void shouldReturnConflictWhenCategoryAlreadyExists() throws Exception {
        CategoryRequestDTO requestDTO = new CategoryRequestDTO("Moradia", CategoryType.EXPENSE);

        when(categoryService.createCategory(any(), eq(currentUser)))
                .thenThrow(new CategoryAlreadyExistsException("Moradia", "EXPENSE"));

        mockMvc.perform(post("/api/v1/categories")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDTO)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"));
    }

    @Test
    @DisplayName("PUT /api/v1/categories/{id} - Should update category and return 200 OK")
    void shouldUpdateCategorySuccessfully() throws Exception {
        CategoryRequestDTO requestDTO = new CategoryRequestDTO("Updated Name", CategoryType.EXPENSE);
        CategoryResponseDTO responseDTO = new CategoryResponseDTO(
                15L, 1L, "Updated Name", CategoryType.EXPENSE, false, true,
                LocalDateTime.now(), LocalDateTime.now(), null
        );

        when(categoryService.updateCategory(eq(15L), any(CategoryRequestDTO.class), eq(1L)))
                .thenReturn(responseDTO);

        mockMvc.perform(put("/api/v1/categories/15")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDTO)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Updated Name"));
    }

    @Test
    @DisplayName("PUT /api/v1/categories/{id} - Should return 403 Forbidden when updating global category")
    void shouldReturnForbiddenWhenUpdatingGlobalCategory() throws Exception {
        CategoryRequestDTO requestDTO = new CategoryRequestDTO("Modified Food", CategoryType.EXPENSE);

        when(categoryService.updateCategory(eq(1L), any(), eq(1L)))
                .thenThrow(new GlobalCategoryModificationException("Categorias do sistema são somente-leitura e não podem ser alteradas."));

        mockMvc.perform(put("/api/v1/categories/1")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDTO)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"));
    }

    @Test
    @DisplayName("DELETE /api/v1/categories/{id} - Should logically deactivate category and return 204 No Content")
    void shouldDeactivateCategorySuccessfully() throws Exception {
        doNothing().when(categoryService).deactivateCategory(15L, 1L);

        mockMvc.perform(delete("/api/v1/categories/15")
                        .contextPath("/api/v1"))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("DELETE /api/v1/categories/{id} - Should return 403 Forbidden when deactivating global category")
    void shouldReturnForbiddenWhenDeactivatingGlobalCategory() throws Exception {
        doThrow(new GlobalCategoryModificationException("Categorias do sistema são somente-leitura e não podem ser desativadas."))
                .when(categoryService).deactivateCategory(1L, 1L);

        mockMvc.perform(delete("/api/v1/categories/1")
                        .contextPath("/api/v1"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    @DisplayName("GET /api/v1/categories/{id}/subcategories - Should list subcategories and return 200 OK")
    void shouldListSubcategoriesSuccessfully() throws Exception {
        SubcategoryResponseDTO subDTO = new SubcategoryResponseDTO(
                50L, 15L, "Fiber Internet", true, LocalDateTime.now(), LocalDateTime.now(), null
        );

        when(subcategoryService.listSubcategories(15L, 1L)).thenReturn(List.of(subDTO));

        mockMvc.perform(get("/api/v1/categories/15/subcategories")
                        .contextPath("/api/v1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].name").value("Fiber Internet"));
    }

    @Test
    @DisplayName("POST /api/v1/categories/{id}/subcategories - Should create subcategory and return 201 Created with Location header")
    void shouldCreateSubcategorySuccessfully() throws Exception {
        SubcategoryRequestDTO requestDTO = new SubcategoryRequestDTO("Fiber Internet");
        SubcategoryResponseDTO responseDTO = new SubcategoryResponseDTO(
                50L, 15L, "Fiber Internet", true, LocalDateTime.now(), LocalDateTime.now(), null
        );

        when(subcategoryService.createSubcategory(eq(15L), any(SubcategoryRequestDTO.class), eq(1L)))
                .thenReturn(responseDTO);

        mockMvc.perform(post("/api/v1/categories/15/subcategories")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDTO)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/v1/subcategories/50"))
                .andExpect(jsonPath("$.id").value(50L))
                .andExpect(jsonPath("$.name").value("Fiber Internet"));
    }

    @Test
    @DisplayName("POST /api/v1/categories/{id}/subcategories - Should return 403 Forbidden when creating under global category")
    void shouldReturnForbiddenWhenCreatingSubcategoryInGlobalCategory() throws Exception {
        SubcategoryRequestDTO requestDTO = new SubcategoryRequestDTO("Restaurant");

        when(subcategoryService.createSubcategory(eq(1L), any(), eq(1L)))
                .thenThrow(new GlobalCategoryModificationException("Não é permitido criar subcategorias em categorias do sistema."));

        mockMvc.perform(post("/api/v1/categories/1/subcategories")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDTO)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }
}
