package com.nexofinance.backend.domain.report.controller;

import com.nexofinance.backend.domain.report.ReportService;
import com.nexofinance.backend.domain.report.dto.ReportOverviewDTO;
import com.nexofinance.backend.domain.transaction.RecurringTransactionService;
import com.nexofinance.backend.domain.user.User;
import com.nexofinance.backend.domain.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Gráficos (#128). */
@RestController
@RequestMapping("/reports")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;
    private final RecurringTransactionService recurringService;
    private final UserRepository userRepository;

    /** Gastos do mês por categoria e entradas/saídas dos {@code months} meses até ele. */
    @GetMapping("/overview")
    public ResponseEntity<ReportOverviewDTO> overview(
            @RequestParam(name = "month", required = false) String month,
            @RequestParam(name = "months", defaultValue = "6") int months,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        recurringService.prepareForUser(user.getId());
        return ResponseEntity.ok(reportService.overview(user.getId(), month, months));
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
