package cl.sportmedics.membership.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record CreateMembershipRequest(
        @NotNull(message = "El alumno es obligatorio")
        Long studentId,

        @NotNull(message = "El plan de membresía es obligatorio")
        Long planId,

        LocalDate startDate
) {
}
