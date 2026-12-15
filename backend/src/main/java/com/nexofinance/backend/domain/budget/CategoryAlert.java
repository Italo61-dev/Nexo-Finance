package com.nexofinance.backend.domain.budget;

import com.nexofinance.backend.domain.category.Category;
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
import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "CATEGORY_ALERTS")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
public class CategoryAlert {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "USER_ID", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "CATEGORY_ID", nullable = false)
    private Category category;

    @Column(name = "REFERENCE_MONTH", nullable = false, length = 7)
    private String referenceMonth;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "ALERT_STATUS", nullable = false, length = 20)
    private AlertStatus alertStatus = AlertStatus.NORMAL;

    @Builder.Default
    @Column(name = "SPENT_AMOUNT", nullable = false, precision = 15, scale = 2)
    private BigDecimal spentAmount = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "REACHED_PERCENTAGE", nullable = false, precision = 7, scale = 2)
    private BigDecimal reachedPercentage = BigDecimal.ZERO;

    @Column(name = "NOTIFIED_AT")
    private LocalDateTime notifiedAt;

    @Builder.Default
    @Column(name = "READ", nullable = false)
    private Boolean read = false;

    @Column(name = "CREATED_AT", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UPDATED_AT", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        this.createdAt = now;
        this.updatedAt = now;
        if (this.alertStatus == null) {
            this.alertStatus = AlertStatus.NORMAL;
        }
        if (this.spentAmount == null) {
            this.spentAmount = BigDecimal.ZERO;
        }
        if (this.reachedPercentage == null) {
            this.reachedPercentage = BigDecimal.ZERO;
        }
        if (this.read == null) {
            this.read = false;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now(ZoneOffset.UTC);
    }
}
