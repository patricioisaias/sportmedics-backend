package cl.sportmedics.daily_pass.dto;

import cl.sportmedics.daily_pass.entity.DailyPassPlan;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record DailyPassPlanResponse(
        Long id,
        String name,
        String description,
        BigDecimal price,
        boolean active,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static DailyPassPlanResponse from(DailyPassPlan plan) {
        return new DailyPassPlanResponse(
                plan.getId(),
                plan.getName(),
                plan.getDescription(),
                plan.getPrice(),
                plan.isActive(),
                plan.getCreatedAt(),
                plan.getUpdatedAt()
        );
    }
}
