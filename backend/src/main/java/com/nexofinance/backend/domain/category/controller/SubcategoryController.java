package com.nexofinance.backend.domain.category.controller;

import com.nexofinance.backend.domain.category.SubcategoryService;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/subcategories")
@RequiredArgsConstructor
public class SubcategoryController {

    private final SubcategoryService subcategoryService;
    private final UserRepository userRepository;

    @PutMapping("/{id}")
    public ResponseEntity<SubcategoryResponseDTO> updateSubcategory(
            @PathVariable Long id,
            @Valid @RequestBody SubcategoryRequestDTO requestDTO,
            @AuthenticationPrincipal UserDetails principal
    ) {
        Long userId = resolveCurrentUserId(principal);
        SubcategoryResponseDTO updated = subcategoryService.updateSubcategory(id, requestDTO, userId);
        return ResponseEntity.ok(updated);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deactivateSubcategory(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        Long userId = resolveCurrentUserId(principal);
        subcategoryService.deactivateSubcategory(id, userId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/archived")
    public ResponseEntity<List<SubcategoryResponseDTO>> listArchivedSubcategories(
            @AuthenticationPrincipal UserDetails principal
    ) {
        Long userId = resolveCurrentUserId(principal);
        return ResponseEntity.ok(subcategoryService.listArchivedSubcategories(userId));
    }

    @PutMapping("/{id}/restore")
    public ResponseEntity<SubcategoryResponseDTO> restoreSubcategory(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        Long userId = resolveCurrentUserId(principal);
        return ResponseEntity.ok(subcategoryService.restoreSubcategory(id, userId));
    }

    @DeleteMapping("/{id}/permanent")
    public ResponseEntity<Void> deleteSubcategoryPermanently(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        Long userId = resolveCurrentUserId(principal);
        subcategoryService.deleteSubcategoryPermanently(id, userId);
        return ResponseEntity.noContent().build();
    }

    private Long resolveCurrentUserId(UserDetails principal) {
        if (principal == null) {
            throw new AccessDeniedException("Usuário não autenticado");
        }
        if (principal instanceof User user) {
            return user.getId();
        }
        return userRepository.findByEmail(principal.getUsername())
                .map(User::getId)
                .orElseThrow(() -> new AccessDeniedException("Usuário autenticado não encontrado"));
    }
}
