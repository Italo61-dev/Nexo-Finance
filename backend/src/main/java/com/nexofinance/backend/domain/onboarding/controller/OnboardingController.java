package com.nexofinance.backend.domain.onboarding.controller;

import com.nexofinance.backend.domain.onboarding.OnboardingService;
import com.nexofinance.backend.domain.onboarding.dto.OnboardingRequestDTO;
import com.nexofinance.backend.domain.onboarding.dto.OnboardingStatusResponseDTO;
import com.nexofinance.backend.domain.onboarding.dto.OnboardingSummaryResponseDTO;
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

@RestController
@RequestMapping("/onboarding")
@RequiredArgsConstructor
public class OnboardingController {

    private final OnboardingService onboardingService;
    private final UserRepository userRepository;

    @GetMapping("/status")
    public ResponseEntity<OnboardingStatusResponseDTO> getStatus(@AuthenticationPrincipal UserDetails principal) {
        User user = resolveCurrentUser(principal);
        return ResponseEntity.ok(onboardingService.checkStatus(user.getId()));
    }

    @PostMapping
    public ResponseEntity<OnboardingSummaryResponseDTO> submitOnboarding(
            @Valid @RequestBody OnboardingRequestDTO request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = resolveCurrentUser(principal);
        return ResponseEntity.ok(onboardingService.processOnboarding(user, request));
    }

    @GetMapping("/summary")
    public ResponseEntity<OnboardingSummaryResponseDTO> getSummary(@AuthenticationPrincipal UserDetails principal) {
        User user = resolveCurrentUser(principal);
        return ResponseEntity.ok(onboardingService.getSummary(user.getId()));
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
