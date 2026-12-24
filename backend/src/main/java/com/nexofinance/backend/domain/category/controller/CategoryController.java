package com.nexofinance.backend.domain.category.controller;

import com.nexofinance.backend.domain.category.CategoryService;
import com.nexofinance.backend.domain.category.CategoryType;
import com.nexofinance.backend.domain.category.SubcategoryService;
import com.nexofinance.backend.domain.category.dto.CategoryRequestDTO;
import com.nexofinance.backend.domain.category.dto.CategoryResponseDTO;
import com.nexofinance.backend.domain.category.dto.SubcategoryRequestDTO;
import com.nexofinance.backend.domain.category.dto.SubcategoryResponseDTO;
import com.nexofinance.backend.domain.user.User;
import com.nexofinance.backend.domain.user.UserRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/categories")
@RequiredArgsConstructor
public class CategoryController {

    private final CategoryService categoryService;
    private final SubcategoryService subcategoryService;
    private final UserRepository userRepository;

    @GetMapping
    public ResponseEntity<List<CategoryResponseDTO>> listCategories(
            @RequestParam(required = false) CategoryType type,
            @RequestParam(defaultValue = "false") boolean archived,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        List<CategoryResponseDTO> categories = archived
                ? categoryService.listArchivedCategories(user.getId(), type)
                : categoryService.listCategories(user.getId(), type);
        return ResponseEntity.ok(categories);
    }

    /** Categorias do sistema que o usuário ainda não usa. */
    @GetMapping("/suggestions")
    public ResponseEntity<List<CategoryResponseDTO>> listSuggestions(
            @RequestParam(required = false) CategoryType type,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        return ResponseEntity.ok(categoryService.listSuggestions(user.getId(), type));
    }

    /** Usa uma sugestão: 201 quando cria a categoria própria, 200 quando ela já existia. */
    @PostMapping("/suggestions/{id}")
    public ResponseEntity<CategoryResponseDTO> useSuggestion(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        CategoryService.SuggestionUse result = categoryService.useSuggestion(id, user);
        if (!result.created()) {
            return ResponseEntity.ok(result.category());
        }
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/categories/{id}")
                .buildAndExpand(result.category().id())
                .toUri();
        return ResponseEntity.created(location).body(result.category());
    }

    @GetMapping("/{id}")
    public ResponseEntity<CategoryResponseDTO> findCategoryById(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        CategoryResponseDTO category = categoryService.findById(id, user.getId());
        return ResponseEntity.ok(category);
    }

    @PostMapping
    public ResponseEntity<CategoryResponseDTO> createCategory(
            @Valid @RequestBody CategoryRequestDTO requestDTO,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        CategoryResponseDTO created = categoryService.createCategory(requestDTO, user);

        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();

        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    public ResponseEntity<CategoryResponseDTO> updateCategory(
            @PathVariable Long id,
            @Valid @RequestBody CategoryRequestDTO requestDTO,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        CategoryResponseDTO updated = categoryService.updateCategory(id, requestDTO, user.getId());
        return ResponseEntity.ok(updated);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deactivateCategory(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        categoryService.deactivateCategory(id, user.getId());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}/restore")
    public ResponseEntity<CategoryResponseDTO> restoreCategory(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        return ResponseEntity.ok(categoryService.restoreCategory(id, user.getId()));
    }

    @DeleteMapping("/{id}/permanent")
    public ResponseEntity<Void> deleteCategoryPermanently(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        categoryService.deleteCategoryPermanently(id, user.getId());
        return ResponseEntity.noContent().build();
    }

    /** Nova ordem das categorias da pessoa (#160). */
    @PutMapping("/order")
    public ResponseEntity<Void> reorderCategories(
            @Valid @RequestBody com.nexofinance.backend.domain.category.dto.OrderRequestDTO request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        categoryService.reorderCategories(request.ids(), user.getId());
        return ResponseEntity.noContent().build();
    }

    /** Nova ordem das subcategorias de uma categoria (#160). */
    @PutMapping("/{id}/subcategories/order")
    public ResponseEntity<Void> reorderSubcategories(
            @PathVariable Long id,
            @Valid @RequestBody com.nexofinance.backend.domain.category.dto.OrderRequestDTO request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        subcategoryService.reorderSubcategories(id, request.ids(), user.getId());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/subcategories")
    public ResponseEntity<List<SubcategoryResponseDTO>> listSubcategories(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        List<SubcategoryResponseDTO> subcategories = subcategoryService.listSubcategories(id, user.getId());
        return ResponseEntity.ok(subcategories);
    }

    @PostMapping("/{id}/subcategories")
    public ResponseEntity<SubcategoryResponseDTO> createSubcategory(
            @PathVariable Long id,
            @Valid @RequestBody SubcategoryRequestDTO requestDTO,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        SubcategoryResponseDTO created = subcategoryService.createSubcategory(id, requestDTO, user.getId());

        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/subcategories/{id}")
                .buildAndExpand(created.id())
                .toUri();

        return ResponseEntity.created(location).body(created);
    }

    private User resolveCurrentUser(UserDetails principal) {
        if (principal == null) {
            throw new AccessDeniedException("Usuário não autenticado");
        }
        if (principal instanceof User user) {
            return user;
        }
        return userRepository.findByEmail(principal.getUsername())
                .orElseThrow(() -> new AccessDeniedException("Usuário autenticado não encontrado"));
    }
}
