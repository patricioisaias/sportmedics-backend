package cl.sportmedics.attendance.repository;

import cl.sportmedics.attendance.entity.Attendance;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.LocalDateTime;

public interface AttendanceRepository extends JpaRepository<Attendance, Long>, JpaSpecificationExecutor<Attendance> {

    @Override
    @EntityGraph(attributePaths = {"student", "registeredBy"})
    Page<Attendance> findAll(Specification<Attendance> spec, Pageable pageable);

    @EntityGraph(attributePaths = {"student", "registeredBy"})
    Page<Attendance> findByStudentIdOrderByAttendedAtDesc(Long studentId, Pageable pageable);

    boolean existsByStudentIdAndAttendedAtGreaterThanEqualAndAttendedAtLessThan(
            Long studentId,
            LocalDateTime startOfDay,
            LocalDateTime nextDayStart
    );

    long countByAttendedAtGreaterThanEqualAndAttendedAtLessThan(
            LocalDateTime from,
            LocalDateTime toExclusive
    );
}
