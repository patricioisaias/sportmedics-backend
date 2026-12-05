package cl.sportmedics.attendance.service;

import cl.sportmedics.attendance.dto.AttendanceResponse;
import cl.sportmedics.attendance.dto.RegisterAttendanceRequest;
import cl.sportmedics.attendance.entity.Attendance;
import cl.sportmedics.attendance.repository.AttendanceRepository;
import cl.sportmedics.attendance.repository.AttendanceSpecifications;
import cl.sportmedics.audit.service.AuditService;
import cl.sportmedics.common.enums.AuditAction;
import cl.sportmedics.common.exception.BusinessRuleException;
import cl.sportmedics.common.exception.ConflictException;
import cl.sportmedics.common.exception.ResourceNotFoundException;
import cl.sportmedics.security.service.CurrentUserProvider;
import cl.sportmedics.student.entity.Student;
import cl.sportmedics.student.repository.StudentRepository;
import cl.sportmedics.user.entity.User;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

@Service
public class AttendanceService {

    private static final String ENTITY_NAME = "ATTENDANCE";

    private final AttendanceRepository attendanceRepository;
    private final StudentRepository studentRepository;
    private final CurrentUserProvider currentUserProvider;
    private final AuditService auditService;
    private final Clock clock;
    private final boolean allowMultiplePerDay;

    public AttendanceService(
            AttendanceRepository attendanceRepository,
            StudentRepository studentRepository,
            CurrentUserProvider currentUserProvider,
            AuditService auditService,
            Clock clock,
            @Value("${app.attendance.allow-multiple-per-day:false}") boolean allowMultiplePerDay
    ) {
        this.attendanceRepository = attendanceRepository;
        this.studentRepository = studentRepository;
        this.currentUserProvider = currentUserProvider;
        this.auditService = auditService;
        this.clock = clock;
        this.allowMultiplePerDay = allowMultiplePerDay;
    }

    @Transactional(readOnly = true)
    public Page<AttendanceResponse> findAll(Long studentId, LocalDate fromDate, LocalDate toDate, Pageable pageable) {
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new BusinessRuleException("La fecha inicial no puede ser posterior a la fecha final");
        }
        return attendanceRepository.findAll(
                AttendanceSpecifications.withFilters(studentId, fromDate, toDate),
                pageable
        ).map(AttendanceResponse::from);
    }

    @Transactional(readOnly = true)
    public Page<AttendanceResponse> findByStudentId(Long studentId, Pageable pageable) {
        if (!studentRepository.existsById(studentId)) {
            throw new ResourceNotFoundException("Alumno", studentId);
        }
        return attendanceRepository.findByStudentIdOrderByAttendedAtDesc(studentId, pageable)
                .map(AttendanceResponse::from);
    }

    @Transactional
    public AttendanceResponse register(RegisterAttendanceRequest request) {
        Student student = studentRepository.findById(request.studentId())
                .orElseThrow(() -> new ResourceNotFoundException("Alumno", request.studentId()));

        LocalDateTime attendedAt = request.attendedAt() != null ? request.attendedAt() : LocalDateTime.now(clock);

        if (!allowMultiplePerDay) {
            LocalDate day = attendedAt.toLocalDate();
            boolean alreadyRegisteredToday = attendanceRepository
                    .existsByStudentIdAndAttendedAtGreaterThanEqualAndAttendedAtLessThan(
                            student.getId(),
                            day.atStartOfDay(),
                            day.plusDays(1).atStartOfDay()
                    );
            if (alreadyRegisteredToday) {
                throw new ConflictException(
                        "El alumno ya tiene una asistencia registrada para el día " + day
                );
            }
        }

        User actor = currentUserProvider.getCurrentUser();
        Attendance attendance = new Attendance();
        attendance.setStudent(student);
        attendance.setRegisteredBy(actor);
        attendance.setAttendedAt(attendedAt);
        attendance.setNotes(normalizeOptionalText(request.notes()));

        Attendance saved = attendanceRepository.save(attendance);

        auditService.record(actor, AuditAction.ATTENDANCE_REGISTERED, ENTITY_NAME, saved.getId(), Map.of(
                "studentId", student.getId(),
                "attendedAt", saved.getAttendedAt().toString()
        ));

        return AttendanceResponse.from(saved);
    }

    private String normalizeOptionalText(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        return text.trim();
    }
}
