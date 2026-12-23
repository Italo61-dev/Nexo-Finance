package com.nexofinance.backend.domain.card.controller;

import com.nexofinance.backend.domain.card.InvoiceService;
import com.nexofinance.backend.domain.card.dto.InvoiceDetailResponseDTO;
import com.nexofinance.backend.domain.card.dto.InvoicePaymentRequestDTO;
import com.nexofinance.backend.domain.card.dto.InvoiceResponseDTO;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Card invoices and their payments (Issue #105). */
@RestController
@RequestMapping("/credit-cards/{accountId}/invoices")
@RequiredArgsConstructor
public class InvoiceController {

    private final InvoiceService invoiceService;
    private final com.nexofinance.backend.domain.transaction.RecurringTransactionService recurringService;
    private final UserRepository userRepository;

    /** Recent invoices, the open one and the next two (forecast), oldest first. */
    @GetMapping
    public ResponseEntity<List<InvoiceResponseDTO>> listInvoices(
            @PathVariable Long accountId,
            @AuthenticationPrincipal UserDetails principal
    ) {
        Long userId = resolveCurrentUser(principal).getId();
        recurringService.prepareForUser(userId);
        return ResponseEntity.ok(invoiceService.listInvoices(accountId, userId));
    }

    @GetMapping("/{dueMonth}")
    public ResponseEntity<InvoiceDetailResponseDTO> findInvoice(
            @PathVariable Long accountId,
            @PathVariable String dueMonth,
            @AuthenticationPrincipal UserDetails principal
    ) {
        return ResponseEntity.ok(invoiceService.findInvoice(accountId, dueMonth, resolveCurrentUser(principal).getId()));
    }

    @PostMapping("/{dueMonth}/payments")
    public ResponseEntity<InvoiceDetailResponseDTO> pay(
            @PathVariable Long accountId,
            @PathVariable String dueMonth,
            @Valid @RequestBody InvoicePaymentRequestDTO request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(invoiceService.pay(accountId, dueMonth, request, resolveCurrentUser(principal)));
    }

    @DeleteMapping("/payments/{paymentId}")
    public ResponseEntity<Void> deletePayment(
            @PathVariable Long accountId,
            @PathVariable Long paymentId,
            @AuthenticationPrincipal UserDetails principal
    ) {
        invoiceService.deletePayment(accountId, paymentId, resolveCurrentUser(principal).getId());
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
