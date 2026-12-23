package com.nexofinance.backend.domain.transaction.controller;

import com.nexofinance.backend.domain.transaction.RecurringTransactionService;
import com.nexofinance.backend.domain.transaction.dto.RecurringTransactionRequestDTO;
import com.nexofinance.backend.domain.transaction.dto.RecurringTransactionResponseDTO;
import com.nexofinance.backend.domain.user.User;
import com.nexofinance.backend.domain.user.UserRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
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
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Lançamentos que se repetem todo mês (#125). */
@RestController
@RequestMapping("/recurring-transactions")
@RequiredArgsConstructor
public class RecurringTransactionController {

    private final RecurringTransactionService recurringService;
    private final UserRepository userRepository;

    @GetMapping
    public ResponseEntity<List<RecurringTransactionResponseDTO>> list(@AuthenticationPrincipal UserDetails principal) {
        User user = resolveCurrentUser(principal);
        recurringService.prepareForUser(user.getId());
        return ResponseEntity.ok(recurringService.list(user.getId()));
    }

    @PostMapping
    public ResponseEntity<RecurringTransactionResponseDTO> create(
            @Valid @RequestBody RecurringTransactionRequestDTO request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(recurringService.create(request, resolveCurrentUser(principal)));
    }

    @PutMapping("/{id}")
    public ResponseEntity<RecurringTransactionResponseDTO> update(
            @PathVariable Long id,
            @Valid @RequestBody RecurringTransactionRequestDTO request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        return ResponseEntity.ok(recurringService.update(id, request, resolveCurrentUser(principal).getId()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> end(@PathVariable Long id, @AuthenticationPrincipal UserDetails principal) {
        recurringService.end(id, resolveCurrentUser(principal).getId());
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
