package cl.sportmedics.student.service;

import cl.sportmedics.audit.service.AuditService;
import cl.sportmedics.common.enums.AuditAction;
import cl.sportmedics.common.enums.StudentStatus;
import cl.sportmedics.common.exception.ResourceNotFoundException;
import cl.sportmedics.security.service.CurrentUserProvider;
import cl.sportmedics.student.dto.ChangeStudentStatusRequest;
import cl.sportmedics.student.dto.CreateStudentRequest;
import cl.sportmedics.student.dto.StudentResponse;
import cl.sportmedics.student.dto.UpdateStudentRequest;
import cl.sportmedics.student.entity.Student;
import cl.sportmedics.student.repository.StudentRepository;
import cl.sportmedics.student.repository.StudentSpecifications;
import cl.sportmedics.user.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class StudentService {

    private static final String ENTITY_NAME = "STUDENT";

    private final StudentRepository studentRepository;
    private final CurrentUserProvider currentUserProvider;
    private final AuditService auditService;

    public StudentService(
            StudentRepository studentRepository,
            CurrentUserProvider currentUserProvider,
            AuditService auditService
    ) {
        this.studentRepository = studentRepository;
        this.currentUserProvider = currentUserProvider;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public Page<StudentResponse> findAll(String query, StudentStatus status, Pageable pageable) {
        return studentRepository.findAll(StudentSpecifications.withFilters(query, status), pageable)
                .map(StudentResponse::from);
    }

    @Transactional(readOnly = true)
    public StudentResponse findById(Long id) {
        return StudentResponse.from(getStudentOrThrow(id));
    }

    @Transactional
    public StudentResponse create(CreateStudentRequest request) {
        Student student = new Student();
        student.setFirstName(request.firstName().trim());
        student.setLastName(request.lastName().trim());
        student.setPhone(request.phone().trim());
        student.setEmail(normalizeOptionalEmail(request.email()));
        student.setRegistrationDate(request.registrationDate() != null ? request.registrationDate() : LocalDate.now());
        student.setStatus(StudentStatus.ACTIVE);
        student.setNotes(normalizeOptionalText(request.notes()));

        Student saved = studentRepository.save(student);

        User actor = currentUserProvider.getCurrentUser();
        auditService.record(actor, AuditAction.STUDENT_CREATED, ENTITY_NAME, saved.getId(), Map.of(
                "fullName", saved.getFirstName() + " " + saved.getLastName(),
                "phone", saved.getPhone(),
                "status", saved.getStatus().name()
        ));

        return StudentResponse.from(saved);
    }

    @Transactional
    public StudentResponse update(Long id, UpdateStudentRequest request) {
        Student student = getStudentOrThrow(id);

        String previousFullName = student.getFirstName() + " " + student.getLastName();
        String previousPhone = student.getPhone();

        student.setFirstName(request.firstName().trim());
        student.setLastName(request.lastName().trim());
        student.setPhone(request.phone().trim());
        student.setEmail(normalizeOptionalEmail(request.email()));
        if (request.registrationDate() != null) {
            student.setRegistrationDate(request.registrationDate());
        }
        student.setNotes(normalizeOptionalText(request.notes()));

        Student saved = studentRepository.save(student);

        User actor = currentUserProvider.getCurrentUser();
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("previousFullName", previousFullName);
        details.put("newFullName", saved.getFirstName() + " " + saved.getLastName());
        details.put("previousPhone", previousPhone);
        details.put("newPhone", saved.getPhone());
        auditService.record(actor, AuditAction.STUDENT_UPDATED, ENTITY_NAME, saved.getId(), details);

        return StudentResponse.from(saved);
    }

    @Transactional
    public StudentResponse changeStatus(Long id, ChangeStudentStatusRequest request) {
        Student student = getStudentOrThrow(id);
        StudentStatus previousStatus = student.getStatus();
        StudentStatus newStatus = request.status();

        student.setStatus(newStatus);
        Student saved = studentRepository.save(student);

        User actor = currentUserProvider.getCurrentUser();
        auditService.record(actor, AuditAction.STUDENT_STATUS_CHANGED, ENTITY_NAME, saved.getId(), Map.of(
                "previousStatus", previousStatus.name(),
                "newStatus", newStatus.name()
        ));

        return StudentResponse.from(saved);
    }

    private Student getStudentOrThrow(Long id) {
        return studentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Alumno", id));
    }

    private String normalizeOptionalEmail(String email) {
        if (email == null || email.isBlank()) {
            return null;
        }
        return email.trim().toLowerCase();
    }

    private String normalizeOptionalText(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        return text.trim();
    }
}
