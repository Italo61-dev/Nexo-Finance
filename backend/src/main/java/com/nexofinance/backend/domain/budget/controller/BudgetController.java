package com.nexofinance.backend.domain.budget.controller;

import com.nexofinance.backend.domain.budget.BudgetService;
import com.nexofinance.backend.domain.budget.dto.AlertResponseDTO;
import com.nexofinance.backend.domain.budget.dto.BudgetDetailResponseDTO;
import com.nexofinance.backend.domain.budget.dto.BudgetRequestDTO;
import com.nexofinance.backend.domain.budget.dto.BudgetUpdateRequestDTO;
import com.nexofinance.backend.domain.budget.dto.CommitmentMonthResponseDTO;
import com.nexofinance.backend.domain.budget.dto.MonthlyPlanningSummaryResponseDTO;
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
import org.springframework.web.bind.annotation.PatchMapping;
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
@RequestMapping("/budgets")
@RequiredArgsConstructor
public class BudgetController {

    private final BudgetService budgetService;
    private final com.nexofinance.backend.domain.transaction.RecurringTransactionService recurringService;
    private final UserRepository userRepository;

    @GetMapping
    public ResponseEntity<List<BudgetDetailResponseDTO>> listBudgets(
            @RequestParam(name = "month", required = false) String referenceMonth,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        recurringService.prepareForUser(user.getId());
        return ResponseEntity.ok(budgetService.listBudgets(user.getId(), referenceMonth));
    }

    @GetMapping("/summary")
    public ResponseEntity<MonthlyPlanningSummaryResponseDTO> getMonthlySummary(
            @RequestParam(name = "month", required = false) String referenceMonth,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        recurringService.prepareForUser(user.getId());
        return ResponseEntity.ok(budgetService.getMonthlySummary(user.getId(), referenceMonth));
    }

    @GetMapping("/commitments")
    public ResponseEntity<List<CommitmentMonthResponseDTO>> listCommitments(
            @RequestParam(name = "months", defaultValue = "24") int months,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        recurringService.prepareForUser(user.getId());
        return ResponseEntity.ok(budgetService.listCommitments(user.getId(), months));
    }

    @GetMapping("/alerts")
    public ResponseEntity<List<AlertResponseDTO>> listAlerts(
            @RequestParam(name = "month", required = false) String referenceMonth,
            @RequestParam(name = "includeNormal", defaultValue = "false") boolean includeNormal,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        return ResponseEntity.ok(budgetService.listAlerts(user.getId(), referenceMonth, includeNormal));
    }

    @PatchMapping("/alerts/{id}/read")
    public ResponseEntity<AlertResponseDTO> markAlertAsRead(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        return ResponseEntity.ok(budgetService.markAlertAsRead(id, user.getId()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<BudgetDetailResponseDTO> findBudgetById(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        return ResponseEntity.ok(budgetService.findById(id, user.getId()));
    }

    @PostMapping
    public ResponseEntity<BudgetDetailResponseDTO> createBudget(
            @Valid @RequestBody BudgetRequestDTO request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        BudgetDetailResponseDTO created = budgetService.createBudget(request, user);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.budget().id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    public ResponseEntity<BudgetDetailResponseDTO> updateBudget(
            @PathVariable Long id,
            @Valid @RequestBody BudgetUpdateRequestDTO request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        return ResponseEntity.ok(budgetService.updateBudget(id, request, user.getId()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteBudget(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        budgetService.deleteBudget(id, user.getId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/copy")
    public ResponseEntity<List<BudgetDetailResponseDTO>> copyBudgets(
            @RequestParam(name = "from") String fromMonth,
            @RequestParam(name = "to") String toMonth,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        return ResponseEntity.ok(budgetService.copyBudgets(fromMonth, toMonth, user));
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
