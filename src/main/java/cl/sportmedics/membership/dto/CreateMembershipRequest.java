package cl.sportmedics.membership.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CreateMembershipRequest(
        @NotNull(message = "El alumno es obligatorio")
        Long studentId,

        @NotNull(message = "El plan de membresía es obligatorio")
        Long planId,

        LocalDate startDate,

        @DecimalMin(value = "0.00", message = "El precio acordado no puede ser negativo")
        @Digits(integer = 10, fraction = 2, message = "El precio acordado debe tener hasta 10 dígitos enteros y 2 decimales")
        BigDecimal agreedPrice
) {
    public CreateMembershipRequest(Long studentId, Long planId, LocalDate startDate) {
        this(studentId, planId, startDate, null);
    }
}
