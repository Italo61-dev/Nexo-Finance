package com.nexofinance.backend.domain.category;

import com.nexofinance.backend.domain.category.dto.CategoryRequestDTO;
import com.nexofinance.backend.domain.category.dto.CategoryResponseDTO;
import com.nexofinance.backend.domain.category.exception.CategoryAlreadyExistsException;
import com.nexofinance.backend.domain.category.exception.CategoryNotFoundException;
import com.nexofinance.backend.domain.category.exception.GlobalCategoryModificationException;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CategoryServiceTest {

    @Mock
    private CategoryRepository categoryRepository;

    @InjectMocks
    private CategoryService categoryService;

    private User user1;
    private User user2;
    private Category globalCategory;
    private Category user1Category;

    @BeforeEach
    void setUp() {
        user1 = User.builder()
                .id(1L)
                .name("User One")
                .email("user1@test.com")
                .role(Role.ROLE_USER)
                .active(true)
                .build();

        user2 = User.builder()
                .id(2L)
                .name("User Two")
                .email("user2@test.com")
                .role(Role.ROLE_USER)
                .active(true)
                .build();

        globalCategory = Category.builder()
                .id(100L)
                .user(null)
                .name("Alimentação")
                .type(CategoryType.EXPENSE)
                .active(true)
                .build();

        user1Category = Category.builder()
                .id(200L)
                .user(user1)
                .name("Side Projects")
                .type(CategoryType.INCOME)
                .active(true)
                .build();
    }

    @Test
    @DisplayName("Should list active user and system global categories")
    void shouldListActiveUserAndGlobalCategories() {
        when(categoryRepository.findAvailableByUserIdAndType(1L, null))
                .thenReturn(List.of(globalCategory, user1Category));

        List<CategoryResponseDTO> result = categoryService.listCategories(1L, null);

        assertThat(result).hasSize(2);
        assertThat(result.get(0).name()).isEqualTo("Alimentação");
        assertThat(result.get(0).global()).isTrue();
        assertThat(result.get(1).name()).isEqualTo("Side Projects");
        assertThat(result.get(1).global()).isFalse();
        assertThat(result.get(1).userId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("Should find category by ID for the owning user")
    void shouldFindCategoryByIdForOwnUser() {
        when(categoryRepository.findById(200L)).thenReturn(Optional.of(user1Category));

        CategoryResponseDTO result = categoryService.findById(200L, 1L);

        assertThat(result.id()).isEqualTo(200L);
        assertThat(result.name()).isEqualTo("Side Projects");
    }

    @Test
    @DisplayName("Should find global category by ID")
    void shouldFindCategoryByIdForGlobalCategory() {
        when(categoryRepository.findById(100L)).thenReturn(Optional.of(globalCategory));

        CategoryResponseDTO result = categoryService.findById(100L, 1L);

        assertThat(result.id()).isEqualTo(100L);
        assertThat(result.global()).isTrue();
    }

    @Test
    @DisplayName("Should throw CategoryNotFoundException when accessing another user's category")
    void shouldThrowNotFoundWhenAccessingAnotherUserCategory() {
        when(categoryRepository.findById(200L)).thenReturn(Optional.of(user1Category));

        assertThatThrownBy(() -> categoryService.findById(200L, 2L))
                .isInstanceOf(CategoryNotFoundException.class)
                .hasMessageContaining("200");
    }

    @Test
    @DisplayName("Should create private category linked to authenticated user")
    void shouldCreatePrivateCategorySuccessfully() {
        CategoryRequestDTO request = new CategoryRequestDTO("Freelance", CategoryType.INCOME);

        when(categoryRepository.existsByUserIdAndNameIgnoreCaseAndType(1L, "Freelance", CategoryType.INCOME))
                .thenReturn(false);
        when(categoryRepository.save(any(Category.class))).thenAnswer(invocation -> {
            Category saved = invocation.getArgument(0);
            saved.setId(201L);
            return saved;
        });

        CategoryResponseDTO response = categoryService.createCategory(request, user1);

        assertThat(response.id()).isEqualTo(201L);
        assertThat(response.name()).isEqualTo("Freelance");
        assertThat(response.type()).isEqualTo(CategoryType.INCOME);
        assertThat(response.userId()).isEqualTo(1L);
        assertThat(response.global()).isFalse();
        assertThat(response.active()).isTrue();
    }

    @Test
    @DisplayName("Should reject duplicate category creation for the same user and type")
    void shouldRejectDuplicateCategoryCreationForSameUserAndType() {
        CategoryRequestDTO request = new CategoryRequestDTO("Side Projects", CategoryType.INCOME);

        when(categoryRepository.existsByUserIdAndNameIgnoreCaseAndType(1L, "Side Projects", CategoryType.INCOME))
                .thenReturn(true);

        assertThatThrownBy(() -> categoryService.createCategory(request, user1))
                .isInstanceOf(CategoryAlreadyExistsException.class)
                .hasMessageContaining("Side Projects");

        verify(categoryRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should reject blank category name")
    void shouldRejectBlankCategoryName() {
        CategoryRequestDTO request = new CategoryRequestDTO("   ", CategoryType.INCOME);

        assertThatThrownBy(() -> categoryService.createCategory(request, user1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("não pode estar em branco");

        verify(categoryRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should update private category successfully")
    void shouldUpdatePrivateCategorySuccessfully() {
        CategoryRequestDTO request = new CategoryRequestDTO("Consulting", CategoryType.INCOME);

        when(categoryRepository.findById(200L)).thenReturn(Optional.of(user1Category));
        when(categoryRepository.existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(1L, "Consulting", CategoryType.INCOME, 200L))
                .thenReturn(false);
        when(categoryRepository.save(any(Category.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CategoryResponseDTO response = categoryService.updateCategory(200L, request, 1L);

        assertThat(response.name()).isEqualTo("Consulting");
        assertThat(user1Category.getName()).isEqualTo("Consulting");
    }

    @Test
    @DisplayName("Should block updating a global category with GlobalCategoryModificationException (403)")
    void shouldBlockUpdateOfGlobalCategory() {
        CategoryRequestDTO request = new CategoryRequestDTO("Modified Food", CategoryType.EXPENSE);

        when(categoryRepository.findById(100L)).thenReturn(Optional.of(globalCategory));

        assertThatThrownBy(() -> categoryService.updateCategory(100L, request, 1L))
                .isInstanceOf(GlobalCategoryModificationException.class)
                .hasMessageContaining("Categorias do sistema são somente-leitura");

        verify(categoryRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should block updating another user's private category with CategoryNotFoundException")
    void shouldBlockUpdateOfAnotherUserCategory() {
        CategoryRequestDTO request = new CategoryRequestDTO("Unauthorized", CategoryType.INCOME);

        when(categoryRepository.findById(200L)).thenReturn(Optional.of(user1Category));

        assertThatThrownBy(() -> categoryService.updateCategory(200L, request, 2L))
                .isInstanceOf(CategoryNotFoundException.class);

        verify(categoryRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should block deactivating a global category with GlobalCategoryModificationException (403)")
    void shouldBlockDeactivationOfGlobalCategory() {
        when(categoryRepository.findById(100L)).thenReturn(Optional.of(globalCategory));

        assertThatThrownBy(() -> categoryService.deactivateCategory(100L, 1L))
                .isInstanceOf(GlobalCategoryModificationException.class)
                .hasMessageContaining("Categorias do sistema são somente-leitura");

        verify(categoryRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should block deactivating another user's category with CategoryNotFoundException")
    void shouldBlockDeactivationOfAnotherUserCategory() {
        when(categoryRepository.findById(200L)).thenReturn(Optional.of(user1Category));

        assertThatThrownBy(() -> categoryService.deactivateCategory(200L, 2L))
                .isInstanceOf(CategoryNotFoundException.class);

        verify(categoryRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should logically deactivate private category without physical deletion")
    void shouldDeactivatePrivateCategoryLogically() {
        when(categoryRepository.findById(200L)).thenReturn(Optional.of(user1Category));

        categoryService.deactivateCategory(200L, 1L);

        assertThat(user1Category.getActive()).isFalse();
        verify(categoryRepository).save(user1Category);
        verify(categoryRepository, never()).delete(any());
    }
}
