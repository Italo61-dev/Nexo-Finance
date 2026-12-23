package com.nexofinance.backend.domain.category;

import com.nexofinance.backend.domain.category.dto.SubcategoryRequestDTO;
import com.nexofinance.backend.domain.category.dto.SubcategoryResponseDTO;
import com.nexofinance.backend.domain.category.exception.CategoryNotFoundException;
import com.nexofinance.backend.domain.category.exception.GlobalCategoryModificationException;
import com.nexofinance.backend.domain.category.exception.SubcategoryAlreadyExistsException;
import com.nexofinance.backend.domain.category.exception.SubcategoryNotFoundException;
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
class SubcategoryServiceTest {

    @Mock
    private SubcategoryRepository subcategoryRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @InjectMocks
    private SubcategoryService subcategoryService;

    private User user1;
    private User user2;
    private Category globalCategory;
    private Category user1Category;
    private Category user1InactiveCategory;
    private Subcategory subcategory1;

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
                .name("Private Housing")
                .type(CategoryType.EXPENSE)
                .active(true)
                .build();

        user1InactiveCategory = Category.builder()
                .id(201L)
                .user(user1)
                .name("Legacy Inactive Category")
                .type(CategoryType.EXPENSE)
                .active(false)
                .build();

        subcategory1 = Subcategory.builder()
                .id(300L)
                .category(user1Category)
                .name("HOA Fee")
                .active(true)
                .build();
    }

    @Test
    @DisplayName("Should list active subcategories for an accessible category")
    void shouldListActiveSubcategoriesForAccessibleCategory() {
        when(categoryRepository.findById(200L)).thenReturn(Optional.of(user1Category));
        when(subcategoryRepository.findActiveByCategoryId(200L)).thenReturn(List.of(subcategory1));

        List<SubcategoryResponseDTO> result = subcategoryService.listSubcategories(200L, 1L);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).name()).isEqualTo("HOA Fee");
        assertThat(result.get(0).categoryId()).isEqualTo(200L);
    }

    @Test
    @DisplayName("Should return empty list when parent category is deactivated")
    void shouldReturnEmptyListWhenCategoryIsDeactivated() {
        when(categoryRepository.findById(201L)).thenReturn(Optional.of(user1InactiveCategory));

        List<SubcategoryResponseDTO> result = subcategoryService.listSubcategories(201L, 1L);

        assertThat(result).isEmpty();
        verify(subcategoryRepository, never()).findActiveByCategoryId(any());
    }

    @Test
    @DisplayName("Should block listing subcategories of another user's private category")
    void shouldBlockListingSubcategoriesOfAnotherUserCategory() {
        when(categoryRepository.findById(200L)).thenReturn(Optional.of(user1Category));

        assertThatThrownBy(() -> subcategoryService.listSubcategories(200L, 2L))
                .isInstanceOf(CategoryNotFoundException.class);
    }

    @Test
    @DisplayName("Should create subcategory under user's private category")
    void shouldCreateSubcategoryInUserCategorySuccessfully() {
        SubcategoryRequestDTO request = new SubcategoryRequestDTO("Electricity");

        when(categoryRepository.findById(200L)).thenReturn(Optional.of(user1Category));
        when(subcategoryRepository.existsByCategoryIdAndNameIgnoreCase(200L, "Electricity")).thenReturn(false);
        when(subcategoryRepository.save(any(Subcategory.class))).thenAnswer(invocation -> {
            Subcategory s = invocation.getArgument(0);
            s.setId(301L);
            return s;
        });

        SubcategoryResponseDTO response = subcategoryService.createSubcategory(200L, request, 1L);

        assertThat(response.id()).isEqualTo(301L);
        assertThat(response.name()).isEqualTo("Electricity");
        assertThat(response.categoryId()).isEqualTo(200L);
        assertThat(response.active()).isTrue();
    }

    @Test
    @DisplayName("Should block creating subcategory under global category with GlobalCategoryModificationException (403)")
    void shouldBlockCreatingSubcategoryInGlobalCategory() {
        SubcategoryRequestDTO request = new SubcategoryRequestDTO("Restaurant");

        when(categoryRepository.findById(100L)).thenReturn(Optional.of(globalCategory));

        assertThatThrownBy(() -> subcategoryService.createSubcategory(100L, request, 1L))
                .isInstanceOf(GlobalCategoryModificationException.class)
                .hasMessageContaining("Não é permitido criar subcategorias em categorias do sistema");

        verify(subcategoryRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should block creating subcategory under another user's category")
    void shouldBlockCreatingSubcategoryInAnotherUserCategory() {
        SubcategoryRequestDTO request = new SubcategoryRequestDTO("Attempt");

        when(categoryRepository.findById(200L)).thenReturn(Optional.of(user1Category));

        assertThatThrownBy(() -> subcategoryService.createSubcategory(200L, request, 2L))
                .isInstanceOf(CategoryNotFoundException.class);

        verify(subcategoryRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should reject creating subcategory under deactivated category (400)")
    void shouldRejectCreatingSubcategoryInDeactivatedCategory() {
        SubcategoryRequestDTO request = new SubcategoryRequestDTO("New Sub");

        when(categoryRepository.findById(201L)).thenReturn(Optional.of(user1InactiveCategory));

        assertThatThrownBy(() -> subcategoryService.createSubcategory(201L, request, 1L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("categoria desativada");

        verify(subcategoryRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should reject duplicate subcategory name within the same category")
    void shouldRejectDuplicateSubcategoryInSameCategory() {
        SubcategoryRequestDTO request = new SubcategoryRequestDTO("HOA Fee");

        when(categoryRepository.findById(200L)).thenReturn(Optional.of(user1Category));
        when(subcategoryRepository.existsByCategoryIdAndNameIgnoreCase(200L, "HOA Fee")).thenReturn(true);

        assertThatThrownBy(() -> subcategoryService.createSubcategory(200L, request, 1L))
                .isInstanceOf(SubcategoryAlreadyExistsException.class)
                .hasMessageContaining("HOA Fee");

        verify(subcategoryRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should update private subcategory successfully")
    void shouldUpdatePrivateSubcategorySuccessfully() {
        SubcategoryRequestDTO request = new SubcategoryRequestDTO("Monthly HOA Fee");

        when(subcategoryRepository.findByIdWithCategory(300L)).thenReturn(Optional.of(subcategory1));
        when(subcategoryRepository.existsByCategoryIdAndNameIgnoreCaseAndIdNot(200L, "Monthly HOA Fee", 300L))
                .thenReturn(false);
        when(subcategoryRepository.save(any(Subcategory.class))).thenAnswer(invocation -> invocation.getArgument(0));

        SubcategoryResponseDTO response = subcategoryService.updateSubcategory(300L, request, 1L);

        assertThat(response.name()).isEqualTo("Monthly HOA Fee");
        assertThat(subcategory1.getName()).isEqualTo("Monthly HOA Fee");
    }

    @Test
    @DisplayName("Should block updating subcategory linked to a global category")
    void shouldBlockUpdateOfSubcategoryInGlobalCategory() {
        Subcategory globalSubcategory = Subcategory.builder()
                .id(302L)
                .category(globalCategory)
                .name("Global Sub")
                .active(true)
                .build();

        SubcategoryRequestDTO request = new SubcategoryRequestDTO("Update Attempt");

        when(subcategoryRepository.findByIdWithCategory(302L)).thenReturn(Optional.of(globalSubcategory));

        assertThatThrownBy(() -> subcategoryService.updateSubcategory(302L, request, 1L))
                .isInstanceOf(GlobalCategoryModificationException.class);

        verify(subcategoryRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should block updating another user's subcategory")
    void shouldBlockUpdateOfAnotherUserSubcategory() {
        SubcategoryRequestDTO request = new SubcategoryRequestDTO("Attempt");

        when(subcategoryRepository.findByIdWithCategory(300L)).thenReturn(Optional.of(subcategory1));

        assertThatThrownBy(() -> subcategoryService.updateSubcategory(300L, request, 2L))
                .isInstanceOf(SubcategoryNotFoundException.class);

        verify(subcategoryRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should logically deactivate subcategory without physical deletion")
    void shouldDeactivateSubcategoryLogically() {
        when(subcategoryRepository.findByIdWithCategory(300L)).thenReturn(Optional.of(subcategory1));

        subcategoryService.deactivateSubcategory(300L, 1L);

        assertThat(subcategory1.getActive()).isFalse();
        verify(subcategoryRepository).save(subcategory1);
        verify(subcategoryRepository, never()).delete(any());
    }

    @Test
    @DisplayName("Should block deactivating subcategory linked to a global category")
    void shouldBlockDeactivationOfSubcategoryInGlobalCategory() {
        Subcategory globalSubcategory = Subcategory.builder()
                .id(303L)
                .category(globalCategory)
                .name("Global Sub")
                .active(true)
                .build();

        when(subcategoryRepository.findByIdWithCategory(303L)).thenReturn(Optional.of(globalSubcategory));

        assertThatThrownBy(() -> subcategoryService.deactivateSubcategory(303L, 1L))
                .isInstanceOf(GlobalCategoryModificationException.class);

        verify(subcategoryRepository, never()).save(any());
    }
}
