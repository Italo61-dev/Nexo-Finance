package com.nexofinance.backend.domain.transfer.controller;

import com.nexofinance.backend.domain.transfer.AccountTransferService;
import com.nexofinance.backend.domain.transfer.dto.AccountTransferRequestDTO;
import com.nexofinance.backend.domain.transfer.dto.AccountTransferResponseDTO;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Transferência entre contas (#127). */
@RestController
@RequestMapping("/transfers")
@RequiredArgsConstructor
public class AccountTransferController {

    private final AccountTransferService transferService;
    private final UserRepository userRepository;

    /** Transferências de um mês (AAAA-MM, pela data); sem mês, o atual. */
    @GetMapping
    public ResponseEntity<List<AccountTransferResponseDTO>> list(
            @RequestParam(name = "month", required = false) String month,
            @AuthenticationPrincipal UserDetails principal
    ) {
        return ResponseEntity.ok(transferService.listMonth(resolveCurrentUser(principal).getId(), month));
    }

    @PostMapping
    public ResponseEntity<AccountTransferResponseDTO> create(
            @Valid @RequestBody AccountTransferRequestDTO request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(transferService.create(request, resolveCurrentUser(principal)));
    }

    @PutMapping("/{id}")
    public ResponseEntity<AccountTransferResponseDTO> update(
            @PathVariable Long id,
            @Valid @RequestBody AccountTransferRequestDTO request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        return ResponseEntity.ok(transferService.update(id, request, resolveCurrentUser(principal).getId()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id, @AuthenticationPrincipal UserDetails principal) {
        transferService.delete(id, resolveCurrentUser(principal).getId());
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
