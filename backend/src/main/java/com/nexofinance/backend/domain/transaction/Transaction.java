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

@Entity
@Table(name = "TRANSACTIONS")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
public class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "USER_ID", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "TYPE", nullable = false, length = 20)
    private TransactionType type;

    @Column(name = "DESCRIPTION", nullable = false, length = 255)
    private String description;

    @Column(name = "AMOUNT", nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(name = "REFERENCE_DATE", nullable = false)
    private LocalDate referenceDate;

    @Column(name = "PLANNING_MONTH", nullable = false, length = 7)
    private String planningMonth;

    @Column(name = "PAYMENT_DATE")
    private LocalDate paymentDate;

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

    /** Estorno (#106/#116): desconta da fatura e do teto. Pode ser avulso, sem compra ligada. */
    @Builder.Default
    @Column(name = "IS_REFUND", nullable = false)
    private boolean refund = false;

    /** Compra original que este lançamento estorna (#106). Estornos descontam dos tetos e da fatura. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "REFUND_OF_ID")
    private Transaction refundOf;

    /** Compra parcelada a que esta parcela pertence (#112). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "INSTALLMENT_PURCHASE_ID")
    private InstallmentPurchase installmentPurchase;

    /** Repetição que criou este lançamento (#125). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "RECURRING_TRANSACTION_ID")
    private RecurringTransaction recurringTransaction;

    /** Mês da repetição que este lançamento representa. */
    @Column(name = "RECURRENCE_MONTH", length = 7)
    private String recurrenceMonth;

    /** Editado à mão: editar a repetição não mexe nele. */
    @Builder.Default
    @Column(name = "MANUALLY_EDITED", nullable = false)
    private boolean manuallyEdited = false;

    /** Número da parcela (1 = primeira). */
    @Column(name = "INSTALLMENT_NUMBER")
    private Integer installmentNumber;

    /** Posição escolhida dentro do dia (#160); nulo quando a pessoa não reordenou. */
    @Column(name = "DAY_POSITION")
    private Integer dayPosition;

    /** Gasto planejado no cartão (#187): conta no teto, mas fica fora da fatura e do limite até "Já comprei". */
    @Builder.Default
    @Column(name = "IS_PLANNED", nullable = false)
    private boolean planned = false;

    /** O mês do planejado acabou sem confirmação: o valor saiu do teto ("Não feito"), mas ainda dá para confirmar (#187). */
    @Builder.Default
    @Column(name = "PLAN_RELEASED", nullable = false)
    private boolean planReleased = false;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "TRANSACTION_STATUS", nullable = false, length = 20)
    private TransactionStatus status = TransactionStatus.PENDING;

    @Column(name = "CREATED_AT", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UPDATED_AT", nullable = false)
    private LocalDateTime updatedAt;

    /** Mudou de dia: a ordem escolhida no dia antigo deixa de valer (#160). */
    public void setReferenceDate(LocalDate referenceDate) {
        if (this.referenceDate != null && !this.referenceDate.equals(referenceDate)) {
            this.dayPosition = null;
        }
        this.referenceDate = referenceDate;
    }

    public boolean isInstallment() {
        return installmentPurchase != null;
    }

    public boolean isRefund() {
        return refund || refundOf != null;
    }

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        this.createdAt = now;
        this.updatedAt = now;
        if (this.status == null) {
            this.status = TransactionStatus.PENDING;
        }
        if ((this.planningMonth == null || this.planningMonth.isBlank()) && this.referenceDate != null) {
            this.planningMonth = YearMonth.from(this.referenceDate).toString();
        }
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now(ZoneOffset.UTC);
    }
}
