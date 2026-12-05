package cl.sportmedics.user.dto;

import jakarta.validation.constraints.NotNull;

public record ChangeUserStatusRequest(
        @NotNull(message = "El estado activo es obligatorio")
        Boolean active
) {
}
