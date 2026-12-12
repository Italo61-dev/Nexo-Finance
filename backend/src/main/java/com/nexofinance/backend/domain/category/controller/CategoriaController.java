package com.nexofinance.backend.domain.category.controller;

import com.nexofinance.backend.domain.category.CategoriaService;
import com.nexofinance.backend.domain.category.CategoriaTipo;
import com.nexofinance.backend.domain.category.SubcategoriaService;
import com.nexofinance.backend.domain.category.dto.CategoriaRequestDTO;
import com.nexofinance.backend.domain.category.dto.CategoriaResponseDTO;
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
@RequestMapping("/categorias")
@RequiredArgsConstructor
public class CategoriaController {

    private final CategoriaService categoriaService;
    private final SubcategoriaService subcategoriaService;
    private final UserRepository userRepository;

    @GetMapping
    public ResponseEntity<List<CategoriaResponseDTO>> listarCategorias(
            @RequestParam(required = false) CategoriaTipo tipo,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        List<CategoriaResponseDTO> categorias = categoriaService.listarCategorias(user.getId(), tipo);
        return ResponseEntity.ok(categorias);
    }

    @GetMapping("/{id}")
    public ResponseEntity<CategoriaResponseDTO> buscarCategoriaPorId(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        CategoriaResponseDTO categoria = categoriaService.buscarPorId(id, user.getId());
        return ResponseEntity.ok(categoria);
    }

    @PostMapping
    public ResponseEntity<CategoriaResponseDTO> criarCategoria(
            @Valid @RequestBody CategoriaRequestDTO requestDTO,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        CategoriaResponseDTO criada = categoriaService.criarCategoria(requestDTO, user);

        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(criada.id())
                .toUri();

        return ResponseEntity.created(location).body(criada);
    }

    @PutMapping("/{id}")
    public ResponseEntity<CategoriaResponseDTO> atualizarCategoria(
            @PathVariable Long id,
            @Valid @RequestBody CategoriaRequestDTO requestDTO,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        CategoriaResponseDTO atualizada = categoriaService.atualizarCategoria(id, requestDTO, user.getId());
        return ResponseEntity.ok(atualizada);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> desativarCategoria(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        categoriaService.desativarCategoria(id, user.getId());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/subcategorias")
    public ResponseEntity<List<SubcategoriaResponseDTO>> listarSubcategorias(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        List<SubcategoriaResponseDTO> subcategorias = subcategoriaService.listarSubcategorias(id, user.getId());
        return ResponseEntity.ok(subcategorias);
    }

    @PostMapping("/{id}/subcategorias")
    public ResponseEntity<SubcategoriaResponseDTO> criarSubcategoria(
            @PathVariable Long id,
            @Valid @RequestBody SubcategoriaRequestDTO requestDTO,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        SubcategoriaResponseDTO criada = subcategoriaService.criarSubcategoria(id, requestDTO, user.getId());

        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/subcategorias/{id}")
                .buildAndExpand(criada.id())
                .toUri();

        return ResponseEntity.created(location).body(criada);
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
