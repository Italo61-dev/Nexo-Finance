package com.nexofinance.backend.domain.account.controller;

import com.nexofinance.backend.domain.account.FinancialAccountService;
import com.nexofinance.backend.domain.account.dto.FinancialAccountRequestDTO;
import com.nexofinance.backend.domain.account.dto.FinancialAccountResponseDTO;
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
@RequestMapping("/accounts")
@RequiredArgsConstructor
public class FinancialAccountController {

    private final FinancialAccountService financialAccountService;
    private final UserRepository userRepository;

    @GetMapping
    public ResponseEntity<List<FinancialAccountResponseDTO>> listAccounts(
            @RequestParam(name = "includeInactive", defaultValue = "false") boolean includeInactiveAccounts,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        return ResponseEntity.ok(financialAccountService.listAccounts(user.getId(), includeInactiveAccounts));
    }

    @GetMapping("/{id}")
    public ResponseEntity<FinancialAccountResponseDTO> findAccountById(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        return ResponseEntity.ok(financialAccountService.findById(id, user.getId()));
    }

    @PostMapping
    public ResponseEntity<FinancialAccountResponseDTO> createAccount(
            @Valid @RequestBody FinancialAccountRequestDTO request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        FinancialAccountResponseDTO created = financialAccountService.createAccount(request, user);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    public ResponseEntity<FinancialAccountResponseDTO> updateAccount(
            @PathVariable Long id,
            @Valid @RequestBody FinancialAccountRequestDTO request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        return ResponseEntity.ok(financialAccountService.updateAccount(id, request, user.getId()));
    }

    /** Ajustar saldo (#126): informa quanto há na conta hoje. */
    @PutMapping("/{id}/balance")
    public ResponseEntity<FinancialAccountResponseDTO> adjustBalance(
            @PathVariable Long id,
            @Valid @RequestBody com.nexofinance.backend.domain.account.dto.AccountBalanceRequestDTO request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        return ResponseEntity.ok(financialAccountService.adjustBalance(id, request.currentBalance(), user.getId()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deactivateAccount(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        financialAccountService.deactivateAccount(id, user.getId());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}/permanent")
    public ResponseEntity<Void> deleteAccountPermanently(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        financialAccountService.deleteAccountPermanently(id, user.getId());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}/reactivate")
    public ResponseEntity<FinancialAccountResponseDTO> reactivateAccount(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        return ResponseEntity.ok(financialAccountService.reactivateAccount(id, user.getId()));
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
