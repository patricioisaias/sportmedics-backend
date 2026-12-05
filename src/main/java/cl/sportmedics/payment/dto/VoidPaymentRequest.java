package cl.sportmedics.payment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record VoidPaymentRequest(
        @NotBlank(message = "El motivo de anulación es obligatorio")
        @Size(max = 255, message = "El motivo de anulación no puede superar 255 caracteres")
        String reason
) {
}
