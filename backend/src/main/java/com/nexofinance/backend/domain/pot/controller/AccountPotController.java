package com.nexofinance.backend.domain.pot.controller;

import com.nexofinance.backend.domain.account.dto.FinancialAccountResponseDTO;
import com.nexofinance.backend.domain.pot.AccountPotService;
import com.nexofinance.backend.domain.pot.dto.PotCreateRequestDTO;
import com.nexofinance.backend.domain.pot.dto.PotMovementRequestDTO;
import com.nexofinance.backend.domain.pot.dto.PotMovementResponseDTO;
import com.nexofinance.backend.domain.pot.dto.PotUpdateRequestDTO;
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

/** Cofrinhos de uma conta (#177). Toda mudança devolve a conta atualizada. */
@RestController
@RequestMapping("/accounts/{accountId}/pots")
@RequiredArgsConstructor
public class AccountPotController {

    private final AccountPotService potService;
    private final UserRepository userRepository;

    @PostMapping
    public ResponseEntity<FinancialAccountResponseDTO> create(
            @PathVariable Long accountId,
            @Valid @RequestBody PotCreateRequestDTO request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(potService.create(accountId, request, currentUserId(principal)));
    }

    @PutMapping("/{potId}")
    public ResponseEntity<FinancialAccountResponseDTO> rename(
            @PathVariable Long accountId,
            @PathVariable Long potId,
            @Valid @RequestBody PotUpdateRequestDTO request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        return ResponseEntity.ok(potService.rename(accountId, potId, request.name(), currentUserId(principal)));
    }

    @DeleteMapping("/{potId}")
    public ResponseEntity<FinancialAccountResponseDTO> delete(
            @PathVariable Long accountId,
            @PathVariable Long potId,
            @AuthenticationPrincipal UserDetails principal
    ) {
        return ResponseEntity.ok(potService.delete(accountId, potId, currentUserId(principal)));
    }

    /** Guardar ou resgatar. */
    @PostMapping("/{potId}/movements")
    public ResponseEntity<FinancialAccountResponseDTO> move(
            @PathVariable Long accountId,
            @PathVariable Long potId,
            @Valid @RequestBody PotMovementRequestDTO request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(potService.move(accountId, potId, request, currentUserId(principal)));
    }

    /** Últimos 50 movimentos do cofrinho. */
    @GetMapping("/{potId}/movements")
    public ResponseEntity<List<PotMovementResponseDTO>> movements(
            @PathVariable Long accountId,
            @PathVariable Long potId,
            @AuthenticationPrincipal UserDetails principal
    ) {
        return ResponseEntity.ok(potService.movements(accountId, potId, currentUserId(principal)));
    }

    private Long currentUserId(UserDetails principal) {
        if (principal == null) {
            throw new AccessDeniedException("Usuário não autenticado");
        }
        if (principal instanceof User user) {
            return user.getId();
        }
        return userRepository.findByEmail(principal.getUsername())
                .orElseThrow(() -> new AccessDeniedException("Usuário autenticado não encontrado"))
                .getId();
    }
}
