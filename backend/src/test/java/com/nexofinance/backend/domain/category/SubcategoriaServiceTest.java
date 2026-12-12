package com.nexofinance.backend.domain.category;

import com.nexofinance.backend.domain.category.dto.SubcategoriaRequestDTO;
import com.nexofinance.backend.domain.category.dto.SubcategoriaResponseDTO;
import com.nexofinance.backend.domain.category.exception.CategoriaGlobalModificationException;
import com.nexofinance.backend.domain.category.exception.CategoriaNotFoundException;
import com.nexofinance.backend.domain.category.exception.SubcategoriaAlreadyExistsException;
import com.nexofinance.backend.domain.category.exception.SubcategoriaNotFoundException;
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
class SubcategoriaServiceTest {

    @Mock
    private SubcategoriaRepository subcategoriaRepository;

    @Mock
    private CategoriaRepository categoriaRepository;

    @InjectMocks
    private SubcategoriaService subcategoriaService;

    private User user1;
    private User user2;
    private Categoria catGlobal;
    private Categoria catUser1;
    private Categoria catUser1Inativa;
    private Subcategoria sub1;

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
                .nome("Moradia Particular")
                .tipo(CategoriaTipo.DESPESA)
                .ativo(true)
                .build();

        catUser1Inativa = Categoria.builder()
                .id(201L)
                .usuario(user1)
                .nome("Categoria Antiga Inativa")
                .tipo(CategoriaTipo.DESPESA)
                .ativo(false)
                .build();

