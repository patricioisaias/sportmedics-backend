package cl.sportmedics.student.service;

import cl.sportmedics.audit.service.AuditService;
import cl.sportmedics.common.enums.AuditAction;
import cl.sportmedics.common.enums.MembershipStatus;
import cl.sportmedics.common.enums.PaymentStatus;
import cl.sportmedics.common.enums.StudentOperationalFilter;
import cl.sportmedics.common.enums.StudentStatus;
import cl.sportmedics.common.exception.ResourceNotFoundException;
import cl.sportmedics.common.util.ExcelExportUtils;
import cl.sportmedics.common.util.ExcelExportUtils.CellVal;
import cl.sportmedics.common.util.ExcelExportUtils.ColumnSpec;
import cl.sportmedics.membership.entity.Membership;
import cl.sportmedics.membership.repository.MembershipRepository;
import cl.sportmedics.payment.repository.PaymentRepository;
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
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class StudentService {

    private static final String ENTITY_NAME = "STUDENT";

    private final StudentRepository studentRepository;
    private final MembershipRepository membershipRepository;
    private final PaymentRepository paymentRepository;
    private final CurrentUserProvider currentUserProvider;
    private final AuditService auditService;
    private final Clock clock;

    public StudentService(
            StudentRepository studentRepository,
            MembershipRepository membershipRepository,
            PaymentRepository paymentRepository,
            CurrentUserProvider currentUserProvider,
            AuditService auditService,
            Clock clock
    ) {
        this.studentRepository = studentRepository;
        this.membershipRepository = membershipRepository;
        this.paymentRepository = paymentRepository;
        this.currentUserProvider = currentUserProvider;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Page<StudentResponse> findAll(
            String query,
            StudentStatus status,
            StudentOperationalFilter membershipFilter,
            Pageable pageable
    ) {
        LocalDate today = LocalDate.now(clock);
        Page<Student> page = studentRepository.findAll(
                StudentSpecifications.withFilters(query, status, membershipFilter, today),
                pageable
        );
        List<StudentResponse> enriched = enrichStudents(page.getContent(), today);
        return new PageImpl<>(enriched, pageable, page.getTotalElements());
    }

    @Transactional(readOnly = true)
    public StudentResponse findById(Long id) {
        Student student = getStudentOrThrow(id);
        return enrichStudents(List.of(student), LocalDate.now(clock)).getFirst();
    }

    @Transactional(readOnly = true)
    public byte[] exportExcel(
            String query,
            StudentStatus status,
            StudentOperationalFilter membershipFilter,
            Sort sort
    ) {
        LocalDate today = LocalDate.now(clock);
        Sort effectiveSort = (sort != null && sort.isSorted())
                ? sort
                : Sort.by(Sort.Order.asc("lastName"), Sort.Order.asc("firstName"));

        List<Student> students = studentRepository.findAll(
                StudentSpecifications.withFilters(query, status, membershipFilter, today),
                effectiveSort
        );
        List<StudentResponse> enriched = enrichStudents(students, today);

        List<ColumnSpec> columns = List.of(
                new ColumnSpec("ID", 8),
                new ColumnSpec("Nombre", 18),
                new ColumnSpec("Apellido", 18),
                new ColumnSpec("Teléfono", 18),
                new ColumnSpec("Correo", 26),
                new ColumnSpec("Inscripción", 15),
                new ColumnSpec("Estado Alumno", 15),
                new ColumnSpec("Plan Actual", 24),
                new ColumnSpec("Vigencia Desde", 16),
                new ColumnSpec("Vigencia Hasta", 16),
                new ColumnSpec("Estado Membresía", 18),
                new ColumnSpec("Precio Acordado", 17),
                new ColumnSpec("Saldo Pendiente", 17),
                new ColumnSpec("Observaciones", 34)
        );

        List<List<CellVal>> rows = new ArrayList<>(enriched.size());
        for (StudentResponse s : enriched) {
            StudentResponse.MembershipSummary m = s.latestMembership();
            rows.add(List.of(
                    ExcelExportUtils.integer(s.id()),
                    ExcelExportUtils.text(s.firstName()),
                    ExcelExportUtils.text(s.lastName()),
                    ExcelExportUtils.text(s.phone()),
                    ExcelExportUtils.text(s.email()),
                    ExcelExportUtils.date(s.registrationDate()),
                    ExcelExportUtils.text(ExcelExportUtils.studentStatusLabel(s.status())),
                    ExcelExportUtils.text(m != null ? m.planNameSnapshot() : "Sin membresía"),
                    ExcelExportUtils.date(m != null ? m.startDate() : null),
                    ExcelExportUtils.date(m != null ? m.endDate() : null),
                    ExcelExportUtils.text(m != null ? ExcelExportUtils.membershipStatusLabel(m.status()) : ""),
                    ExcelExportUtils.money(m != null ? m.price() : null),
                    ExcelExportUtils.money(s.totalPendingBalance()),
                    ExcelExportUtils.text(s.notes())
            ));
        }
        return ExcelExportUtils.buildWorkbook("Alumnos", columns, rows);
    }

    public String buildExportFilename(StudentOperationalFilter membershipFilter) {
        return "sportmedics-alumnos" + ExcelExportUtils.filterSlug(membershipFilter) + "-" + LocalDate.now(clock) + ".xlsx";
    }

    @Transactional
    public StudentResponse create(CreateStudentRequest request) {
        Student student = new Student();
        student.setFirstName(request.firstName().trim());
        student.setLastName(request.lastName().trim());
        student.setPhone(request.phone().trim());
        student.setEmail(normalizeOptionalEmail(request.email()));
        student.setRegistrationDate(request.registrationDate() != null ? request.registrationDate() : LocalDate.now(clock));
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

        return enrichStudents(List.of(saved), LocalDate.now(clock)).getFirst();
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

        return enrichStudents(List.of(saved), LocalDate.now(clock)).getFirst();
    }

    private List<StudentResponse> enrichStudents(List<Student> students, LocalDate today) {
        if (students.isEmpty()) {
            return List.of();
        }
        List<Long> studentIds = students.stream().map(Student::getId).toList();
        List<Membership> allMemberships = membershipRepository.findByStudentIdInOrderByEndDateDesc(studentIds);

        List<Long> membershipIds = allMemberships.stream().map(Membership::getId).toList();
        Map<Long, BigDecimal> paidByMembership = new HashMap<>();
        if (!membershipIds.isEmpty()) {
            for (Object[] row : paymentRepository.sumAmountByMembershipIdsAndStatus(membershipIds, PaymentStatus.VALID)) {
                Long memId = ((Number) row[0]).longValue();
                BigDecimal amount = (BigDecimal) row[1];
                paidByMembership.put(memId, amount != null ? amount : BigDecimal.ZERO);
            }
        }

        Map<Long, List<Membership>> membershipsByStudent = new HashMap<>();
        for (Membership m : allMemberships) {
            membershipsByStudent.computeIfAbsent(m.getStudent().getId(), k -> new ArrayList<>()).add(m);
        }

        LocalDate expiringCutoff = today.plusDays(7);
        List<StudentResponse> results = new ArrayList<>(students.size());

        for (Student student : students) {
            List<Membership> studentMemberships = membershipsByStudent.getOrDefault(student.getId(), List.of());
            BigDecimal totalPending = BigDecimal.ZERO;
            Membership chosen = null;

            for (Membership m : studentMemberships) {
                if (m.getStatus() == MembershipStatus.CANCELLED) {
                    continue;
                }
                BigDecimal paid = paidByMembership.getOrDefault(m.getId(), BigDecimal.ZERO);
                BigDecimal balance = m.getPrice().subtract(paid);
                if (balance.compareTo(BigDecimal.ZERO) > 0) {
                    totalPending = totalPending.add(balance);
                }
                if (chosen == null) {
                    chosen = m;
                } else {
                    boolean currentIsActive = m.getStatus() == MembershipStatus.ACTIVE && !m.getEndDate().isBefore(today);
                    boolean chosenIsActive = chosen.getStatus() == MembershipStatus.ACTIVE && !chosen.getEndDate().isBefore(today);
                    if (currentIsActive && !chosenIsActive) {
                        chosen = m;
                    }
                }
            }

            StudentResponse.MembershipSummary summary = null;
            if (chosen != null) {
                MembershipStatus effectiveStatus = (chosen.getStatus() == MembershipStatus.ACTIVE
                        && chosen.getEndDate().isBefore(today))
                        ? MembershipStatus.EXPIRED
                        : chosen.getStatus();
                BigDecimal paid = paidByMembership.getOrDefault(chosen.getId(), BigDecimal.ZERO)
                        .setScale(2, RoundingMode.HALF_UP);
                BigDecimal price = chosen.getPrice().setScale(2, RoundingMode.HALF_UP);
                BigDecimal balance = price.subtract(paid).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
                boolean expiringSoon = effectiveStatus == MembershipStatus.ACTIVE
                        && !chosen.getEndDate().isBefore(today)
                        && !chosen.getEndDate().isAfter(expiringCutoff);

                summary = new StudentResponse.MembershipSummary(
                        chosen.getId(),
                        chosen.getPlan().getId(),
                        chosen.getPlanNameSnapshot(),
                        chosen.getStartDate(),
                        chosen.getEndDate(),
                        price,
                        paid,
                        balance,
                        effectiveStatus,
                        expiringSoon
                );
            }

            results.add(StudentResponse.from(student, summary, totalPending));
        }

        return results;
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
