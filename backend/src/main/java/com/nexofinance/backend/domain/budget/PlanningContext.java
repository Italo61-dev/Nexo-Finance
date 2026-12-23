package com.nexofinance.backend.domain.budget;

import java.util.Objects;

public record PlanningContext(Long categoryId, String planningMonth) implements Comparable<PlanningContext> {

    public PlanningContext {
        Objects.requireNonNull(categoryId, "categoryId não pode ser nulo");
        Objects.requireNonNull(planningMonth, "planningMonth não pode ser nulo");
    }

    @Override
    public int compareTo(PlanningContext other) {
        int categoryCompare = this.categoryId.compareTo(other.categoryId);
        if (categoryCompare != 0) {
            return categoryCompare;
        }
        return this.planningMonth.compareTo(other.planningMonth);
    }
}
