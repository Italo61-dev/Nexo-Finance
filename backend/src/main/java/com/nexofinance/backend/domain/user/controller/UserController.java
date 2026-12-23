package com.nexofinance.backend.domain.user.controller;

import com.nexofinance.backend.domain.user.User;
import com.nexofinance.backend.domain.user.UserRepository;
import com.nexofinance.backend.domain.user.UserService;
import com.nexofinance.backend.domain.user.dto.ChangePasswordRequestDTO;
import com.nexofinance.backend.domain.user.dto.ProfileResponseDTO;
import com.nexofinance.backend.domain.user.dto.RegisterUserRequestDTO;
import com.nexofinance.backend.domain.user.dto.UpdateProfileRequestDTO;
import com.nexofinance.backend.domain.user.dto.UserResponseDTO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

/**
 * Cadastro e perfil do próprio usuário (#136). Consultar ou mudar outros usuários é só pelo painel
 * de administração ({@code /admin/users}), que exige papel ADMIN.
 */
@RestController
@RequestMapping("/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final UserRepository userRepository;

    @PostMapping
    public ResponseEntity<UserResponseDTO> createNewUserAccount(
            @Valid @RequestBody RegisterUserRequestDTO registerUserRequestDTO
    ) {
        UserResponseDTO createdUser = userService.register(registerUserRequestDTO);

        URI locationHeader = ServletUriComponentsBuilder.fromCurrentRequestUri()
                .path("/me")
                .build()
                .toUri();

        return ResponseEntity.created(locationHeader).body(createdUser);
    }

    @GetMapping("/me")
    public ResponseEntity<ProfileResponseDTO> getProfile(@AuthenticationPrincipal UserDetails principal) {
        return ResponseEntity.ok(userService.getProfile(resolveCurrentUser(principal).getId()));
    }

    @PutMapping("/me")
    public ResponseEntity<ProfileResponseDTO> updateProfile(
            @Valid @RequestBody UpdateProfileRequestDTO request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        return ResponseEntity.ok(userService.updateProfile(resolveCurrentUser(principal).getId(), request));
    }

    @PutMapping("/me/password")
    public ResponseEntity<Void> changePassword(
            @Valid @RequestBody ChangePasswordRequestDTO request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        userService.changePassword(resolveCurrentUser(principal).getId(), request);
        return ResponseEntity.noContent().build();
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
