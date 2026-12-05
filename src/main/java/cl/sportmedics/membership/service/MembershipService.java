package cl.sportmedics.membership.service;

import cl.sportmedics.audit.service.AuditService;
import cl.sportmedics.common.enums.AuditAction;
import cl.sportmedics.common.enums.MembershipStatus;
import cl.sportmedics.common.enums.PaymentStatus;
import cl.sportmedics.common.enums.StudentStatus;
import cl.sportmedics.common.exception.BusinessRuleException;
import cl.sportmedics.common.exception.ConflictException;
import cl.sportmedics.common.exception.ResourceNotFoundException;
import cl.sportmedics.membership.dto.CreateMembershipRequest;
import cl.sportmedics.membership.dto.MembershipResponse;
import cl.sportmedics.membership.dto.RenewMembershipRequest;
import cl.sportmedics.membership.entity.Membership;
import cl.sportmedics.membership.entity.MembershipPlan;
import cl.sportmedics.membership.repository.MembershipPlanRepository;
import cl.sportmedics.membership.repository.MembershipRepository;
import cl.sportmedics.membership.repository.MembershipSpecifications;
import cl.sportmedics.payment.repository.PaymentRepository;
import cl.sportmedics.security.service.CurrentUserProvider;
import cl.sportmedics.student.entity.Student;
import cl.sportmedics.student.repository.StudentRepository;
import cl.sportmedics.user.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class MembershipService {

    private static final String ENTITY_NAME = "MEMBERSHIP";
    private static final int MAX_EXPIRING_DAYS = 365;

    private final MembershipRepository membershipRepository;
    private final MembershipPlanRepository membershipPlanRepository;
    private final StudentRepository studentRepository;
    private final PaymentRepository paymentRepository;
    private final CurrentUserProvider currentUserProvider;
    private final AuditService auditService;
    private final Clock clock;

    public MembershipService(
            MembershipRepository membershipRepository,
            MembershipPlanRepository membershipPlanRepository,
            StudentRepository studentRepository,
            PaymentRepository paymentRepository,
            CurrentUserProvider currentUserProvider,
            AuditService auditService,
            Clock clock
    ) {
        this.membershipRepository = membershipRepository;
        this.membershipPlanRepository = membershipPlanRepository;
        this.studentRepository = studentRepository;
        this.paymentRepository = paymentRepository;
        this.currentUserProvider = currentUserProvider;
        this.auditService = auditService;
        this.clock = clock;
    }

    public static LocalDate calculateEndDate(LocalDate startDate, int durationDays) {
        if (durationDays <= 0) {
            throw new BusinessRuleException("La duración de la membresía debe ser mayor que cero");
        }
        return startDate.plusDays(durationDays - 1L);
    }

    public MembershipStatus resolveEffectiveStatus(Membership membership, LocalDate today) {
        if (membership.getStatus() == MembershipStatus.ACTIVE && membership.getEndDate().isBefore(today)) {
            return MembershipStatus.EXPIRED;
        }
        return membership.getStatus();
    }

    @Transactional(readOnly = true)
    public Page<MembershipResponse> findAll(Long studentId, MembershipStatus status, Pageable pageable) {
        LocalDate today = LocalDate.now(clock);
        Page<Membership> page = membershipRepository.findAll(
                MembershipSpecifications.withFilters(studentId, status, today),
                pageable
        );
        Map<Long, BigDecimal> paidByMembership = loadValidPaidAmounts(page.getContent());
        return page.map(m -> MembershipResponse.from(
                m,
                resolveEffectiveStatus(m, today),
                paidByMembership.getOrDefault(m.getId(), BigDecimal.ZERO)
        ));
    }

    @Transactional(readOnly = true)
    public MembershipResponse findById(Long id) {
        Membership membership = getDetailedMembershipOrThrow(id);
        LocalDate today = LocalDate.now(clock);
        BigDecimal paidAmount = paymentRepository.sumAmountByMembershipIdAndStatus(id, PaymentStatus.VALID);
        return MembershipResponse.from(membership, resolveEffectiveStatus(membership, today), paidAmount);
    }

    @Transactional(readOnly = true)
    public List<MembershipResponse> findByStudentId(Long studentId) {
        if (!studentRepository.existsById(studentId)) {
            throw new ResourceNotFoundException("Alumno", studentId);
        }
        LocalDate today = LocalDate.now(clock);
        List<Membership> memberships = membershipRepository.findByStudentIdOrderByStartDateDesc(studentId);
        Map<Long, BigDecimal> paidByMembership = loadValidPaidAmounts(memberships);
        return memberships.stream()
                .map(m -> MembershipResponse.from(
                        m,
                        resolveEffectiveStatus(m, today),
                        paidByMembership.getOrDefault(m.getId(), BigDecimal.ZERO)
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<MembershipResponse> findExpiring(int days) {
        if (days < 0 || days > MAX_EXPIRING_DAYS) {
            throw new BusinessRuleException("El rango de días para vencimientos debe estar entre 0 y " + MAX_EXPIRING_DAYS);
        }
        LocalDate today = LocalDate.now(clock);
        LocalDate limitDate = today.plusDays(days);
        List<Membership> memberships = membershipRepository.findByStatusAndEndDateBetweenOrderByEndDateAsc(
                MembershipStatus.ACTIVE,
                today,
                limitDate
        );
        Map<Long, BigDecimal> paidByMembership = loadValidPaidAmounts(memberships);
        return memberships.stream()
                .map(m -> MembershipResponse.from(
                        m,
                        resolveEffectiveStatus(m, today),
                        paidByMembership.getOrDefault(m.getId(), BigDecimal.ZERO)
                ))
                .toList();
    }

    @Transactional
    public MembershipResponse create(CreateMembershipRequest request) {
        Student student = studentRepository.findById(request.studentId())
                .orElseThrow(() -> new ResourceNotFoundException("Alumno", request.studentId()));
        ensureStudentIsActive(student);

        MembershipPlan plan = membershipPlanRepository.findById(request.planId())
                .orElseThrow(() -> new ResourceNotFoundException("Plan de membresía", request.planId()));
        ensurePlanIsActive(plan);

        LocalDate today = LocalDate.now(clock);
        LocalDate startDate = request.startDate() != null ? request.startDate() : today;
        LocalDate endDate = calculateEndDate(startDate, plan.getDurationDays());

        ensureNoOverlap(student.getId(), startDate, endDate);

        BigDecimal agreedPrice = resolveAgreedPrice(request.agreedPrice(), plan.getPrice());
        User actor = currentUserProvider.getCurrentUser();
        Membership saved = buildAndSaveMembership(student, plan, startDate, endDate, agreedPrice, actor);

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("studentId", student.getId());
        details.put("planId", plan.getId());
        details.put("planNameSnapshot", saved.getPlanNameSnapshot());
        details.put("startDate", saved.getStartDate().toString());
        details.put("endDate", saved.getEndDate().toString());
        details.put("durationDays", saved.getDurationDays());
        details.put("catalogPrice", plan.getPrice().toPlainString());
        details.put("price", saved.getPrice().toPlainString());
        details.put("scholarship", saved.getPrice().compareTo(BigDecimal.ZERO) == 0);
        auditService.record(actor, AuditAction.MEMBERSHIP_CREATED, ENTITY_NAME, saved.getId(), details);

        return MembershipResponse.from(saved, resolveEffectiveStatus(saved, today), BigDecimal.ZERO);
    }

    @Transactional
    public MembershipResponse renew(Long previousMembershipId, RenewMembershipRequest request) {
        Membership previous = getDetailedMembershipOrThrow(previousMembershipId);
        if (previous.getStatus() == MembershipStatus.CANCELLED) {
            throw new BusinessRuleException("No se puede renovar una membresía cancelada; contrata una nueva membresía");
        }

        Student student = previous.getStudent();
        ensureStudentIsActive(student);

        MembershipPlan plan = (request != null && request.planId() != null)
                ? membershipPlanRepository.findById(request.planId())
                        .orElseThrow(() -> new ResourceNotFoundException("Plan de membresía", request.planId()))
                : previous.getPlan();
        ensurePlanIsActive(plan);

        LocalDate today = LocalDate.now(clock);
        LocalDate startDate;
        if (request != null && request.startDate() != null) {
            startDate = request.startDate();
        } else if (!previous.getEndDate().isBefore(today)) {
            startDate = previous.getEndDate().plusDays(1);
        } else {
            startDate = today;
        }
        LocalDate endDate = calculateEndDate(startDate, plan.getDurationDays());

        ensureNoOverlap(student.getId(), startDate, endDate);

        BigDecimal requestedPrice = request != null ? request.agreedPrice() : null;
        BigDecimal agreedPrice = resolveAgreedPrice(requestedPrice, plan.getPrice());
        User actor = currentUserProvider.getCurrentUser();
        Membership saved = buildAndSaveMembership(student, plan, startDate, endDate, agreedPrice, actor);

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("previousMembershipId", previous.getId());
        details.put("studentId", student.getId());
        details.put("planId", plan.getId());
        details.put("planNameSnapshot", saved.getPlanNameSnapshot());
        details.put("startDate", saved.getStartDate().toString());
        details.put("endDate", saved.getEndDate().toString());
        details.put("durationDays", saved.getDurationDays());
        details.put("catalogPrice", plan.getPrice().toPlainString());
        details.put("price", saved.getPrice().toPlainString());
        details.put("scholarship", saved.getPrice().compareTo(BigDecimal.ZERO) == 0);
        auditService.record(actor, AuditAction.MEMBERSHIP_RENEWED, ENTITY_NAME, saved.getId(), details);

        return MembershipResponse.from(saved, resolveEffectiveStatus(saved, today), BigDecimal.ZERO);
    }

    @Transactional
    public MembershipResponse cancel(Long id) {
        Membership membership = getDetailedMembershipOrThrow(id);
        LocalDate today = LocalDate.now(clock);
        MembershipStatus effectiveStatus = resolveEffectiveStatus(membership, today);

        if (effectiveStatus == MembershipStatus.CANCELLED) {
            throw new BusinessRuleException("La membresía ya se encuentra cancelada");
        }
        if (effectiveStatus == MembershipStatus.EXPIRED) {
            throw new BusinessRuleException("No se puede cancelar una membresía vencida");
        }

        membership.setStatus(MembershipStatus.CANCELLED);
        Membership saved = membershipRepository.save(membership);

        User actor = currentUserProvider.getCurrentUser();
        auditService.record(actor, AuditAction.MEMBERSHIP_CANCELLED, ENTITY_NAME, saved.getId(), Map.of(
                "studentId", saved.getStudent().getId(),
                "previousStatus", effectiveStatus.name(),
                "newStatus", MembershipStatus.CANCELLED.name()
        ));

        BigDecimal paidAmount = paymentRepository.sumAmountByMembershipIdAndStatus(saved.getId(), PaymentStatus.VALID);
        return MembershipResponse.from(saved, MembershipStatus.CANCELLED, paidAmount);
    }

    private Membership buildAndSaveMembership(
            Student student,
            MembershipPlan plan,
            LocalDate startDate,
            LocalDate endDate,
            BigDecimal agreedPrice,
            User actor
    ) {
        Membership membership = new Membership();
        membership.setStudent(student);
        membership.setPlan(plan);
        membership.setPlanNameSnapshot(plan.getName());
        membership.setStartDate(startDate);
        membership.setEndDate(endDate);
        membership.setDurationDays(plan.getDurationDays());
        membership.setPrice(agreedPrice);
        membership.setStatus(MembershipStatus.ACTIVE);
        membership.setCreatedBy(actor);
        return membershipRepository.save(membership);
    }

    private BigDecimal resolveAgreedPrice(BigDecimal requestedPrice, BigDecimal catalogPrice) {
        if (requestedPrice == null) {
            return catalogPrice.setScale(2, RoundingMode.HALF_UP);
        }
        if (requestedPrice.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessRuleException("El precio acordado no puede ser negativo");
        }
        return requestedPrice.setScale(2, RoundingMode.HALF_UP);
    }

    private Membership getDetailedMembershipOrThrow(Long id) {
        return membershipRepository.findDetailedById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Membresía", id));
    }

    private void ensureStudentIsActive(Student student) {
        if (student.getStatus() != StudentStatus.ACTIVE) {
            throw new BusinessRuleException(
                    "No se puede contratar o renovar membresía para un alumno con estado " + student.getStatus()
            );
        }
    }

    private void ensurePlanIsActive(MembershipPlan plan) {
        if (!plan.isActive()) {
            throw new BusinessRuleException("No se puede contratar un plan de membresía inactivo");
        }
    }

    private void ensureNoOverlap(Long studentId, LocalDate startDate, LocalDate endDate) {
        if (membershipRepository.existsOverlappingActiveMembership(studentId, startDate, endDate)) {
            throw new ConflictException(
                    "El alumno ya posee una membresía activa que se solapa con el período "
                            + startDate + " a " + endDate
            );
        }
    }

    private Map<Long, BigDecimal> loadValidPaidAmounts(List<Membership> memberships) {
        if (memberships.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = memberships.stream().map(Membership::getId).toList();
        List<Object[]> rows = paymentRepository.sumAmountByMembershipIdsAndStatus(ids, PaymentStatus.VALID);
        Map<Long, BigDecimal> totals = new HashMap<>();
        for (Object[] row : rows) {
            Long membershipId = ((Number) row[0]).longValue();
            BigDecimal amount = (BigDecimal) row[1];
            totals.put(membershipId, amount != null ? amount : BigDecimal.ZERO);
        }
        return totals;
    }
}
