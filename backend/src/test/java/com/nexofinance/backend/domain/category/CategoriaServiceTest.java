package com.nexofinance.backend.domain.category;

import com.nexofinance.backend.domain.category.dto.CategoriaRequestDTO;
import com.nexofinance.backend.domain.category.dto.CategoriaResponseDTO;
import com.nexofinance.backend.domain.category.exception.CategoriaAlreadyExistsException;
import com.nexofinance.backend.domain.category.exception.CategoriaGlobalModificationException;
import com.nexofinance.backend.domain.category.exception.CategoriaNotFoundException;
import com.nexofinance.backend.domain.user.Role;
import com.nexofinance.backend.domain.user.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CategoriaServiceTest {

    @Mock
    private CategoriaRepository categoriaRepository;

    @InjectMocks
    private CategoriaService categoriaService;

    private User user1;
    private User user2;
    private Categoria catGlobal;
    private Categoria catUser1;

    @BeforeEach
    void setUp() {
        user1 = User.builder()
                .id(1L)
                .name("Usuario Um")
                .email("user1@test.com")
                .role(Role.ROLE_USER)
                .active(true)
                .build();

        user2 = User.builder()
                .id(2L)
                .name("Usuario Dois")
                .email("user2@test.com")
                .role(Role.ROLE_USER)
                .active(true)
                .build();

        catGlobal = Categoria.builder()
                .id(100L)
                .usuario(null)
                .nome("Alimentação")
                .tipo(CategoriaTipo.DESPESA)
                .ativo(true)
                .build();

        catUser1 = Categoria.builder()
                .id(200L)
                .usuario(user1)
                .nome("Projetos Extras")
                .tipo(CategoriaTipo.RECEITA)
                .ativo(true)
                .build();
    }

    @Test
    @DisplayName("Deve listar categorias ativas do usuário e globais do sistema")
    void shouldListActiveUserAndGlobalCategories() {
        when(categoriaRepository.findDisponiveisByUsuarioIdAndTipo(1L, null))
                .thenReturn(List.of(catGlobal, catUser1));

        List<CategoriaResponseDTO> result = categoriaService.listarCategorias(1L, null);

        assertThat(result).hasSize(2);
        assertThat(result.get(0).nome()).isEqualTo("Alimentação");
        assertThat(result.get(0).global()).isTrue();
        assertThat(result.get(1).nome()).isEqualTo("Projetos Extras");
        assertThat(result.get(1).global()).isFalse();
        assertThat(result.get(1).usuarioId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("Deve buscar categoria por ID com sucesso para categoria do próprio usuário")
    void shouldFindCategoryByIdForOwnUser() {
        when(categoriaRepository.findById(200L)).thenReturn(Optional.of(catUser1));

        CategoriaResponseDTO result = categoriaService.buscarPorId(200L, 1L);

        assertThat(result.id()).isEqualTo(200L);
        assertThat(result.nome()).isEqualTo("Projetos Extras");
    }

    @Test
    @DisplayName("Deve buscar categoria por ID com sucesso para categoria global")
    void shouldFindCategoryByIdForGlobalCategory() {
        when(categoriaRepository.findById(100L)).thenReturn(Optional.of(catGlobal));

        CategoriaResponseDTO result = categoriaService.buscarPorId(100L, 1L);

        assertThat(result.id()).isEqualTo(100L);
        assertThat(result.global()).isTrue();
    }

    @Test
    @DisplayName("Deve lançar CategoriaNotFoundException ao tentar buscar categoria de outro usuário")
    void shouldThrowNotFoundWhenAccessingAnotherUserCategory() {
        when(categoriaRepository.findById(200L)).thenReturn(Optional.of(catUser1));

        assertThatThrownBy(() -> categoriaService.buscarPorId(200L, 2L))
                .isInstanceOf(CategoriaNotFoundException.class)
                .hasMessageContaining("200");
    }

    @Test
    @DisplayName("Deve criar categoria particular com sucesso vinculada ao usuário autenticado")
    void shouldCreateParticularCategorySuccessfully() {
        CategoriaRequestDTO request = new CategoriaRequestDTO("Freelance", CategoriaTipo.RECEITA);

        when(categoriaRepository.existsByUsuarioIdAndNomeIgnoreCaseAndTipo(1L, "Freelance", CategoriaTipo.RECEITA))
                .thenReturn(false);
        when(categoriaRepository.save(any(Categoria.class))).thenAnswer(invocation -> {
            Categoria saved = invocation.getArgument(0);
            saved.setId(201L);
            return saved;
        });

        CategoriaResponseDTO response = categoriaService.criarCategoria(request, user1);

        assertThat(response.id()).isEqualTo(201L);
        assertThat(response.nome()).isEqualTo("Freelance");
        assertThat(response.tipo()).isEqualTo(CategoriaTipo.RECEITA);
        assertThat(response.usuarioId()).isEqualTo(1L);
        assertThat(response.global()).isFalse();
        assertThat(response.ativo()).isTrue();
    }

    @Test
    @DisplayName("Deve rejeitar criação de categoria com nome duplicado para o mesmo usuário e tipo")
    void shouldRejectDuplicateCategoryCreationForSameUserAndType() {
        CategoriaRequestDTO request = new CategoriaRequestDTO("Projetos Extras", CategoriaTipo.RECEITA);

        when(categoriaRepository.existsByUsuarioIdAndNomeIgnoreCaseAndTipo(1L, "Projetos Extras", CategoriaTipo.RECEITA))
                .thenReturn(true);

        assertThatThrownBy(() -> categoriaService.criarCategoria(request, user1))
                .isInstanceOf(CategoriaAlreadyExistsException.class)
                .hasMessageContaining("Projetos Extras");

        verify(categoriaRepository, never()).save(any());
    }

    @Test
    @DisplayName("Deve rejeitar criação de categoria com nome em branco")
    void shouldRejectBlankCategoryName() {
        CategoriaRequestDTO request = new CategoriaRequestDTO("   ", CategoriaTipo.RECEITA);

        assertThatThrownBy(() -> categoriaService.criarCategoria(request, user1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("não pode estar em branco");

        verify(categoriaRepository, never()).save(any());
    }

    @Test
    @DisplayName("Deve atualizar categoria particular com sucesso")
    void shouldUpdateParticularCategorySuccessfully() {
        CategoriaRequestDTO request = new CategoriaRequestDTO("Consultorias", CategoriaTipo.RECEITA);

        when(categoriaRepository.findById(200L)).thenReturn(Optional.of(catUser1));
        when(categoriaRepository.existsByUsuarioIdAndNomeIgnoreCaseAndTipoAndIdNot(1L, "Consultorias", CategoriaTipo.RECEITA, 200L))
                .thenReturn(false);
        when(categoriaRepository.save(any(Categoria.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CategoriaResponseDTO response = categoriaService.atualizarCategoria(200L, request, 1L);

        assertThat(response.nome()).isEqualTo("Consultorias");
        assertThat(catUser1.getNome()).isEqualTo("Consultorias");
    }

    @Test
    @DisplayName("Deve bloquear atualização de categoria global retornando CategoriaGlobalModificationException (403)")
    void shouldBlockUpdateOfGlobalCategory() {
        CategoriaRequestDTO request = new CategoriaRequestDTO("Nova Alimentação", CategoriaTipo.DESPESA);

        when(categoriaRepository.findById(100L)).thenReturn(Optional.of(catGlobal));

        assertThatThrownBy(() -> categoriaService.atualizarCategoria(100L, request, 1L))
                .isInstanceOf(CategoriaGlobalModificationException.class)
                .hasMessageContaining("Categorias do sistema são somente-leitura");

        verify(categoriaRepository, never()).save(any());
    }

    @Test
    @DisplayName("Deve bloquear atualização de categoria particular alheia retornando CategoriaNotFoundException")
    void shouldBlockUpdateOfAnotherUserCategory() {
        CategoriaRequestDTO request = new CategoriaRequestDTO("Hacker", CategoriaTipo.RECEITA);

        when(categoriaRepository.findById(200L)).thenReturn(Optional.of(catUser1));

        assertThatThrownBy(() -> categoriaService.atualizarCategoria(200L, request, 2L))
                .isInstanceOf(CategoriaNotFoundException.class);

        verify(categoriaRepository, never()).save(any());
    }

    @Test
    @DisplayName("Deve bloquear desativação de categoria global retornando CategoriaGlobalModificationException (403)")
    void shouldBlockDeactivationOfGlobalCategory() {
        when(categoriaRepository.findById(100L)).thenReturn(Optional.of(catGlobal));

        assertThatThrownBy(() -> categoriaService.desativarCategoria(100L, 1L))
                .isInstanceOf(CategoriaGlobalModificationException.class)
                .hasMessageContaining("Categorias do sistema são somente-leitura");

        verify(categoriaRepository, never()).save(any());
    }

    @Test
    @DisplayName("Deve bloquear desativação de categoria alheia retornando CategoriaNotFoundException")
    void shouldBlockDeactivationOfAnotherUserCategory() {
        when(categoriaRepository.findById(200L)).thenReturn(Optional.of(catUser1));

        assertThatThrownBy(() -> categoriaService.desativarCategoria(200L, 2L))
                .isInstanceOf(CategoriaNotFoundException.class);

        verify(categoriaRepository, never()).save(any());
    }

    @Test
    @DisplayName("Deve desativar logicamente categoria particular sem exclusão física")
    void shouldDeactivateParticularCategoryLogically() {
        when(categoriaRepository.findById(200L)).thenReturn(Optional.of(catUser1));

        categoriaService.desativarCategoria(200L, 1L);

        assertThat(catUser1.getAtivo()).isFalse();
        verify(categoriaRepository).save(catUser1);
        verify(categoriaRepository, never()).delete(any());
    }
}