        sub1 = Subcategoria.builder()
                .id(300L)
                .categoria(catUser1)
                .nome("Condomínio")
                .ativo(true)
                .build();
    }

    @Test
    @DisplayName("Deve listar subcategorias ativas de categoria acessível")
    void shouldListActiveSubcategoriesForAccessibleCategory() {
        when(categoriaRepository.findById(200L)).thenReturn(Optional.of(catUser1));
        when(subcategoriaRepository.findAtivasByCategoriaId(200L)).thenReturn(List.of(sub1));

        List<SubcategoriaResponseDTO> result = subcategoriaService.listarSubcategorias(200L, 1L);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).nome()).isEqualTo("Condomínio");
        assertThat(result.get(0).categoriaId()).isEqualTo(200L);
    }

    @Test
    @DisplayName("Deve retornar lista vazia ao listar subcategorias de categoria desativada")
    void shouldReturnEmptyListWhenCategoryIsDeactivated() {
        when(categoriaRepository.findById(201L)).thenReturn(Optional.of(catUser1Inativa));

        List<SubcategoriaResponseDTO> result = subcategoriaService.listarSubcategorias(201L, 1L);

        assertThat(result).isEmpty();
        verify(subcategoriaRepository, never()).findAtivasByCategoriaId(any());
    }

    @Test
    @DisplayName("Deve bloquear listagem de subcategorias de categoria particular alheia")
    void shouldBlockListingSubcategoriesOfAnotherUserCategory() {
        when(categoriaRepository.findById(200L)).thenReturn(Optional.of(catUser1));

        assertThatThrownBy(() -> subcategoriaService.listarSubcategorias(200L, 2L))
                .isInstanceOf(CategoriaNotFoundException.class);
    }

    @Test
    @DisplayName("Deve criar subcategoria em categoria particular do usuário com sucesso")
    void shouldCreateSubcategoryInUserCategorySuccessfully() {
        SubcategoriaRequestDTO request = new SubcategoriaRequestDTO("Energia Elétrica");

        when(categoriaRepository.findById(200L)).thenReturn(Optional.of(catUser1));
        when(subcategoriaRepository.existsByCategoriaIdAndNomeIgnoreCase(200L, "Energia Elétrica")).thenReturn(false);
        when(subcategoriaRepository.save(any(Subcategoria.class))).thenAnswer(invocation -> {
            Subcategoria s = invocation.getArgument(0);
            s.setId(301L);
            return s;
        });

        SubcategoriaResponseDTO response = subcategoriaService.criarSubcategoria(200L, request, 1L);

        assertThat(response.id()).isEqualTo(301L);
        assertThat(response.nome()).isEqualTo("Energia Elétrica");
        assertThat(response.categoriaId()).isEqualTo(200L);
        assertThat(response.ativo()).isTrue();
    }

    @Test
    @DisplayName("Deve bloquear criação de subcategoria em categoria global retornando CategoriaGlobalModificationException (403)")
    void shouldBlockCreatingSubcategoryInGlobalCategory() {
        SubcategoriaRequestDTO request = new SubcategoriaRequestDTO("Restaurante");

        when(categoriaRepository.findById(100L)).thenReturn(Optional.of(catGlobal));

        assertThatThrownBy(() -> subcategoriaService.criarSubcategoria(100L, request, 1L))
                .isInstanceOf(CategoriaGlobalModificationException.class)
                .hasMessageContaining("Não é permitido criar subcategorias em categorias do sistema");

        verify(subcategoriaRepository, never()).save(any());
    }

    @Test
    @DisplayName("Deve bloquear criação de subcategoria em categoria de outro usuário")
    void shouldBlockCreatingSubcategoryInAnotherUserCategory() {
        SubcategoriaRequestDTO request = new SubcategoriaRequestDTO("Tentativa");

        when(categoriaRepository.findById(200L)).thenReturn(Optional.of(catUser1));

        assertThatThrownBy(() -> subcategoriaService.criarSubcategoria(200L, request, 2L))
                .isInstanceOf(CategoriaNotFoundException.class);

        verify(subcategoriaRepository, never()).save(any());
    }

    @Test
    @DisplayName("Deve rejeitar criação de subcategoria em categoria desativada (400)")
    void shouldRejectCreatingSubcategoryInDeactivatedCategory() {
        SubcategoriaRequestDTO request = new SubcategoriaRequestDTO("Nova Sub");

        when(categoriaRepository.findById(201L)).thenReturn(Optional.of(catUser1Inativa));

        assertThatThrownBy(() -> subcategoriaService.criarSubcategoria(201L, request, 1L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("categoria desativada");

        verify(subcategoriaRepository, never()).save(any());
    }

    @Test
    @DisplayName("Deve rejeitar criação de subcategoria com nome duplicado na mesma categoria")
    void shouldRejectDuplicateSubcategoryInSameCategory() {
        SubcategoriaRequestDTO request = new SubcategoriaRequestDTO("Condomínio");

        when(categoriaRepository.findById(200L)).thenReturn(Optional.of(catUser1));
        when(subcategoriaRepository.existsByCategoriaIdAndNomeIgnoreCase(200L, "Condomínio")).thenReturn(true);

        assertThatThrownBy(() -> subcategoriaService.criarSubcategoria(200L, request, 1L))
                .isInstanceOf(SubcategoriaAlreadyExistsException.class)
                .hasMessageContaining("Condomínio");

        verify(subcategoriaRepository, never()).save(any());
    }

    @Test
    @DisplayName("Deve atualizar subcategoria particular com sucesso")
    void shouldUpdateParticularSubcategorySuccessfully() {
        SubcategoriaRequestDTO request = new SubcategoriaRequestDTO("Taxa de Condomínio");

        when(subcategoriaRepository.findByIdWithCategoria(300L)).thenReturn(Optional.of(sub1));
        when(subcategoriaRepository.existsByCategoriaIdAndNomeIgnoreCaseAndIdNot(200L, "Taxa de Condomínio", 300L))
                .thenReturn(false);
        when(subcategoriaRepository.save(any(Subcategoria.class))).thenAnswer(invocation -> invocation.getArgument(0));

        SubcategoriaResponseDTO response = subcategoriaService.atualizarSubcategoria(300L, request, 1L);

        assertThat(response.nome()).isEqualTo("Taxa de Condomínio");
        assertThat(sub1.getNome()).isEqualTo("Taxa de Condomínio");
    }

    @Test
    @DisplayName("Deve bloquear atualização de subcategoria vinculada a categoria global")
    void shouldBlockUpdateOfSubcategoryInGlobalCategory() {
        Subcategoria subGlobal = Subcategoria.builder()
                .id(302L)
                .categoria(catGlobal)
                .nome("Sub Global")
                .ativo(true)
                .build();

        SubcategoriaRequestDTO request = new SubcategoriaRequestDTO("Tentativa Update");

        when(subcategoriaRepository.findByIdWithCategoria(302L)).thenReturn(Optional.of(subGlobal));

        assertThatThrownBy(() -> subcategoriaService.atualizarSubcategoria(302L, request, 1L))
                .isInstanceOf(CategoriaGlobalModificationException.class);

        verify(subcategoriaRepository, never()).save(any());
    }

    @Test
    @DisplayName("Deve bloquear atualização de subcategoria de outro usuário")
    void shouldBlockUpdateOfAnotherUserSubcategory() {
        SubcategoriaRequestDTO request = new SubcategoriaRequestDTO("Tentativa");

        when(subcategoriaRepository.findByIdWithCategoria(300L)).thenReturn(Optional.of(sub1));

        assertThatThrownBy(() -> subcategoriaService.atualizarSubcategoria(300L, request, 2L))
                .isInstanceOf(SubcategoriaNotFoundException.class);

        verify(subcategoriaRepository, never()).save(any());
    }

    @Test
    @DisplayName("Deve desativar logicamente subcategoria sem exclusão física")
    void shouldDeactivateSubcategoryLogically() {
        when(subcategoriaRepository.findByIdWithCategoria(300L)).thenReturn(Optional.of(sub1));

        subcategoriaService.desativarSubcategoria(300L, 1L);

        assertThat(sub1.getAtivo()).isFalse();
        verify(subcategoriaRepository).save(sub1);
        verify(subcategoriaRepository, never()).delete(any());
    }

    @Test
    @DisplayName("Deve bloquear desativação de subcategoria em categoria global")
    void shouldBlockDeactivationOfSubcategoryInGlobalCategory() {
        Subcategoria subGlobal = Subcategoria.builder()
                .id(303L)
                .categoria(catGlobal)
                .nome("Sub Global")
                .ativo(true)
                .build();

        when(subcategoriaRepository.findByIdWithCategoria(303L)).thenReturn(Optional.of(subGlobal));

        assertThatThrownBy(() -> subcategoriaService.desativarSubcategoria(303L, 1L))
                .isInstanceOf(CategoriaGlobalModificationException.class);

        verify(subcategoriaRepository, never()).save(any());
    }
}
