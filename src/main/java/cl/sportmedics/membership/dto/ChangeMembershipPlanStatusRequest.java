package cl.sportmedics.membership.dto;

import jakarta.validation.constraints.NotNull;

public record ChangeMembershipPlanStatusRequest(
        @NotNull(message = "El estado activo es obligatorio")
        Boolean active
) {
}
