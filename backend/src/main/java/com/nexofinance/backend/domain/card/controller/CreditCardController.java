package com.nexofinance.backend.domain.card.controller;

import com.nexofinance.backend.domain.card.CreditCardService;
import com.nexofinance.backend.domain.card.dto.BillingCycleDTO;
import com.nexofinance.backend.domain.card.dto.CardSettingsPreviewDTO;
import com.nexofinance.backend.domain.card.dto.CreditCardRequestDTO;
import com.nexofinance.backend.domain.card.dto.CreditCardResponseDTO;
import com.nexofinance.backend.domain.user.User;
import com.nexofinance.backend.domain.user.UserRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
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
import java.time.LocalDate;
import java.util.List;

/** Credit cards are identified by the id of their financial account. */
@RestController
@RequestMapping("/credit-cards")
@RequiredArgsConstructor
public class CreditCardController {

    private final CreditCardService creditCardService;
    private final com.nexofinance.backend.domain.transaction.RecurringTransactionService recurringService;
    private final UserRepository userRepository;

    @GetMapping
    public ResponseEntity<List<CreditCardResponseDTO>> listCards(
            @RequestParam(name = "includeArchived", defaultValue = "false") boolean includeArchived,
            @AuthenticationPrincipal UserDetails principal
    ) {
        Long userId = resolveCurrentUser(principal).getId();
        recurringService.prepareForUser(userId);
        return ResponseEntity.ok(creditCardService.listCards(userId, includeArchived));
    }

    @GetMapping("/cycles/preview")
    public ResponseEntity<List<BillingCycleDTO>> previewCycles(
            @RequestParam int dueDay,
            @RequestParam int closingDaysBeforeDue,
            @RequestParam(defaultValue = "3") int count,
            @AuthenticationPrincipal UserDetails principal
    ) {
        resolveCurrentUser(principal);
        return ResponseEntity.ok(creditCardService.previewCycles(dueDay, closingDaysBeforeDue, count));
    }

    @GetMapping("/{accountId}")
    public ResponseEntity<CreditCardResponseDTO> findCard(
            @PathVariable Long accountId,
            @AuthenticationPrincipal UserDetails principal
    ) {
        return ResponseEntity.ok(creditCardService.findCard(accountId, resolveCurrentUser(principal).getId()));
    }

    @GetMapping("/{accountId}/cycles")
    public ResponseEntity<List<BillingCycleDTO>> listCycles(
            @PathVariable Long accountId,
            @RequestParam(defaultValue = "3") int count,
            @AuthenticationPrincipal UserDetails principal
    ) {
        return ResponseEntity.ok(creditCardService.listCycles(accountId, resolveCurrentUser(principal).getId(), count));
    }

    /** Como as faturas deste cartão ficam com um vencimento e fechamento ainda não salvos (#184). */
    @GetMapping("/{accountId}/cycles/preview")
    public ResponseEntity<CardSettingsPreviewDTO> previewSettings(
            @PathVariable Long accountId,
            @RequestParam int dueDay,
            @RequestParam int closingDaysBeforeDue,
            @RequestParam(defaultValue = "3") int count,
            @AuthenticationPrincipal UserDetails principal
    ) {
        return ResponseEntity.ok(creditCardService.previewSettings(accountId, resolveCurrentUser(principal).getId(),
                dueDay, closingDaysBeforeDue, count));
    }

    /** Fatura em que entra uma compra feita na data informada (padrão: hoje). */
    @GetMapping("/{accountId}/cycle")
    public ResponseEntity<BillingCycleDTO> cycleForPurchase(
            @PathVariable Long accountId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @AuthenticationPrincipal UserDetails principal
    ) {
        return ResponseEntity.ok(creditCardService.cycleForPurchase(accountId, resolveCurrentUser(principal).getId(), date));
    }

    @PostMapping
    public ResponseEntity<CreditCardResponseDTO> createCard(
            @Valid @RequestBody CreditCardRequestDTO request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        CreditCardResponseDTO created = creditCardService.createCard(request, resolveCurrentUser(principal));
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.accountId())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{accountId}")
    public ResponseEntity<CreditCardResponseDTO> updateCard(
            @PathVariable Long accountId,
            @Valid @RequestBody CreditCardRequestDTO request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        return ResponseEntity.ok(creditCardService.updateCard(accountId, request, resolveCurrentUser(principal).getId()));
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
