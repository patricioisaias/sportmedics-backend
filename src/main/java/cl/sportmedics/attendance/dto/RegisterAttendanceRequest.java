package cl.sportmedics.attendance.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public record RegisterAttendanceRequest(
        @NotNull(message = "El alumno es obligatorio")
        Long studentId,

        LocalDateTime attendedAt,

        @Size(max = 255, message = "Las observaciones no pueden superar 255 caracteres")
        String notes
) {
}
