package cl.sportmedics.daily_pass.dto;

import jakarta.validation.constraints.NotNull;

public record ChangeDailyPassPlanStatusRequest(
        @NotNull(message = "El estado activo es obligatorio")
        Boolean active
) {
}
