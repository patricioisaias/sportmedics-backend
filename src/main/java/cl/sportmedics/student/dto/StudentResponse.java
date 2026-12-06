package cl.sportmedics.student.dto;

import cl.sportmedics.common.enums.MembershipStatus;
import cl.sportmedics.common.enums.StudentStatus;
import cl.sportmedics.student.entity.Student;

import java.math.BigDecimal;
import java.math.RoundingMode;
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
        LocalDateTime updatedAt,
        MembershipSummary latestMembership,
        BigDecimal totalPendingBalance
) {
    public record MembershipSummary(
            Long id,
            Long planId,
            String planNameSnapshot,
            LocalDate startDate,
            LocalDate endDate,
            BigDecimal price,
            BigDecimal paidAmount,
            BigDecimal balance,
            MembershipStatus status,
            boolean expiringSoon
    ) {
    }

    public static StudentResponse from(Student student) {
        return from(student, null, BigDecimal.ZERO);
    }

    public static StudentResponse from(
            Student student,
            MembershipSummary latestMembership,
            BigDecimal totalPendingBalance
    ) {
        BigDecimal safePending = (totalPendingBalance != null ? totalPendingBalance : BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);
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
                student.getUpdatedAt(),
                latestMembership,
                safePending
        );
    }
}
