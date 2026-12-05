package cl.sportmedics.membership.dto;

import cl.sportmedics.membership.entity.MembershipPlan;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record MembershipPlanResponse(
        Long id,
        String name,
        String description,
        Integer durationDays,
        BigDecimal price,
        boolean active,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static MembershipPlanResponse from(MembershipPlan plan) {
        return new MembershipPlanResponse(
                plan.getId(),
                plan.getName(),
                plan.getDescription(),
                plan.getDurationDays(),
                plan.getPrice(),
                plan.isActive(),
                plan.getCreatedAt(),
                plan.getUpdatedAt()
        );
    }
}
