package cl.sportmedics.expense.dto;

import cl.sportmedics.common.enums.ExpenseCategory;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record RegisterExpenseRequest(
        @NotBlank(message = "La descripción del gasto es obligatoria")
        @Size(max = 255, message = "La descripción no puede superar 255 caracteres")
        String description,

        @NotNull(message = "La categoría del gasto es obligatoria")
        ExpenseCategory category,

        @NotNull(message = "El monto es obligatorio")
        @DecimalMin(value = "0.01", message = "El monto del gasto debe ser mayor que cero")
        @Digits(integer = 10, fraction = 2, message = "El monto debe tener hasta 10 dígitos enteros y 2 decimales")
        BigDecimal amount,

        LocalDate expenseDate
) {
}
