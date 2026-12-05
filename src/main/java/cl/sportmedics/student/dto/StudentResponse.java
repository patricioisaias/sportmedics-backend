package cl.sportmedics.student.dto;

import cl.sportmedics.common.enums.StudentStatus;
import cl.sportmedics.student.entity.Student;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record StudentResponse(
        Long id,
        String firstName,
        String lastName,
        String phone,
        String email,
        LocalDate registrationDate,
        StudentStatus status,
        String notes,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static StudentResponse from(Student student) {
        return new StudentResponse(
                student.getId(),
                student.getFirstName(),
                student.getLastName(),
                student.getPhone(),
                student.getEmail(),
                student.getRegistrationDate(),
                student.getStatus(),
                student.getNotes(),
                student.getCreatedAt(),
                student.getUpdatedAt()
        );
    }
}
