package cl.duoc.sportmedics.attendance.repository;

import cl.duoc.sportmedics.attendance.entity.Attendance;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;

public interface AttendanceRepository extends JpaRepository<Attendance, Long> {

    Page<Attendance> findByAttendedAtBetweenOrderByAttendedAtDesc(
            LocalDateTime from,
            LocalDateTime to,
            Pageable pageable
    );

    boolean existsByStudentIdAndAttendedAtBetween(
            Long studentId,
            LocalDateTime startOfDay,
            LocalDateTime endOfDay
    );
}
