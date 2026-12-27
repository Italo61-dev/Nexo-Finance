package com.nexofinance.backend.domain.transaction.controller;

import com.nexofinance.backend.domain.transaction.TransactionService;
import com.nexofinance.backend.domain.transaction.TransactionStatus;
import com.nexofinance.backend.domain.transaction.TransactionType;
import com.nexofinance.backend.domain.transaction.dto.TransactionFilterRequestDTO;
import com.nexofinance.backend.domain.transaction.dto.ConfirmPlannedRequestDTO;
import com.nexofinance.backend.domain.transaction.dto.RefundOptionsDTO;
import com.nexofinance.backend.domain.transaction.dto.RefundRequestDTO;
import com.nexofinance.backend.domain.transaction.dto.RefundResultDTO;
import com.nexofinance.backend.domain.transaction.dto.TransactionRequestDTO;
import com.nexofinance.backend.domain.transaction.dto.TransactionResponseDTO;
import com.nexofinance.backend.domain.user.User;
import com.nexofinance.backend.domain.user.UserRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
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
@RequestMapping("/transactions")
@RequiredArgsConstructor
public class TransactionController {

    private final TransactionService transactionService;
    private final com.nexofinance.backend.domain.transaction.RecurringTransactionService recurringService;
    private final UserRepository userRepository;

    @GetMapping
    public ResponseEntity<Page<TransactionResponseDTO>> listTransactions(
            @RequestParam(required = false) String month,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) Long financialAccountId,
            @RequestParam(required = false) TransactionStatus status,
            @PageableDefault(size = 10, sort = "referenceDate", direction = Sort.Direction.DESC) Pageable pageable,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        recurringService.prepareForUser(user.getId());
        TransactionFilterRequestDTO filter = new TransactionFilterRequestDTO(
                month, type, categoryId, financialAccountId, status
        );
        return ResponseEntity.ok(transactionService.listTransactions(user.getId(), filter, pageable));
    }

    @GetMapping("/{id}")
    public ResponseEntity<TransactionResponseDTO> findTransactionById(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        return ResponseEntity.ok(transactionService.findById(id, user.getId()));
    }

    @PostMapping
    public ResponseEntity<TransactionResponseDTO> createTransaction(
            @Valid @RequestBody TransactionRequestDTO request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        TransactionResponseDTO created = transactionService.createTransaction(request, user);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    /** Nova ordem dos lançamentos de um dia (#160). */
    @PutMapping("/day-order")
    public ResponseEntity<Void> reorderDay(
            @Valid @RequestBody com.nexofinance.backend.domain.transaction.dto.DayOrderRequestDTO request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        transactionService.reorderDay(request, user.getId());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}")
    public ResponseEntity<TransactionResponseDTO> updateTransaction(
            @PathVariable Long id,
            @Valid @RequestBody TransactionRequestDTO request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        return ResponseEntity.ok(transactionService.updateTransaction(id, request, user.getId()));
    }

    /** Quanto ainda dá para estornar em cada alcance: só a parcela, ela e as próximas, ou a compra inteira (#183). */
    @GetMapping("/{id}/refunds/options")
    public ResponseEntity<RefundOptionsDTO> refundOptions(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        return ResponseEntity.ok(transactionService.refundOptions(id, user.getId()));
    }

    /** Estorno de compra no cartão (#106); na parcelada, com o alcance escolhido (#183). */
    @PostMapping("/{id}/refunds")
    public ResponseEntity<RefundResultDTO> refundTransaction(
            @PathVariable Long id,
            @Valid @RequestBody RefundRequestDTO request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        RefundResultDTO refund = transactionService.refundTransaction(id, request, user);
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/transactions/{refundId}")
                .buildAndExpand(refund.refund().id())
                .toUri();
        return ResponseEntity.created(location).body(refund);
    }

    /** "Já comprei" (#187): o gasto planejado vira compra de verdade, com a data e o valor reais. */
    @PostMapping("/{id}/confirm")
    public ResponseEntity<TransactionResponseDTO> confirmPlanned(
            @PathVariable Long id,
            @Valid @RequestBody ConfirmPlannedRequestDTO request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        return ResponseEntity.ok(transactionService.confirmPlanned(id, request, user.getId()));
    }

    /** Planejados para a pergunta "Você fez esse gasto?" do fim do mês (#187). */
    @GetMapping("/planned/ask")
    public ResponseEntity<List<TransactionResponseDTO>> plannedToAsk(@AuthenticationPrincipal UserDetails principal) {
        User user = resolveCurrentUser(principal);
        recurringService.prepareForUser(user.getId());
        return ResponseEntity.ok(transactionService.plannedToAsk(user.getId()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> cancelTransaction(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        transactionService.cancelTransaction(id, user.getId());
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
