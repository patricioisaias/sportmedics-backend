package cl.sportmedics.payment.service;

import cl.sportmedics.audit.service.AuditService;
import cl.sportmedics.common.enums.AuditAction;
import cl.sportmedics.common.enums.MembershipStatus;
import cl.sportmedics.common.enums.PaymentMethod;
import cl.sportmedics.common.enums.PaymentStatus;
import cl.sportmedics.common.enums.PaymentType;
import cl.sportmedics.common.exception.BusinessRuleException;
import cl.sportmedics.common.exception.ResourceNotFoundException;
import cl.sportmedics.common.util.ExcelExportUtils;
import cl.sportmedics.common.util.ExcelExportUtils.CellVal;
import cl.sportmedics.common.util.ExcelExportUtils.ColumnSpec;
import cl.sportmedics.daily_pass.entity.DailyPassPlan;
import cl.sportmedics.daily_pass.repository.DailyPassPlanRepository;
import cl.sportmedics.membership.entity.Membership;
import cl.sportmedics.membership.repository.MembershipRepository;
import cl.sportmedics.payment.dto.PaymentResponse;
import cl.sportmedics.payment.dto.RegisterPaymentRequest;
import cl.sportmedics.payment.dto.VoidPaymentRequest;
import cl.sportmedics.payment.entity.Payment;
import cl.sportmedics.payment.repository.PaymentRepository;
import cl.sportmedics.payment.repository.PaymentSpecifications;
import cl.sportmedics.security.service.CurrentUserProvider;
import cl.sportmedics.student.entity.Student;
import cl.sportmedics.student.repository.StudentRepository;
import cl.sportmedics.user.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class PaymentService {

    private static final String ENTITY_NAME = "PAYMENT";

    private final PaymentRepository paymentRepository;
    private final MembershipRepository membershipRepository;
    private final DailyPassPlanRepository dailyPassPlanRepository;
    private final StudentRepository studentRepository;
    private final CurrentUserProvider currentUserProvider;
    private final AuditService auditService;
    private final Clock clock;

    public PaymentService(
            PaymentRepository paymentRepository,
            MembershipRepository membershipRepository,
            DailyPassPlanRepository dailyPassPlanRepository,
            StudentRepository studentRepository,
            CurrentUserProvider currentUserProvider,
            AuditService auditService,
            Clock clock
    ) {
        this.paymentRepository = paymentRepository;
        this.membershipRepository = membershipRepository;
        this.dailyPassPlanRepository = dailyPassPlanRepository;
        this.studentRepository = studentRepository;
        this.currentUserProvider = currentUserProvider;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Page<PaymentResponse> findAll(
            PaymentType type,
            PaymentStatus status,
            PaymentMethod method,
            Long studentId,
            Long membershipId,
            LocalDate fromDate,
            LocalDate toDate,
            Pageable pageable
    ) {
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new BusinessRuleException("La fecha inicial no puede ser posterior a la fecha final");
        }
        return paymentRepository.findAll(
                PaymentSpecifications.withFilters(type, status, method, studentId, membershipId, fromDate, toDate),
                pageable
        ).map(PaymentResponse::from);
    }

    @Transactional(readOnly = true)
    public byte[] exportExcel(
            PaymentType type,
            PaymentStatus status,
            PaymentMethod method,
            Long studentId,
            Long membershipId,
            LocalDate fromDate,
            LocalDate toDate
    ) {
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new BusinessRuleException("La fecha inicial no puede ser posterior a la fecha final");
        }
        List<Payment> payments = paymentRepository.findAll(
                PaymentSpecifications.withFilters(type, status, method, studentId, membershipId, fromDate, toDate),
                Sort.by(Sort.Direction.DESC, "paidAt")
        );
        List<ColumnSpec> columns = List.of(
                new ColumnSpec("ID", 8),
                new ColumnSpec("Fecha Pago", 19),
                new ColumnSpec("Tipo", 15),
                new ColumnSpec("Estado", 12),
                new ColumnSpec("Alumno", 24),
                new ColumnSpec("Plan / Producto", 24),
                new ColumnSpec("Método", 16),
                new ColumnSpec("Monto", 16),
                new ColumnSpec("Válido Para", 14),
                new ColumnSpec("Registrado Por", 22),
                new ColumnSpec("Descripción", 30),
                new ColumnSpec("Motivo Anulación", 28)
        );
        List<List<CellVal>> rows = payments.stream()
                .map(PaymentResponse::from)
                .map(p -> List.of(
                        ExcelExportUtils.integer(p.id()),
                        ExcelExportUtils.dateTime(p.paidAt()),
                        ExcelExportUtils.text(ExcelExportUtils.paymentTypeLabel(p.type())),
                        ExcelExportUtils.text(ExcelExportUtils.paymentStatusLabel(p.status())),
                        ExcelExportUtils.text(p.studentFullName() != null ? p.studentFullName() : "Anónimo"),
                        ExcelExportUtils.text(p.membershipPlanName() != null
                                ? p.membershipPlanName()
                                : (p.dailyPassPlanName() != null ? p.dailyPassPlanName() : "")),
                        ExcelExportUtils.text(ExcelExportUtils.paymentMethodLabel(p.method())),
                        ExcelExportUtils.money(p.amount()),
                        ExcelExportUtils.date(p.validOn()),
                        ExcelExportUtils.text(p.registeredByName()),
                        ExcelExportUtils.text(p.description()),
                        ExcelExportUtils.text(p.voidReason())
                ))
                .toList();
        return ExcelExportUtils.buildWorkbook("Pagos", columns, rows);
    }

    public String buildExportFilename() {
        return "sportmedics-pagos-" + LocalDate.now(clock) + ".xlsx";
    }

    @Transactional(readOnly = true)
    public PaymentResponse findById(Long id) {
        return PaymentResponse.from(getDetailedPaymentOrThrow(id));
    }

    @Transactional(readOnly = true)
    public Page<PaymentResponse> findByStudentId(Long studentId, Pageable pageable) {
        if (!studentRepository.existsById(studentId)) {
            throw new ResourceNotFoundException("Alumno", studentId);
        }
        return paymentRepository.findByStudentIdOrderByPaidAtDesc(studentId, pageable)
                .map(PaymentResponse::from);
    }

    @Transactional(readOnly = true)
    public List<PaymentResponse> findByMembershipId(Long membershipId) {
        if (!membershipRepository.existsById(membershipId)) {
            throw new ResourceNotFoundException("Membresía", membershipId);
        }
        return paymentRepository.findByMembershipIdOrderByPaidAtDesc(membershipId).stream()
                .map(PaymentResponse::from)
                .toList();
    }

    @Transactional
    public PaymentResponse register(RegisterPaymentRequest request) {
        return switch (request.type()) {
            case MEMBERSHIP -> registerMembershipPayment(request);
            case DAILY_PASS -> registerDailyPassPayment(request);
        };
    }

    @Transactional
    public PaymentResponse voidPayment(Long id, VoidPaymentRequest request) {
        Payment payment = getDetailedPaymentOrThrow(id);
        if (payment.getStatus() == PaymentStatus.VOIDED) {
            throw new BusinessRuleException("El pago ya se encuentra anulado");
        }

        User actor = currentUserProvider.getCurrentUser();
        LocalDateTime now = LocalDateTime.now(clock);
        String reason = request.reason().trim();

        payment.setStatus(PaymentStatus.VOIDED);
        payment.setVoidedAt(now);
        payment.setVoidedBy(actor);
        payment.setVoidReason(reason);

        Payment saved = paymentRepository.save(payment);

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("type", saved.getType().name());
        details.put("amount", saved.getAmount().toPlainString());
        details.put("reason", reason);
        if (saved.getMembership() != null) {
            details.put("membershipId", saved.getMembership().getId());
        }
        if (saved.getDailyPassPlan() != null) {
            details.put("dailyPassPlanId", saved.getDailyPassPlan().getId());
        }
        auditService.record(actor, AuditAction.PAYMENT_VOIDED, ENTITY_NAME, saved.getId(), details);

        return PaymentResponse.from(saved);
    }

    private PaymentResponse registerMembershipPayment(RegisterPaymentRequest request) {
        if (request.membershipId() == null) {
            throw new BusinessRuleException("Un pago de tipo MEMBERSHIP debe asociarse a una membresía");
        }
        if (request.dailyPassPlanId() != null) {
            throw new BusinessRuleException("Un pago de membresía no puede asociarse simultáneamente a un pase diario");
        }
        if (request.validOn() != null) {
            throw new BusinessRuleException("Un pago de membresía no utiliza fecha de validez de pase diario (validOn)");
        }
        if (request.amount() == null || request.amount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleException("El monto del pago de membresía es obligatorio y debe ser mayor que cero");
        }

        Membership membership = membershipRepository.findByIdForUpdate(request.membershipId())
                .orElseThrow(() -> new ResourceNotFoundException("Membresía", request.membershipId()));

        if (request.studentId() != null && !request.studentId().equals(membership.getStudent().getId())) {
            throw new BusinessRuleException("El alumno enviado no corresponde al titular de la membresía");
        }
        if (membership.getStatus() == MembershipStatus.CANCELLED) {
            throw new BusinessRuleException("No se puede registrar un pago sobre una membresía cancelada");
        }

        BigDecimal amount = request.amount().setScale(2, RoundingMode.HALF_UP);
        BigDecimal alreadyPaid = paymentRepository.sumAmountByMembershipIdAndStatus(membership.getId(), PaymentStatus.VALID);
        BigDecimal safeAlreadyPaid = alreadyPaid != null ? alreadyPaid : BigDecimal.ZERO;
        BigDecimal remainingBalance = membership.getPrice().subtract(safeAlreadyPaid).setScale(2, RoundingMode.HALF_UP);

        if (remainingBalance.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleException("La membresía ya no tiene saldo pendiente por pagar");
        }
        if (amount.compareTo(remainingBalance) > 0) {
            throw new BusinessRuleException(
                    "El monto del pago (" + amount.toPlainString()
                            + ") excede el saldo pendiente de la membresía (" + remainingBalance.toPlainString() + ")"
            );
        }

        User actor = currentUserProvider.getCurrentUser();
        Payment payment = new Payment();
        payment.setType(PaymentType.MEMBERSHIP);
        payment.setStatus(PaymentStatus.VALID);
        payment.setStudent(membership.getStudent());
        payment.setMembership(membership);
        payment.setDailyPassPlan(null);
        payment.setValidOn(null);
        payment.setAmount(amount);
        payment.setMethod(request.method());
        payment.setPaidAt(request.paidAt() != null ? request.paidAt() : LocalDateTime.now(clock));
        payment.setDescription(normalizeOptionalText(request.description()));
        payment.setRegisteredBy(actor);

        Payment saved = paymentRepository.save(payment);

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("type", PaymentType.MEMBERSHIP.name());
        details.put("membershipId", membership.getId());
        details.put("studentId", membership.getStudent().getId());
        details.put("amount", saved.getAmount().toPlainString());
        details.put("method", saved.getMethod().name());
        details.put("remainingBalanceAfter", remainingBalance.subtract(amount).toPlainString());
        auditService.record(actor, AuditAction.PAYMENT_REGISTERED, ENTITY_NAME, saved.getId(), details);

        return PaymentResponse.from(saved);
    }

    private PaymentResponse registerDailyPassPayment(RegisterPaymentRequest request) {
        if (request.dailyPassPlanId() == null) {
            throw new BusinessRuleException("Una venta de tipo DAILY_PASS debe asociarse a un plan de pase diario");
        }
        if (request.membershipId() != null) {
            throw new BusinessRuleException("Una venta de pase diario no puede asociarse simultáneamente a una membresía");
        }

        DailyPassPlan plan = dailyPassPlanRepository.findById(request.dailyPassPlanId())
                .orElseThrow(() -> new ResourceNotFoundException("Plan de pase diario", request.dailyPassPlanId()));
        if (!plan.isActive()) {
            throw new BusinessRuleException("No se puede vender un plan de pase diario inactivo");
        }

        Student student = null;
        if (request.studentId() != null) {
            student = studentRepository.findById(request.studentId())
                    .orElseThrow(() -> new ResourceNotFoundException("Alumno", request.studentId()));
        }

        BigDecimal rawAmount = request.amount() != null ? request.amount() : plan.getPrice();
        if (rawAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleException("El monto cobrado del pase diario debe ser mayor que cero");
        }
        BigDecimal amount = rawAmount.setScale(2, RoundingMode.HALF_UP);
        LocalDate validOn = request.validOn() != null ? request.validOn() : LocalDate.now(clock);

        User actor = currentUserProvider.getCurrentUser();
        Payment payment = new Payment();
        payment.setType(PaymentType.DAILY_PASS);
        payment.setStatus(PaymentStatus.VALID);
        payment.setStudent(student);
        payment.setMembership(null);
        payment.setDailyPassPlan(plan);
        payment.setValidOn(validOn);
        payment.setAmount(amount);
        payment.setMethod(request.method());
        payment.setPaidAt(request.paidAt() != null ? request.paidAt() : LocalDateTime.now(clock));
        payment.setDescription(normalizeOptionalText(request.description()));
        payment.setRegisteredBy(actor);

        Payment saved = paymentRepository.save(payment);

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("type", PaymentType.DAILY_PASS.name());
        details.put("dailyPassPlanId", plan.getId());
        details.put("catalogPrice", plan.getPrice().toPlainString());
        details.put("amount", saved.getAmount().toPlainString());
        details.put("method", saved.getMethod().name());
        details.put("validOn", saved.getValidOn().toString());
        if (student != null) {
            details.put("studentId", student.getId());
        }
        auditService.record(actor, AuditAction.PAYMENT_REGISTERED, ENTITY_NAME, saved.getId(), details);

        return PaymentResponse.from(saved);
    }

    private Payment getDetailedPaymentOrThrow(Long id) {
        return paymentRepository.findDetailedById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Pago", id));
    }

    private String normalizeOptionalText(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        return text.trim();
    }
}
