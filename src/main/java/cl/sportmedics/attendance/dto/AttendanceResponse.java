package cl.sportmedics.attendance.dto;

import cl.sportmedics.attendance.entity.Attendance;

import java.time.LocalDateTime;

public record AttendanceResponse(
        Long id,
        Long studentId,
        String studentFullName,
        Long registeredById,
        String registeredByName,
        LocalDateTime attendedAt,
        String notes,
        LocalDateTime createdAt
) {
    public static AttendanceResponse from(Attendance attendance) {
        return new AttendanceResponse(
                attendance.getId(),
                attendance.getStudent().getId(),
                attendance.getStudent().getFirstName() + " " + attendance.getStudent().getLastName(),
                attendance.getRegisteredBy().getId(),
                attendance.getRegisteredBy().getFullName(),
                attendance.getAttendedAt(),
                attendance.getNotes(),
                attendance.getCreatedAt()
        );
    }
}
