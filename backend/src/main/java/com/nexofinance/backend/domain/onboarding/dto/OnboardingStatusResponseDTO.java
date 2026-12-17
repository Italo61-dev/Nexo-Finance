package com.nexofinance.backend.domain.onboarding.dto;

public record OnboardingStatusResponseDTO(
        boolean onboardingCompleted,
        Long userId
) {
}
