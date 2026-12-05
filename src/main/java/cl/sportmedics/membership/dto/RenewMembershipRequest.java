package cl.sportmedics.membership.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;

import java.math.BigDecimal;
import java.time.LocalDate;

public record RenewMembershipRequest(
        Long planId,

        LocalDate startDate,

        @DecimalMin(value = "0.00", message = "El precio acordado no puede ser negativo")
        @Digits(integer = 10, fraction = 2, message = "El precio acordado debe tener hasta 10 dígitos enteros y 2 decimales")
        BigDecimal agreedPrice
) {
    public RenewMembershipRequest(Long planId, LocalDate startDate) {
        this(planId, startDate, null);
    }
}
