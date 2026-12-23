package com.nexofinance.backend.domain.alert.controller;

import com.nexofinance.backend.domain.alert.DueAlertService;
import com.nexofinance.backend.domain.alert.dto.DueAlertDTO;
import com.nexofinance.backend.domain.alert.dto.DueAlertReadRequestDTO;
import com.nexofinance.backend.domain.transaction.RecurringTransactionService;
import com.nexofinance.backend.domain.user.User;
import com.nexofinance.backend.domain.user.UserRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Avisos de vencimento do sino (#129). */
@RestController
@RequestMapping("/due-alerts")
@RequiredArgsConstructor
public class DueAlertController {

    private final DueAlertService dueAlertService;
    private final RecurringTransactionService recurringService;
    private final UserRepository userRepository;

    @GetMapping
    public ResponseEntity<List<DueAlertDTO>> list(@AuthenticationPrincipal UserDetails principal) {
        User user = resolveCurrentUser(principal);
        recurringService.prepareForUser(user.getId());
        return ResponseEntity.ok(dueAlertService.list(user.getId()));
    }

    @PostMapping("/read")
    public ResponseEntity<Void> markRead(@Valid @RequestBody DueAlertReadRequestDTO request, @AuthenticationPrincipal UserDetails principal) {
        dueAlertService.markRead(resolveCurrentUser(principal).getId(), request);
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
