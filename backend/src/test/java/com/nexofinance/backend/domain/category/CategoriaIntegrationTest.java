package com.nexofinance.backend.domain.category;

import com.nexofinance.backend.domain.auth.TokenService;
import com.nexofinance.backend.domain.category.dto.CategoriaRequestDTO;
import com.nexofinance.backend.domain.category.dto.CategoriaResponseDTO;
import com.nexofinance.backend.domain.category.dto.SubcategoriaRequestDTO;
import com.nexofinance.backend.domain.category.dto.SubcategoriaResponseDTO;
import com.nexofinance.backend.domain.category.exception.CategoriaAlreadyExistsException;
import com.nexofinance.backend.domain.category.exception.CategoriaGlobalModificationException;
import com.nexofinance.backend.domain.category.exception.CategoriaNotFoundException;
import com.nexofinance.backend.domain.user.AuthProvider;
import com.nexofinance.backend.domain.user.Role;
import com.nexofinance.backend.domain.user.User;
import com.nexofinance.backend.domain.user.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CategoriaIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CategoriaRepository categoriaRepository;

    @Autowired
    private SubcategoriaRepository subcategoriaRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CategoriaService categoriaService;

    @Autowired
    private SubcategoriaService subcategoriaService;

    @Autowired
    private EntityManager entityManager;

    private User user1;
    private User user2;
    private String tokenUser1;
    private String tokenUser2;

    @BeforeEach
    void setUp() {
        user1 = userRepository.save(User.builder()
                .name("Usuario Integracao 1")
                .email("integ1." + System.currentTimeMillis() + "@test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());

        user2 = userRepository.save(User.builder()
                .name("Usuario Integracao 2")
                .email("integ2." + System.currentTimeMillis() + "@test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());

        tokenUser1 = tokenService.generateToken(user1);
        tokenUser2 = tokenService.generateToken(user2);
    }

    // ==========================================
    // 1. SEED DAS CATEGORIAS GLOBAIS PADRÃO
    // ==========================================

    @Test
    @DisplayName("1. Execução do seed: Deve verificar a presença das 10 categorias globais padrão")
    void shouldVerifyDefaultGlobalCategoriesFromSeed() {
        List<Categoria> globais = categoriaRepository.findAll().stream()
                .filter(Categoria::isGlobal)
                .toList();

        Set<String> nomesGlobais = globais.stream()
                .map(Categoria::getNome)
                .collect(Collectors.toSet());

        Set<String> esperadas = Set.of(
                "Moradia", "Alimentação", "Transporte", "Saúde", "Lazer",
                "Pessoal", "Casa", "Educação", "Investimentos", "Dívidas"
        );

        assertThat(nomesGlobais).containsAll(esperadas);

        globais.stream()
                .filter(c -> esperadas.contains(c.getNome()))
                .forEach(c -> {
                    assertThat(c.getTipo()).isEqualTo(CategoriaTipo.DESPESA);
                    assertThat(c.getAtivo()).isTrue();
                    assertThat(c.getUsuario()).isNull();
                });
    }

    // ==========================================
    // 2. MAPEAMENTO JPA E PERSISTÊNCIA
    // ==========================================

    @Test
    @DisplayName("2. Mapeamento JPA e persistência: Deve persistir e recuperar categoria e subcategoria com timestamps e relações")
    void shouldPersistAndRetrieveCategoryAndSubcategory() {
        Categoria categoria = Categoria.builder()
                .usuario(user1)
                .nome("Categoria Persistência")
                .tipo(CategoriaTipo.RECEITA)
                .ativo(true)
                .build();

        Categoria salva = categoriaRepository.save(categoria);
        entityManager.flush();

        Subcategoria subcategoria = Subcategoria.builder()
                .categoria(salva)
                .nome("Subcategoria Persistência")
                .ativo(true)
                .build();

        Subcategoria subSalva = subcategoriaRepository.save(subcategoria);
        entityManager.flush();
        entityManager.clear();

        Categoria recarregada = categoriaRepository.findById(salva.getId()).orElseThrow();
        assertThat(recarregada.getNome()).isEqualTo("Categoria Persistência");
        assertThat(recarregada.getCreatedAt()).isNotNull();
        assertThat(recarregada.getUpdatedAt()).isNotNull();

        Subcategoria subRecarregada = subcategoriaRepository.findById(subSalva.getId()).orElseThrow();
        assertThat(subRecarregada.getNome()).isEqualTo("Subcategoria Persistência");
        assertThat(subRecarregada.getCategoria().getId()).isEqualTo(recarregada.getId());
    }

    // ==========================================
    // 3. ISOLAMENTO MULTI-TENANT E RECURSOS GLOBAIS
    // ==========================================

    @Test
    @DisplayName("3. Isolamento Multi-tenant: Consultas de categorias não devem expor particulares de outros usuários")
    void shouldIsolateCategoriesBetweenUsers() {
        Categoria cat1 = categoriaRepository.save(Categoria.builder()
                .usuario(user1)
                .nome("Particular User 1")
                .tipo(CategoriaTipo.DESPESA)
                .ativo(true)
                .build());

        Categoria cat2 = categoriaRepository.save(Categoria.builder()
                .usuario(user2)
                .nome("Particular User 2")
                .tipo(CategoriaTipo.DESPESA)
                .ativo(true)
                .build());

        entityManager.flush();

        List<CategoriaResponseDTO> list1 = categoriaService.listarCategorias(user1.getId(), null);
        List<CategoriaResponseDTO> list2 = categoriaService.listarCategorias(user2.getId(), null);

        Set<String> nomesList1 = list1.stream().map(CategoriaResponseDTO::nome).collect(Collectors.toSet());
        Set<String> nomesList2 = list2.stream().map(CategoriaResponseDTO::nome).collect(Collectors.toSet());

        assertThat(nomesList1).contains("Particular User 1");
        assertThat(nomesList1).doesNotContain("Particular User 2");

        assertThat(nomesList2).contains("Particular User 2");
        assertThat(nomesList2).doesNotContain("Particular User 1");

        // Ambas devem ter acesso às globais
        assertThat(nomesList1).contains("Alimentação", "Transporte");
        assertThat(nomesList2).contains("Alimentação", "Transporte");
    }

    // ==========================================
    // 4. CATEGORIA MÃE INATIVA E SUBCATEGORIAS
    // ==========================================

    @Test
    @DisplayName("4. Categoria mãe inativa: Subcategorias não devem aparecer na listagem de seleção e registro deve preservar ativo original sem cascata")
    void shouldHideSubcategoriesWhenParentCategoryIsDeactivatedWithoutCascadingActiveFlag() {
        Categoria catAtiva = categoriaRepository.save(Categoria.builder()
                .usuario(user1)
                .nome("Despesas Casa Ativa")
                .tipo(CategoriaTipo.DESPESA)
                .ativo(true)
                .build());

        Subcategoria subAtiva = subcategoriaRepository.save(Subcategoria.builder()
                .categoria(catAtiva)
                .nome("Manutenção")
                .ativo(true)
                .build());

        entityManager.flush();

        // 1. Antes da desativação: subcategoria ativa é listada
        List<SubcategoriaResponseDTO> subs = subcategoriaService.listarSubcategorias(catAtiva.getId(), user1.getId());
        assertThat(subs).hasSize(1);
        assertThat(subs.get(0).nome()).isEqualTo("Manutenção");

        // 2. Desativa a categoria mãe
        categoriaService.desativarCategoria(catAtiva.getId(), user1.getId());
        entityManager.flush();
        entityManager.clear();

        // 3. Listagem retorna vazia (indisponibilidade para seleção)
        List<SubcategoriaResponseDTO> subsAposDesativacao = subcategoriaService.listarSubcategorias(catAtiva.getId(), user1.getId());
        assertThat(subsAposDesativacao).isEmpty();

        // 4. Preservação do registro: o campo ativo da subcategoria permanece true no banco
        Subcategoria subNoBanco = subcategoriaRepository.findById(subAtiva.getId()).orElseThrow();
        assertThat(subNoBanco.getAtivo()).isTrue();
    }

    @Test
    @DisplayName("4.1 Categoria mãe inativa: Criação de nova subcategoria em categoria inativa deve permanecer bloqueada")
    void shouldBlockSubcategoryCreationWhenMotherCategoryIsInactive() {
        Categoria catInativa = categoriaRepository.save(Categoria.builder()
                .usuario(user1)
                .nome("Categoria Desativada Previamente")
                .tipo(CategoriaTipo.DESPESA)
                .ativo(false)
                .build());
        entityManager.flush();

        assertThatThrownBy(() -> subcategoriaService.criarSubcategoria(
                catInativa.getId(),
                new SubcategoriaRequestDTO("Subcategoria Inválida"),
                user1.getId()
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Não é permitido adicionar subcategorias a uma categoria desativada.");
    }

    // ==========================================
    // 5. UNICIDADE PREVENTIVA (SERVICES)
    // ==========================================

    @Test
    @DisplayName("5. Validação preventiva no service: Unicidade case-insensitive inclusive com inativos (desativação não libera o nome)")
    void shouldEnforceCaseInsensitiveUniquenessEvenForDeactivatedRecordsViaService() {
        categoriaService.criarCategoria(new CategoriaRequestDTO("Custos Fixos", CategoriaTipo.DESPESA), user1);
        entityManager.flush();

        // Tentativa de duplicidade case-insensitive ativa
        assertThatThrownBy(() -> categoriaService.criarCategoria(new CategoriaRequestDTO("  custos fixos  ", CategoriaTipo.DESPESA), user1))
                .isInstanceOf(CategoriaAlreadyExistsException.class);

        // Desativa a categoria
        Categoria criada = categoriaRepository.findAll().stream()
                .filter(c -> user1.getId().equals(c.getUsuario() != null ? c.getUsuario().getId() : null))
                .filter(c -> "Custos Fixos".equalsIgnoreCase(c.getNome()))
                .findFirst().orElseThrow();

        categoriaService.desativarCategoria(criada.getId(), user1.getId());
        entityManager.flush();

        // Mesmo desativada, a unicidade preventiva deve impedir reutilizar o mesmo nome e tipo
        assertThatThrownBy(() -> categoriaService.criarCategoria(new CategoriaRequestDTO("custos fixos", CategoriaTipo.DESPESA), user1))
                .isInstanceOf(CategoriaAlreadyExistsException.class);
    }

    // ==========================================
    // 6. DESATIVAÇÃO LÓGICA PERSISTIDA
    // ==========================================

    @Test
    @DisplayName("6. Desativação lógica persistida: Registro permanece no banco com ativo = false sem exclusão física")
    void shouldPersistLogicalDeactivationWithoutPhysicalDeletion() {
        CategoriaResponseDTO criada = categoriaService.criarCategoria(
                new CategoriaRequestDTO("Categoria Temporaria", CategoriaTipo.DESPESA), user1
        );
        Long id = criada.id();
        entityManager.flush();

        categoriaService.desativarCategoria(id, user1.getId());
        entityManager.flush();
        entityManager.clear();

        Categoria categoriaNoBanco = categoriaRepository.findById(id).orElseThrow();
        assertThat(categoriaNoBanco.getAtivo()).isFalse();
    }

    // ==========================================
    // 7. AUTORIZAÇÃO NOS SERVICES (ISOLAMENTO E REGRAS DE NEGÓCIO)
    // ==========================================

    @Test
    @DisplayName("7. Autorização nos services: Deve validar isolamento entre usuários e proteção de recursos globais chamando diretamente os services")
    void shouldValidateServiceAuthorizationBetweenUsersAndGlobalProtection() {
        // Categoria global não pode ser alterada nem desativada pelo service
        Categoria global = categoriaRepository.findAll().stream()
                .filter(Categoria::isGlobal)
                .findFirst().orElseThrow();

        assertThatThrownBy(() -> categoriaService.atualizarCategoria(global.getId(), new CategoriaRequestDTO("Tentativa", CategoriaTipo.DESPESA), user1.getId()))
                .isInstanceOf(CategoriaGlobalModificationException.class);

        assertThatThrownBy(() -> categoriaService.desativarCategoria(global.getId(), user1.getId()))
                .isInstanceOf(CategoriaGlobalModificationException.class);

        // Não pode criar subcategoria em categoria global pelo service
        assertThatThrownBy(() -> subcategoriaService.criarSubcategoria(global.getId(), new SubcategoriaRequestDTO("Sub"), user1.getId()))
                .isInstanceOf(CategoriaGlobalModificationException.class);

        // User 2 cria categoria particular
        CategoriaResponseDTO catUser2 = categoriaService.criarCategoria(
                new CategoriaRequestDTO("Segredos User 2", CategoriaTipo.DESPESA), user2
        );

        // User 1 tenta acessar / alterar / desativar categoria de User 2 via service -> CategoriaNotFoundException (404)
        assertThatThrownBy(() -> categoriaService.buscarPorId(catUser2.id(), user1.getId()))
                .isInstanceOf(CategoriaNotFoundException.class);

        assertThatThrownBy(() -> categoriaService.atualizarCategoria(catUser2.id(), new CategoriaRequestDTO("Invasão", CategoriaTipo.DESPESA), user1.getId()))
                .isInstanceOf(CategoriaNotFoundException.class);

        assertThatThrownBy(() -> categoriaService.desativarCategoria(catUser2.id(), user1.getId()))
                .isInstanceOf(CategoriaNotFoundException.class);

        // User 1 tenta criar subcategoria na categoria de User 2
        assertThatThrownBy(() -> subcategoriaService.criarSubcategoria(catUser2.id(), new SubcategoriaRequestDTO("Sub Invasora"), user1.getId()))
                .isInstanceOf(CategoriaNotFoundException.class);
    }

    // ==========================================
    // 8. TESTES INTEGRADOS HTTP COM SEGURANÇA REAL (MOCKMVC + JWT + TWO USERS)
    // ==========================================

    @Test
    @DisplayName("8.1 HTTP Segurança Real: Requisições sem autenticação devem retornar 401 Unauthorized nas rotas oficiais")
    void shouldEnforceHttpAuthenticationOnCategoryAndSubcategoryEndpoints() throws Exception {
        // Rotas de categoria sem cabeçalho Authorization -> 401
        mockMvc.perform(get("/api/v1/categorias")
                        .contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/categorias/1")
                        .contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/categorias")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CategoriaRequestDTO("Anonima", CategoriaTipo.DESPESA))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(put("/api/v1/categorias/1")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CategoriaRequestDTO("Anonima", CategoriaTipo.DESPESA))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(delete("/api/v1/categorias/1")
                        .contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());

        // Rotas de subcategoria nas URLs oficiais aprovadas -> 401
        mockMvc.perform(get("/api/v1/categorias/1/subcategorias")
                        .contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/categorias/1/subcategorias")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubcategoriaRequestDTO("Anonima"))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(put("/api/v1/subcategorias/1")
                        .contextPath("/api/v1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubcategoriaRequestDTO("Anonima"))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(delete("/api/v1/subcategorias/1")
                        .contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("8.2 HTTP Segurança Real: Acesso autorizado aos próprios recursos via JWT nas rotas oficiais aprovadas")
    void shouldAllowAuthorizedUserToAccessAndManageOwnResourcesViaHttp() throws Exception {
        // 1. User 1 cria categoria particular: POST /api/v1/categorias
        String payloadCat = objectMapper.writeValueAsString(new CategoriaRequestDTO("Aluguel Mensal", CategoriaTipo.DESPESA));

        String responseCat = mockMvc.perform(post("/api/v1/categorias")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payloadCat))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.containsString("/api/v1/categorias/")))
                .andExpect(jsonPath("$.nome").value("Aluguel Mensal"))
                .andExpect(jsonPath("$.tipo").value("DESPESA"))
                .andExpect(jsonPath("$.global").value(false))
                .andReturn().getResponse().getContentAsString();

        CategoriaResponseDTO catCriada = objectMapper.readValue(responseCat, CategoriaResponseDTO.class);
        Long catId = catCriada.id();

        // 2. User 1 lista categorias: GET /api/v1/categorias
        mockMvc.perform(get("/api/v1/categorias")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.nome == 'Aluguel Mensal')]").exists())
                .andExpect(jsonPath("$[?(@.nome == 'Moradia')]").exists());

        // 3. User 1 obtém detalhes da própria categoria: GET /api/v1/categorias/{id}
        mockMvc.perform(get("/api/v1/categorias/" + catId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(catId))
                .andExpect(jsonPath("$.nome").value("Aluguel Mensal"));

        // 4. User 1 cria subcategoria na categoria mãe: POST /api/v1/categorias/{id}/subcategorias
        String payloadSub = objectMapper.writeValueAsString(new SubcategoriaRequestDTO("Condomínio"));

        String responseSub = mockMvc.perform(post("/api/v1/categorias/" + catId + "/subcategorias")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payloadSub))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.containsString("/api/v1/subcategorias/")))
                .andExpect(jsonPath("$.nome").value("Condomínio"))
                .andExpect(jsonPath("$.categoriaId").value(catId))
                .andReturn().getResponse().getContentAsString();

        SubcategoriaResponseDTO subCriada = objectMapper.readValue(responseSub, SubcategoriaResponseDTO.class);
        Long subId = subCriada.id();

        // 5. User 1 lista subcategorias da categoria mãe: GET /api/v1/categorias/{id}/subcategorias
        mockMvc.perform(get("/api/v1/categorias/" + catId + "/subcategorias")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(subId))
                .andExpect(jsonPath("$[0].nome").value("Condomínio"));

        // 6. User 1 atualiza a subcategoria: PUT /api/v1/subcategorias/{id}
        String payloadSubUpdate = objectMapper.writeValueAsString(new SubcategoriaRequestDTO("Condomínio e IPTU"));
        mockMvc.perform(put("/api/v1/subcategorias/" + subId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payloadSubUpdate))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(subId))
                .andExpect(jsonPath("$.nome").value("Condomínio e IPTU"));

        // 7. User 1 desativa a subcategoria: DELETE /api/v1/subcategorias/{id}
        mockMvc.perform(delete("/api/v1/subcategorias/" + subId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isNoContent());

        // 8. User 1 desativa a categoria: DELETE /api/v1/categorias/{id}
        mockMvc.perform(delete("/api/v1/categorias/" + catId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("8.3 HTTP Segurança Real: Bloqueio de acesso ou alteração de recursos particulares alheios (retorna 404)")
    void shouldBlockAccessAndModificationOfOtherUserPrivateResourcesViaHttp() throws Exception {
        // User 2 cria categoria particular e subcategoria
        Categoria catUser2 = categoriaRepository.save(Categoria.builder()
                .usuario(user2)
                .nome("Particular Exclusiva User 2")
                .tipo(CategoriaTipo.DESPESA)
                .ativo(true)
                .build());

        Subcategoria subUser2 = subcategoriaRepository.save(Subcategoria.builder()
                .categoria(catUser2)
                .nome("Sub User 2")
                .ativo(true)
                .build());
        entityManager.flush();

        Long idCatUser2 = catUser2.getId();
        Long idSubUser2 = subUser2.getId();

        // User 1 tenta acessar categoria de User 2 por ID -> 404 Not Found
        mockMvc.perform(get("/api/v1/categorias/" + idCatUser2)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isNotFound());

        // User 1 tenta atualizar categoria de User 2 -> 404 Not Found
        mockMvc.perform(put("/api/v1/categorias/" + idCatUser2)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CategoriaRequestDTO("Invasão", CategoriaTipo.DESPESA))))
                .andExpect(status().isNotFound());

        // User 1 tenta desativar categoria de User 2 -> 404 Not Found
        mockMvc.perform(delete("/api/v1/categorias/" + idCatUser2)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isNotFound());

        // User 1 tenta listar subcategorias da categoria de User 2: GET /api/v1/categorias/{id}/subcategorias -> 404 Not Found
        mockMvc.perform(get("/api/v1/categorias/" + idCatUser2 + "/subcategorias")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isNotFound());

        // User 1 tenta criar subcategoria na categoria de User 2: POST /api/v1/categorias/{id}/subcategorias -> 404 Not Found
        mockMvc.perform(post("/api/v1/categorias/" + idCatUser2 + "/subcategorias")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubcategoriaRequestDTO("Sub Invasora"))))
                .andExpect(status().isNotFound());

        // User 1 tenta alterar subcategoria de User 2: PUT /api/v1/subcategorias/{id} -> 404 Not Found
        mockMvc.perform(put("/api/v1/subcategorias/" + idSubUser2)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubcategoriaRequestDTO("Sub Alterada"))))
                .andExpect(status().isNotFound());

        // User 1 tenta desativar subcategoria de User 2: DELETE /api/v1/subcategorias/{id} -> 404 Not Found
        mockMvc.perform(delete("/api/v1/subcategorias/" + idSubUser2)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("8.4 HTTP Segurança Real: Bloqueio de alteração ou criação de subcategorias em categorias globais (retorna 403)")
    void shouldBlockModificationOfGlobalCategoriesViaHttp() throws Exception {
        // Encontra uma categoria global do seed
        Categoria global = categoriaRepository.findAll().stream()
                .filter(Categoria::isGlobal)
                .findFirst().orElseThrow();

        Long globalId = global.getId();

        // User 1 tenta atualizar categoria global: PUT /api/v1/categorias/{id} -> 403 Forbidden
        mockMvc.perform(put("/api/v1/categorias/" + globalId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CategoriaRequestDTO("Global Alterada", CategoriaTipo.DESPESA))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Categorias do sistema são somente-leitura e não podem ser alteradas."));

        // User 1 tenta desativar categoria global: DELETE /api/v1/categorias/{id} -> 403 Forbidden
        mockMvc.perform(delete("/api/v1/categorias/" + globalId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Categorias do sistema são somente-leitura e não podem ser desativadas."));

        // User 1 tenta criar subcategoria em categoria global: POST /api/v1/categorias/{id}/subcategorias -> 403 Forbidden
        mockMvc.perform(post("/api/v1/categorias/" + globalId + "/subcategorias")
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubcategoriaRequestDTO("Sub em Global"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Não é permitido criar subcategorias em categorias do sistema."));
    }

    @Test
    @DisplayName("8.5 HTTP Segurança Real: Cobertura HTTP de subcategorias globais - fixture exclusiva de teste com PUT e DELETE bloqueados (retorna 403)")
    void shouldBlockModificationAndDeactivationOfGlobalSubcategoryViaHttp() throws Exception {
        // Encontra uma categoria global do seed
        Categoria global = categoriaRepository.findAll().stream()
                .filter(Categoria::isGlobal)
                .findFirst().orElseThrow();

        // Cria uma fixture exclusiva de subcategoria sob a categoria global (sem alterar o seed de produção)
        Subcategoria subcategoriaGlobalFixture = subcategoriaRepository.save(Subcategoria.builder()
                .categoria(global)
                .nome("Subcategoria Global Exclusiva Teste")
                .ativo(true)
                .build());
        entityManager.flush();

        Long subGlobalId = subcategoriaGlobalFixture.getId();

        // 1. User 1 autenticado tenta atualizar subcategoria de categoria global: PUT /api/v1/subcategorias/{id} -> 403 Forbidden
        mockMvc.perform(put("/api/v1/subcategorias/" + subGlobalId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubcategoriaRequestDTO("Tentativa Update Global"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Não é permitido alterar subcategorias de categorias do sistema."));

        // 2. User 1 autenticado tenta desativar subcategoria de categoria global: DELETE /api/v1/subcategorias/{id} -> 403 Forbidden
        mockMvc.perform(delete("/api/v1/subcategorias/" + subGlobalId)
                        .contextPath("/api/v1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUser1))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Não é permitido desativar subcategorias de categorias do sistema."));
    }
}
