package com.nexofinance.backend.domain.category.controller;

import com.nexofinance.backend.domain.category.SubcategoriaService;
import com.nexofinance.backend.domain.category.dto.SubcategoriaRequestDTO;
import com.nexofinance.backend.domain.category.dto.SubcategoriaResponseDTO;
import com.nexofinance.backend.domain.user.User;
import com.nexofinance.backend.domain.user.UserRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/subcategorias")
@RequiredArgsConstructor
public class SubcategoriaController {

    private final SubcategoriaService subcategoriaService;
    private final UserRepository userRepository;

    @PutMapping("/{id}")
    public ResponseEntity<SubcategoriaResponseDTO> atualizarSubcategoria(
            @PathVariable Long id,
            @Valid @RequestBody SubcategoriaRequestDTO requestDTO,
            @AuthenticationPrincipal UserDetails principal
    ) {
        Long userId = resolveCurrentUserId(principal);
        SubcategoriaResponseDTO atualizada = subcategoriaService.atualizarSubcategoria(id, requestDTO, userId);
        return ResponseEntity.ok(atualizada);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> desativarSubcategoria(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        Long userId = resolveCurrentUserId(principal);
        subcategoriaService.desativarSubcategoria(id, userId);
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
