package cl.sportmedics.payment;

import cl.sportmedics.audit.service.AuditService;
import cl.sportmedics.common.enums.AuditAction;
import cl.sportmedics.common.enums.MembershipStatus;
import cl.sportmedics.common.enums.PaymentMethod;
import cl.sportmedics.common.enums.PaymentStatus;
import cl.sportmedics.common.enums.PaymentType;
import cl.sportmedics.common.enums.StudentStatus;
import cl.sportmedics.common.enums.UserRole;
import cl.sportmedics.common.exception.BusinessRuleException;
import cl.sportmedics.daily_pass.entity.DailyPassPlan;
import cl.sportmedics.daily_pass.repository.DailyPassPlanRepository;
import cl.sportmedics.membership.entity.Membership;
import cl.sportmedics.membership.entity.MembershipPlan;
import cl.sportmedics.membership.repository.MembershipRepository;
import cl.sportmedics.payment.dto.PaymentResponse;
import cl.sportmedics.payment.dto.RegisterPaymentRequest;
import cl.sportmedics.payment.dto.VoidPaymentRequest;
import cl.sportmedics.payment.entity.Payment;
import cl.sportmedics.payment.repository.PaymentRepository;
import cl.sportmedics.payment.service.PaymentService;
import cl.sportmedics.security.service.CurrentUserProvider;
import cl.sportmedics.student.entity.Student;
import cl.sportmedics.student.repository.StudentRepository;
import cl.sportmedics.user.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    private static final ZoneId ZONE = ZoneId.of("America/Santiago");
    private static final LocalDate FIXED_DATE = LocalDate.of(2026, 12, 5);

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private MembershipRepository membershipRepository;

    @Mock
    private DailyPassPlanRepository dailyPassPlanRepository;

    @Mock
    private StudentRepository studentRepository;

    @Mock
    private CurrentUserProvider currentUserProvider;

    @Mock
    private AuditService auditService;

    private PaymentService paymentService;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(FIXED_DATE.atTime(10, 30).atZone(ZONE).toInstant(), ZONE);
        paymentService = new PaymentService(
                paymentRepository,
                membershipRepository,
                dailyPassPlanRepository,
                studentRepository,
                currentUserProvider,
                auditService,
                fixedClock
        );
    }

    @Test
    void registerPartialMembershipPaymentSucceedsAndRecordsAudit() {
        Student student = student(1L);
        Membership membership = membership(10L, student, new BigDecimal("25000.00"), MembershipStatus.ACTIVE);
        User trainer = user(5L, UserRole.TRAINER);

        when(membershipRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(membership));
        when(paymentRepository.sumAmountByMembershipIdAndStatus(10L, PaymentStatus.VALID))
                .thenReturn(new BigDecimal("10000.00"));
        when(currentUserProvider.getCurrentUser()).thenReturn(trainer);
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> {
            Payment p = inv.getArgument(0);
            p.setId(500L);
            return p;
        });

        PaymentResponse response = paymentService.register(new RegisterPaymentRequest(
                PaymentType.MEMBERSHIP,
                10L,
                null,
                null,
                new BigDecimal("15000"),
                PaymentMethod.BANK_TRANSFER,
                null,
                null,
                "Transferencia segundo abono"
        ));

        assertThat(response.id()).isEqualTo(500L);
        assertThat(response.type()).isEqualTo(PaymentType.MEMBERSHIP);
        assertThat(response.status()).isEqualTo(PaymentStatus.VALID);
        assertThat(response.amount()).isEqualByComparingTo("15000.00");
        assertThat(response.studentId()).isEqualTo(1L);
        assertThat(response.membershipId()).isEqualTo(10L);
        assertThat(response.dailyPassPlanId()).isNull();
        assertThat(response.validOn()).isNull();
        assertThat(response.registeredById()).isEqualTo(5L);

        verify(auditService).record(eq(trainer), eq(AuditAction.PAYMENT_REGISTERED), eq("PAYMENT"), eq(500L), anyMap());
    }

    @Test
    void registerMembershipPaymentBlocksOverpaymentScholarshipAndCancelledMembership() {
        Student student = student(1L);
        Membership membership = membership(10L, student, new BigDecimal("25000.00"), MembershipStatus.ACTIVE);
        when(membershipRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(membership));
        when(paymentRepository.sumAmountByMembershipIdAndStatus(10L, PaymentStatus.VALID))
                .thenReturn(new BigDecimal("20000.00"));

        // Excede saldo pendiente ($5.000)
        assertThatThrownBy(() -> paymentService.register(new RegisterPaymentRequest(
                PaymentType.MEMBERSHIP, 10L, null, null, new BigDecimal("6000"),
                PaymentMethod.BANK_TRANSFER, null, null, null
        )))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("excede el saldo pendiente");

        // Membresía becada ($0) ya no tiene saldo pendiente
        Membership scholarship = membership(11L, student, BigDecimal.ZERO, MembershipStatus.ACTIVE);
        when(membershipRepository.findByIdForUpdate(11L)).thenReturn(Optional.of(scholarship));
        when(paymentRepository.sumAmountByMembershipIdAndStatus(11L, PaymentStatus.VALID))
                .thenReturn(BigDecimal.ZERO);

        assertThatThrownBy(() -> paymentService.register(new RegisterPaymentRequest(
                PaymentType.MEMBERSHIP, 11L, null, null, new BigDecimal("1000"),
                PaymentMethod.CASH, null, null, null
        )))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("no tiene saldo pendiente");

        // Membresía cancelada no acepta pagos
        Membership cancelled = membership(12L, student, new BigDecimal("25000.00"), MembershipStatus.CANCELLED);
        when(membershipRepository.findByIdForUpdate(12L)).thenReturn(Optional.of(cancelled));

        assertThatThrownBy(() -> paymentService.register(new RegisterPaymentRequest(
                PaymentType.MEMBERSHIP, 12L, null, null, new BigDecimal("5000"),
                PaymentMethod.CASH, null, null, null
        )))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("cancelada");
    }

    @Test
    void registerRejectsInconsistentMembershipAndDailyPassCombinations() {
        // MEMBERSHIP con dailyPassPlanId
        assertThatThrownBy(() -> paymentService.register(new RegisterPaymentRequest(
                PaymentType.MEMBERSHIP, 10L, 20L, null, new BigDecimal("5000"),
                PaymentMethod.CASH, null, null, null
        )))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("simultáneamente");

        // DAILY_PASS con membershipId
        assertThatThrownBy(() -> paymentService.register(new RegisterPaymentRequest(
                PaymentType.DAILY_PASS, 10L, 20L, null, new BigDecimal("3000"),
                PaymentMethod.CASH, null, null, null
        )))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("simultáneamente");

        // MEMBERSHIP con monto <= 0
        assertThatThrownBy(() -> paymentService.register(new RegisterPaymentRequest(
                PaymentType.MEMBERSHIP, 10L, null, null, BigDecimal.ZERO,
                PaymentMethod.CASH, null, null, null
        )))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("mayor que cero");
    }

    @Test
    void registerDailyPassSupportsAnonymousSaleDefaultCatalogPriceAndFutureValidOn() {
        DailyPassPlan passPlan = dailyPassPlan(20L, new BigDecimal("3000.00"), true);
        User trainer = user(5L, UserRole.TRAINER);

        when(dailyPassPlanRepository.findById(20L)).thenReturn(Optional.of(passPlan));
        when(currentUserProvider.getCurrentUser()).thenReturn(trainer);
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> {
            Payment p = inv.getArgument(0);
            p.setId(600L);
            return p;
        });

        LocalDate futureDate = FIXED_DATE.plusDays(3);
        PaymentResponse response = paymentService.register(new RegisterPaymentRequest(
                PaymentType.DAILY_PASS,
                null,
                20L,
                null,
                null,
                PaymentMethod.CASH,
                futureDate,
                null,
                "Visita sin ficha"
        ));

        assertThat(response.id()).isEqualTo(600L);
        assertThat(response.type()).isEqualTo(PaymentType.DAILY_PASS);
        assertThat(response.studentId()).isNull();
        assertThat(response.membershipId()).isNull();
        assertThat(response.dailyPassPlanId()).isEqualTo(20L);
        assertThat(response.amount()).isEqualByComparingTo("3000.00");
        assertThat(response.validOn()).isEqualTo(futureDate);
    }

    @Test
    void voidPaymentMarksVoidedWithMetadataAndBlocksDoubleVoid() {
        User trainer = user(5L, UserRole.TRAINER);
        User owner = user(1L, UserRole.OWNER);
        Payment payment = new Payment();
        payment.setId(700L);
        payment.setType(PaymentType.DAILY_PASS);
        payment.setStatus(PaymentStatus.VALID);
        payment.setAmount(new BigDecimal("3000.00"));
        payment.setMethod(PaymentMethod.BANK_TRANSFER);
        payment.setPaidAt(LocalDateTime.of(2026, 12, 5, 9, 0));
        payment.setValidOn(FIXED_DATE);
        payment.setDailyPassPlan(dailyPassPlan(20L, new BigDecimal("3000.00"), true));
        payment.setRegisteredBy(trainer);

        when(paymentRepository.findDetailedById(700L)).thenReturn(Optional.of(payment));
        when(currentUserProvider.getCurrentUser()).thenReturn(owner);
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        PaymentResponse voided = paymentService.voidPayment(700L, new VoidPaymentRequest("Transferencia duplicada"));

        assertThat(voided.status()).isEqualTo(PaymentStatus.VOIDED);
        assertThat(voided.voidedById()).isEqualTo(1L);
        assertThat(voided.voidReason()).isEqualTo("Transferencia duplicada");
        assertThat(voided.voidedAt()).isNotNull();

        verify(auditService).record(eq(owner), eq(AuditAction.PAYMENT_VOIDED), eq("PAYMENT"), eq(700L), anyMap());

        // Doble anulación bloqueada
        assertThatThrownBy(() -> paymentService.voidPayment(700L, new VoidPaymentRequest("Otro intento")))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("ya se encuentra anulado");
    }

    private Student student(Long id) {
        Student s = new Student();
        s.setId(id);
        s.setFirstName("Ana");
        s.setLastName("Silva");
        s.setPhone("+56911112222");
        s.setStatus(StudentStatus.ACTIVE);
        return s;
    }

    private Membership membership(Long id, Student student, BigDecimal price, MembershipStatus status) {
        MembershipPlan plan = new MembershipPlan();
        plan.setId(2L);
        plan.setName("Mensualidad general");
        plan.setDurationDays(30);
        plan.setPrice(new BigDecimal("25000.00"));

        Membership m = new Membership();
        m.setId(id);
        m.setStudent(student);
        m.setPlan(plan);
        m.setPlanNameSnapshot(plan.getName());
        m.setStartDate(FIXED_DATE);
        m.setEndDate(FIXED_DATE.plusDays(29));
        m.setDurationDays(30);
        m.setPrice(price);
        m.setStatus(status);
        return m;
    }

    private DailyPassPlan dailyPassPlan(Long id, BigDecimal price, boolean active) {
        DailyPassPlan p = new DailyPassPlan();
        p.setId(id);
        p.setName("Pase diario general");
        p.setPrice(price);
        p.setActive(active);
        return p;
    }

    private User user(Long id, UserRole role) {
        User u = new User();
        u.setId(id);
        u.setUsername(role.name().toLowerCase());
        u.setFullName("Usuario " + role.name());
        u.setRole(role);
        u.setActive(true);
        return u;
    }
}
