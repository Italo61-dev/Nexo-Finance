package com.nexofinance.backend.domain.card;

import com.nexofinance.backend.domain.account.FinancialAccount;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "CREDIT_CARDS")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
public class CreditCard {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "FINANCIAL_ACCOUNT_ID", nullable = false, unique = true)
    private FinancialAccount account;

    @Enumerated(EnumType.STRING)
    @Column(name = "BANK", nullable = false, length = 30)
    private CardBank bank;

    @Enumerated(EnumType.STRING)
    @Column(name = "CARD_COLOR", length = 20)
    private CardColor color;

    @Column(name = "LAST_FOUR_DIGITS", nullable = false, length = 4)
    private String lastFourDigits;

    @Column(name = "CREDIT_LIMIT", nullable = false, precision = 15, scale = 2)
    private BigDecimal creditLimit;

    @Column(name = "DUE_DAY", nullable = false)
    private Integer dueDay;

    @Column(name = "CLOSING_DAYS_BEFORE_DUE", nullable = false)
    private Integer closingDaysBeforeDue;

    @Column(name = "CREATED_AT", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UPDATED_AT", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
