package cl.sportmedics.payment.dto;

import cl.sportmedics.common.enums.PaymentMethod;
import cl.sportmedics.common.enums.PaymentType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record RegisterPaymentRequest(
        @NotNull(message = "El tipo de pago es obligatorio")
        PaymentType type,

        Long membershipId,

        Long dailyPassPlanId,

        Long studentId,

        @DecimalMin(value = "0.01", message = "El monto debe ser mayor que cero")
        @Digits(integer = 10, fraction = 2, message = "El monto debe tener hasta 10 dígitos enteros y 2 decimales")
        BigDecimal amount,

        @NotNull(message = "El método de pago es obligatorio")
        PaymentMethod method,

        LocalDate validOn,

        LocalDateTime paidAt,

        @Size(max = 255, message = "La descripción no puede superar 255 caracteres")
        String description
) {
}
