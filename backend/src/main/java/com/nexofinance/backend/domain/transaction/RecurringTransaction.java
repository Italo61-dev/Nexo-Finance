package com.nexofinance.backend.domain.transaction;

import com.nexofinance.backend.domain.account.FinancialAccount;
import com.nexofinance.backend.domain.account.PaymentMethod;
import com.nexofinance.backend.domain.category.Category;
import com.nexofinance.backend.domain.category.Subcategory;
import com.nexofinance.backend.domain.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;

/**
 * Lançamento que se repete todo mês (#125): aluguel, salário, assinaturas.
 * Cada mês vira um lançamento comum, criado até o mês seguinte ao atual.
 */
@Entity
@Table(name = "RECURRING_TRANSACTIONS")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
public class RecurringTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "USER_ID", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "TYPE", nullable = false, length = 20)
    private TransactionType type;

    @Column(name = "DESCRIPTION", nullable = false)
    private String description;

    @Column(name = "AMOUNT", nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "CATEGORY_ID", nullable = false)
    private Category category;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "SUBCATEGORY_ID")
    private Subcategory subcategory;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "FINANCIAL_ACCOUNT_ID")
    private FinancialAccount financialAccount;

    @Enumerated(EnumType.STRING)
    @Column(name = "PAYMENT_METHOD", length = 30)
    private PaymentMethod paymentMethod;

    /** 1 a 31; em meses mais curtos vale o último dia. */
    @Column(name = "DAY_OF_MONTH", nullable = false)
    private Integer dayOfMonth;

    @Column(name = "START_MONTH", nullable = false, length = 7)
    private String startMonth;

    /** Último mês com ocorrência; nulo repete sem fim. */
    @Column(name = "END_MONTH", length = 7)
    private String endMonth;

    /** Último mês já transformado em lançamento; meses até aqui nunca são criados de novo. */
    @Column(name = "GENERATED_UNTIL", length = 7)
    private String generatedUntil;

    /** Conta no mês anterior ao da data: o salário de janeiro paga dezembro (#168); a conta que vence em janeiro usa o teto de dezembro (#178). */
    @Builder.Default
    @Column(name = "COUNTS_FOR_PREVIOUS_MONTH", nullable = false)
    private boolean countsForPreviousMonth = false;

    /** Cada mês vira um gasto planejado no cartão (#187). */
    @Builder.Default
    @Column(name = "IS_PLANNED", nullable = false)
    private boolean planned = false;

    @Builder.Default
    @Column(name = "ACTIVE", nullable = false)
    private boolean active = true;

    @Column(name = "CREATED_AT", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UPDATED_AT", nullable = false)
    private LocalDateTime updatedAt;

    /** Data da ocorrência num mês: o dia escolhido, ou o último dia se o mês for mais curto. */
    public LocalDate dateIn(YearMonth month) {
        return month.atDay(Math.min(dayOfMonth, month.lengthOfMonth()));
    }

    /** Mês em que a ocorrência conta: o da data, ou o anterior se a pessoa escolheu assim. */
    public YearMonth planningMonthFor(YearMonth month) {
        return countsForPreviousMonth ? month.minusMonths(1) : month;
    }

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now(ZoneOffset.UTC);
    }
}
