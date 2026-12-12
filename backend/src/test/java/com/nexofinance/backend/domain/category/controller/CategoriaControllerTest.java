package com.nexofinance.backend.domain.category.controller;

import com.nexofinance.backend.common.exception.GlobalExceptionHandler;
import com.nexofinance.backend.domain.category.CategoriaService;
import com.nexofinance.backend.domain.category.CategoriaTipo;
import com.nexofinance.backend.domain.category.SubcategoriaService;
import com.nexofinance.backend.domain.category.dto.CategoriaRequestDTO;
import com.nexofinance.backend.domain.category.dto.CategoriaResponseDTO;
import com.nexofinance.backend.domain.category.dto.SubcategoriaRequestDTO;
import com.nexofinance.backend.domain.category.dto.SubcategoriaResponseDTO;
import com.nexofinance.backend.domain.category.exception.CategoriaAlreadyExistsException;
import com.nexofinance.backend.domain.category.exception.CategoriaGlobalModificationException;
import com.nexofinance.backend.domain.category.exception.CategoriaNotFoundException;
import com.nexofinance.backend.domain.category.exception.SubcategoriaAlreadyExistsException;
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
import java.util.Optional;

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
class CategoriaControllerTest {

    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock
    private CategoriaService categoriaService;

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

        CategoriaController controller = new CategoriaController(categoriaService, subcategoriaService, userRepository);

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(authPrincipalResolver)
                .build();
    }

    @Test
    @DisplayName("GET /api/v1/categorias - Deve listar categorias disponíveis e retornar 200 OK")
    void shouldListCategoriasSuccessfully() throws Exception {
        CategoriaResponseDTO dto = new CategoriaResponseDTO(
                10L, null, "Alimentação", CategoriaTipo.DESPESA, true, true,
                LocalDateTime.now(), LocalDateTime.now()
        );

        when(categoriaService.listarCategorias(1L, null)).thenReturn(List.of(dto));

        mockMvc.perform(get("/api/v1/categorias")
                        .contextPath("/api/v1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].id").value(10L))
                .andExpect(jsonPath("$[0].nome").value("Alimentação"))
                .andExpect(jsonPath("$[0].global").value(true));
    }

    @Test
    @DisplayName("GET /api/v1/categorias/{id} - Deve buscar categoria por ID e retornar 200 OK")
    void shouldFindCategoriaByIdSuccessfully() throws Exception {
        CategoriaResponseDTO dto = new CategoriaResponseDTO(
                10L, 1L, "Educação Particular", CategoriaTipo.DESPESA, false, true,
                LocalDateTime.now(), LocalDateTime.now()
        );

        when(categoriaService.buscarPorId(10L, 1L)).thenReturn(dto);

        mockMvc.perform(get("/api/v1/categorias/10")
                        .contextPath("/api/v1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(10L))
                .andExpect(jsonPath("$.nome").value("Educação Particular"));
    }

    @Test
    @DisplayName("GET /api/v1/categorias/{id} - Deve retornar 404 Not Found quando categoria não existir ou for alheia")
    void shouldReturnNotFoundWhenCategoriaDoesNotExist() throws Exception {
        when(categoriaService.buscarPorId(99L, 1L)).thenThrow(new CategoriaNotFoundException(99L));

        mockMvc.perform(get("/api/v1/categorias/99")
                        .contextPath("/api/v1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"));
    }

    @Test
    @DisplayName("POST /api/v1/categorias - Deve criar categoria particular com sucesso e retornar 201 Created com header Location")
    void shouldCreateCategoriaSuccessfully() throws Exception {
        CategoriaRequestDTO requestDTO = new CategoriaRequestDTO("Investimentos Pessoais", CategoriaTipo.DESPESA);
        CategoriaResponseDTO responseDTO = new CategoriaResponseDTO(
                25L, 1L, "Investimentos Pessoais", CategoriaTipo.DESPESA, false, true,
                LocalDateTime.now(), LocalDateTime.now()
        );

        when(categoriaService.criarCategoria(any(CategoriaRequestDTO.class), eq(currentUser)))
                .thenReturn(responseDTO);

        mockMvc.perform(post("/api/v1/categorias")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDTO)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/v1/categorias/25"))
                .andExpect(jsonPath("$.id").value(25L))
                .andExpect(jsonPath("$.nome").value("Investimentos Pessoais"));
    }

    @Test
    @DisplayName("POST /api/v1/categorias - Deve retornar 400 Bad Request quando payload for inválido (nome em branco)")
    void shouldReturnBadRequestWhenCreatingWithBlankName() throws Exception {
        CategoriaRequestDTO invalidDTO = new CategoriaRequestDTO("", CategoriaTipo.DESPESA);

        mockMvc.perform(post("/api/v1/categorias")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidDTO)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.validationErrors").isArray());
    }

    @Test
    @DisplayName("POST /api/v1/categorias - Deve retornar 400 Bad Request padronizado quando enum for inválido")
    void shouldReturnBadRequestWhenEnumIsInvalid() throws Exception {
        String invalidJson = """
                {
                    "nome": "Categoria Teste",
                    "tipo": "TIPO_INEXISTENTE"
                }
                """;

        mockMvc.perform(post("/api/v1/categorias")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"));
    }

    @Test
    @DisplayName("POST /api/v1/categorias - Deve retornar 409 Conflict quando categoria já existir")
    void shouldReturnConflictWhenCategoriaAlreadyExists() throws Exception {
        CategoriaRequestDTO requestDTO = new CategoriaRequestDTO("Moradia", CategoriaTipo.DESPESA);

        when(categoriaService.criarCategoria(any(), eq(currentUser)))
                .thenThrow(new CategoriaAlreadyExistsException("Moradia", "DESPESA"));

        mockMvc.perform(post("/api/v1/categorias")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDTO)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"));
    }

    @Test
    @DisplayName("PUT /api/v1/categorias/{id} - Deve atualizar categoria e retornar 200 OK")
    void shouldUpdateCategoriaSuccessfully() throws Exception {
        CategoriaRequestDTO requestDTO = new CategoriaRequestDTO("Nome Atualizado", CategoriaTipo.DESPESA);
        CategoriaResponseDTO responseDTO = new CategoriaResponseDTO(
                15L, 1L, "Nome Atualizado", CategoriaTipo.DESPESA, false, true,
                LocalDateTime.now(), LocalDateTime.now()
        );

        when(categoriaService.atualizarCategoria(eq(15L), any(CategoriaRequestDTO.class), eq(1L)))
                .thenReturn(responseDTO);

        mockMvc.perform(put("/api/v1/categorias/15")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDTO)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nome").value("Nome Atualizado"));
    }

    @Test
    @DisplayName("PUT /api/v1/categorias/{id} - Deve retornar 403 Forbidden ao tentar atualizar categoria global")
    void shouldReturnForbiddenWhenUpdatingGlobalCategoria() throws Exception {
        CategoriaRequestDTO requestDTO = new CategoriaRequestDTO("Alimentação Modificada", CategoriaTipo.DESPESA);

        when(categoriaService.atualizarCategoria(eq(1L), any(), eq(1L)))
                .thenThrow(new CategoriaGlobalModificationException("Categorias do sistema são somente-leitura e não podem ser alteradas."));

        mockMvc.perform(put("/api/v1/categorias/1")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDTO)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"));
    }

    @Test
    @DisplayName("DELETE /api/v1/categorias/{id} - Deve desativar logicamente e retornar 204 No Content")
    void shouldDeactivateCategoriaSuccessfully() throws Exception {
        doNothing().when(categoriaService).desativarCategoria(15L, 1L);

        mockMvc.perform(delete("/api/v1/categorias/15")
                        .contextPath("/api/v1"))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("DELETE /api/v1/categorias/{id} - Deve retornar 403 Forbidden ao tentar desativar categoria global")
    void shouldReturnForbiddenWhenDeactivatingGlobalCategoria() throws Exception {
        doThrow(new CategoriaGlobalModificationException("Categorias do sistema são somente-leitura e não podem ser desativadas."))
                .when(categoriaService).desativarCategoria(1L, 1L);

        mockMvc.perform(delete("/api/v1/categorias/1")
                        .contextPath("/api/v1"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    @DisplayName("GET /api/v1/categorias/{id}/subcategorias - Deve listar subcategorias e retornar 200 OK")
    void shouldListSubcategoriasSuccessfully() throws Exception {
        SubcategoriaResponseDTO subDTO = new SubcategoriaResponseDTO(
                50L, 15L, "Internet Fibra", true, LocalDateTime.now(), LocalDateTime.now()
        );

        when(subcategoriaService.listarSubcategorias(15L, 1L)).thenReturn(List.of(subDTO));

        mockMvc.perform(get("/api/v1/categorias/15/subcategorias")
                        .contextPath("/api/v1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].nome").value("Internet Fibra"));
    }

    @Test
    @DisplayName("POST /api/v1/categorias/{id}/subcategorias - Deve criar subcategoria e retornar 201 Created com header Location")
    void shouldCreateSubcategoriaSuccessfully() throws Exception {
        SubcategoriaRequestDTO requestDTO = new SubcategoriaRequestDTO("Internet Fibra");
        SubcategoriaResponseDTO responseDTO = new SubcategoriaResponseDTO(
                50L, 15L, "Internet Fibra", true, LocalDateTime.now(), LocalDateTime.now()
        );

        when(subcategoriaService.criarSubcategoria(eq(15L), any(SubcategoriaRequestDTO.class), eq(1L)))
                .thenReturn(responseDTO);

        mockMvc.perform(post("/api/v1/categorias/15/subcategorias")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDTO)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/v1/subcategorias/50"))
                .andExpect(jsonPath("$.id").value(50L))
                .andExpect(jsonPath("$.nome").value("Internet Fibra"));
    }

    @Test
    @DisplayName("POST /api/v1/categorias/{id}/subcategorias - Deve retornar 403 Forbidden ao tentar criar em categoria global")
    void shouldReturnForbiddenWhenCreatingSubcategoriaInGlobalCategory() throws Exception {
        SubcategoriaRequestDTO requestDTO = new SubcategoriaRequestDTO("Restaurante");

        when(subcategoriaService.criarSubcategoria(eq(1L), any(), eq(1L)))
                .thenThrow(new CategoriaGlobalModificationException("Não é permitido criar subcategorias em categorias do sistema."));

        mockMvc.perform(post("/api/v1/categorias/1/subcategorias")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestDTO)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }
}
