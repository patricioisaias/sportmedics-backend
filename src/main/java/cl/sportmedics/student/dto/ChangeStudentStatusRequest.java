package cl.sportmedics.student.dto;

import cl.sportmedics.common.enums.StudentStatus;
import jakarta.validation.constraints.NotNull;

public record ChangeStudentStatusRequest(
        @NotNull(message = "El estado del alumno es obligatorio")
        StudentStatus status
) {
}
