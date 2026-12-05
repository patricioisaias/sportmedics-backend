package cl.sportmedics.membership;

import cl.sportmedics.audit.service.AuditService;
import cl.sportmedics.common.enums.AuditAction;
import cl.sportmedics.common.enums.MembershipStatus;
import cl.sportmedics.common.enums.PaymentStatus;
import cl.sportmedics.common.enums.StudentStatus;
import cl.sportmedics.common.enums.UserRole;
import cl.sportmedics.common.exception.BusinessRuleException;
import cl.sportmedics.common.exception.ConflictException;
import cl.sportmedics.membership.dto.CreateMembershipRequest;
import cl.sportmedics.membership.dto.MembershipResponse;
import cl.sportmedics.membership.dto.RenewMembershipRequest;
import cl.sportmedics.membership.entity.Membership;
import cl.sportmedics.membership.entity.MembershipPlan;
import cl.sportmedics.membership.repository.MembershipPlanRepository;
import cl.sportmedics.membership.repository.MembershipRepository;
import cl.sportmedics.membership.service.MembershipService;
import cl.sportmedics.payment.repository.PaymentRepository;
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
class MembershipServiceTest {

    private static final ZoneId ZONE = ZoneId.of("America/Santiago");

    @Mock
    private MembershipRepository membershipRepository;

    @Mock
    private MembershipPlanRepository membershipPlanRepository;

    @Mock
    private StudentRepository studentRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private CurrentUserProvider currentUserProvider;

    @Mock
    private AuditService auditService;

    private MembershipService membershipService;

    @BeforeEach
    void setUp() {
        membershipService = createServiceAt(LocalDate.of(2026, 12, 5));
    }

    private MembershipService createServiceAt(LocalDate fixedDate) {
        Clock fixedClock = Clock.fixed(fixedDate.atStartOfDay(ZONE).toInstant(), ZONE);
        return new MembershipService(
                membershipRepository,
                membershipPlanRepository,
                studentRepository,
                paymentRepository,
                currentUserProvider,
                auditService,
                fixedClock
        );
    }

    @Test
    void calculateEndDateIsInclusiveFor30DaysAndSingleDay() {
        // RN02: 30 días desde el 1 de diciembre vence el 30 de diciembre
        assertThat(MembershipService.calculateEndDate(LocalDate.of(2026, 12, 1), 30))
                .isEqualTo(LocalDate.of(2026, 12, 30));

        // 1 día iniciado el 1 de diciembre vence el mismo 1 de diciembre
        assertThat(MembershipService.calculateEndDate(LocalDate.of(2026, 12, 1), 1))
                .isEqualTo(LocalDate.of(2026, 12, 1));
    }

    @Test
    void createSnapshotsPlanPriceDurationAndCalculatesInclusiveEndDate() {
        Student student = activeStudent(1L);
        MembershipPlan plan = plan(2L, "Mensualidad general", 30, new BigDecimal("25000.00"), true);
        User actor = actor(10L);

        when(studentRepository.findById(1L)).thenReturn(Optional.of(student));
        when(membershipPlanRepository.findById(2L)).thenReturn(Optional.of(plan));
        when(membershipRepository.existsOverlappingActiveMembership(
                1L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 30)
        )).thenReturn(false);
        when(currentUserProvider.getCurrentUser()).thenReturn(actor);
        when(membershipRepository.save(any(Membership.class))).thenAnswer(inv -> {
            Membership m = inv.getArgument(0);
            m.setId(100L);
            return m;
        });

        MembershipResponse response = membershipService.create(
                new CreateMembershipRequest(1L, 2L, LocalDate.of(2026, 12, 1))
        );

        // RN06: cambiar precio del plan posteriormente no altera la membresía creada
        plan.setPrice(new BigDecimal("32000.00"));
        plan.setName("Otro nombre");

        assertThat(response.id()).isEqualTo(100L);
        assertThat(response.planNameSnapshot()).isEqualTo("Mensualidad general");
        assertThat(response.durationDays()).isEqualTo(30);
        assertThat(response.price()).isEqualByComparingTo("25000.00");
        assertThat(response.paidAmount()).isEqualByComparingTo("0.00");
        assertThat(response.balance()).isEqualByComparingTo("25000.00");
        assertThat(response.startDate()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(response.endDate()).isEqualTo(LocalDate.of(2026, 12, 30));
        assertThat(response.status()).isEqualTo(MembershipStatus.ACTIVE);

        verify(auditService).record(eq(actor), eq(AuditAction.MEMBERSHIP_CREATED), eq("MEMBERSHIP"), eq(100L), anyMap());
    }

    @Test
    void earlyRenewalStartsNextDayAfterPreviousEndDate() {
        // Hoy es 20 dic; membresía vigente vence 30 dic -> renovación anticipada inicia 31 dic
        membershipService = createServiceAt(LocalDate.of(2026, 12, 20));
        Student student = activeStudent(1L);
        MembershipPlan plan = plan(2L, "Mensualidad general", 30, new BigDecimal("25000.00"), true);
        User actor = actor(10L);
        Membership previous = membership(
                50L, student, plan, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 30), MembershipStatus.ACTIVE, actor
        );

        when(membershipRepository.findDetailedById(50L)).thenReturn(Optional.of(previous));
        when(membershipRepository.existsOverlappingActiveMembership(
                1L, LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 29)
        )).thenReturn(false);
        when(currentUserProvider.getCurrentUser()).thenReturn(actor);
        when(membershipRepository.save(any(Membership.class))).thenAnswer(inv -> {
            Membership m = inv.getArgument(0);
            m.setId(51L);
            return m;
        });

        MembershipResponse renewed = membershipService.renew(50L, new RenewMembershipRequest(null, null));

        assertThat(renewed.id()).isEqualTo(51L);
        assertThat(renewed.startDate()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(renewed.endDate()).isEqualTo(LocalDate.of(2027, 1, 29));
        // RN05: membresía previa permanece intacta
        assertThat(previous.getStartDate()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(previous.getEndDate()).isEqualTo(LocalDate.of(2026, 12, 30));

        verify(auditService).record(eq(actor), eq(AuditAction.MEMBERSHIP_RENEWED), eq("MEMBERSHIP"), eq(51L), anyMap());
    }

    @Test
    void renewalOfExpiredMembershipStartsTodayByDefault() {
        // Hoy es 5 dic; membresía anterior venció el 15 nov -> inicia hoy 5 dic
        Student student = activeStudent(1L);
        MembershipPlan plan = plan(2L, "Mensualidad general", 30, new BigDecimal("25000.00"), true);
        User actor = actor(10L);
        Membership expired = membership(
                60L, student, plan, LocalDate.of(2026, 10, 17), LocalDate.of(2026, 11, 15), MembershipStatus.ACTIVE, actor
        );

        when(membershipRepository.findDetailedById(60L)).thenReturn(Optional.of(expired));
        when(membershipRepository.existsOverlappingActiveMembership(
                1L, LocalDate.of(2026, 12, 5), LocalDate.of(2027, 1, 3)
        )).thenReturn(false);
        when(currentUserProvider.getCurrentUser()).thenReturn(actor);
        when(membershipRepository.save(any(Membership.class))).thenAnswer(inv -> {
            Membership m = inv.getArgument(0);
            m.setId(61L);
            return m;
        });

        MembershipResponse renewed = membershipService.renew(60L, null);

        assertThat(renewed.startDate()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(renewed.endDate()).isEqualTo(LocalDate.of(2027, 1, 3));
    }

    @Test
    void createRejectsInactiveStudentInactivePlanAndOverlappingPeriod() {
        Student inactiveStudent = activeStudent(1L);
        inactiveStudent.setStatus(StudentStatus.SUSPENDED);
        when(studentRepository.findById(1L)).thenReturn(Optional.of(inactiveStudent));

        assertThatThrownBy(() -> membershipService.create(new CreateMembershipRequest(1L, 2L, null)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("SUSPENDED");

        Student activeStudent = activeStudent(2L);
        MembershipPlan inactivePlan = plan(3L, "Plan viejo", 30, new BigDecimal("20000.00"), false);
        when(studentRepository.findById(2L)).thenReturn(Optional.of(activeStudent));
        when(membershipPlanRepository.findById(3L)).thenReturn(Optional.of(inactivePlan));

        assertThatThrownBy(() -> membershipService.create(new CreateMembershipRequest(2L, 3L, null)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("inactivo");

        MembershipPlan activePlan = plan(4L, "Plan activo", 30, new BigDecimal("25000.00"), true);
        when(membershipPlanRepository.findById(4L)).thenReturn(Optional.of(activePlan));
        when(membershipRepository.existsOverlappingActiveMembership(any(), any(), any())).thenReturn(true);

        assertThatThrownBy(() -> membershipService.create(new CreateMembershipRequest(2L, 4L, LocalDate.of(2026, 12, 1))))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("solapa");
    }

    @Test
    void findByIdComputesEffectiveExpiredStatusAndBalanceFromValidPayments() {
        Student student = activeStudent(1L);
        MembershipPlan plan = plan(2L, "Mensualidad", 30, new BigDecimal("25000.00"), true);
        User actor = actor(10L);
        Membership pastMembership = membership(
                70L, student, plan, LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 30), MembershipStatus.ACTIVE, actor
        );

        when(membershipRepository.findDetailedById(70L)).thenReturn(Optional.of(pastMembership));
        when(paymentRepository.sumAmountByMembershipIdAndStatus(70L, PaymentStatus.VALID))
                .thenReturn(new BigDecimal("10000.00"));

        MembershipResponse response = membershipService.findById(70L);

        assertThat(response.status()).isEqualTo(MembershipStatus.EXPIRED);
        assertThat(response.paidAmount()).isEqualByComparingTo("10000.00");
        assertThat(response.balance()).isEqualByComparingTo("15000.00");
    }

    @Test
    void cancelBlocksAlreadyExpiredOrCancelledMemberships() {
        Student student = activeStudent(1L);
        MembershipPlan plan = plan(2L, "Mensualidad", 30, new BigDecimal("25000.00"), true);
        User actor = actor(10L);
        Membership expired = membership(
                80L, student, plan, LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 30), MembershipStatus.ACTIVE, actor
        );
        when(membershipRepository.findDetailedById(80L)).thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> membershipService.cancel(80L))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("vencida");

        Membership cancelled = membership(
                81L, student, plan, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 30), MembershipStatus.CANCELLED, actor
        );
        when(membershipRepository.findDetailedById(81L)).thenReturn(Optional.of(cancelled));

        assertThatThrownBy(() -> membershipService.cancel(81L))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("cancelada");
    }

    @Test
    void createSupportsScholarshipZeroAgreedPriceAndCustomDiscount() {
        Student student = activeStudent(1L);
        MembershipPlan plan = plan(2L, "Mensualidad general", 30, new BigDecimal("25000.00"), true);
        User actor = actor(10L);

        when(studentRepository.findById(1L)).thenReturn(Optional.of(student));
        when(membershipPlanRepository.findById(2L)).thenReturn(Optional.of(plan));
        when(membershipRepository.existsOverlappingActiveMembership(any(), any(), any())).thenReturn(false);
        when(currentUserProvider.getCurrentUser()).thenReturn(actor);
        when(membershipRepository.save(any(Membership.class))).thenAnswer(inv -> {
            Membership m = inv.getArgument(0);
            m.setId(200L);
            return m;
        });

        // Becado (agreedPrice = 0) -> nace con saldo $0
        MembershipResponse scholarship = membershipService.create(
                new CreateMembershipRequest(1L, 2L, LocalDate.of(2026, 12, 1), BigDecimal.ZERO)
        );
        assertThat(scholarship.price()).isEqualByComparingTo("0.00");
        assertThat(scholarship.balance()).isEqualByComparingTo("0.00");

        // Descuento (agreedPrice = 18000) -> saldo inicial $18.000
        MembershipResponse discounted = membershipService.create(
                new CreateMembershipRequest(1L, 2L, LocalDate.of(2026, 12, 1), new BigDecimal("18000"))
        );
        assertThat(discounted.price()).isEqualByComparingTo("18000.00");
        assertThat(discounted.balance()).isEqualByComparingTo("18000.00");
    }

    private Student activeStudent(Long id) {
        Student s = new Student();
        s.setId(id);
        s.setFirstName("Juan");
        s.setLastName("Pérez");
        s.setPhone("+56912345678");
        s.setStatus(StudentStatus.ACTIVE);
        return s;
    }

    private MembershipPlan plan(Long id, String name, int days, BigDecimal price, boolean active) {
        MembershipPlan p = new MembershipPlan();
        p.setId(id);
        p.setName(name);
        p.setDurationDays(days);
        p.setPrice(price);
        p.setActive(active);
        return p;
    }

    private User actor(Long id) {
        User u = new User();
        u.setId(id);
        u.setUsername("trainer");
        u.setFullName("Profesor Test");
        u.setRole(UserRole.TRAINER);
        u.setActive(true);
        return u;
    }

    private Membership membership(
            Long id,
            Student student,
            MembershipPlan plan,
            LocalDate startDate,
            LocalDate endDate,
            MembershipStatus status,
            User createdBy
    ) {
        Membership m = new Membership();
        m.setId(id);
        m.setStudent(student);
        m.setPlan(plan);
        m.setPlanNameSnapshot(plan.getName());
        m.setStartDate(startDate);
        m.setEndDate(endDate);
        m.setDurationDays(plan.getDurationDays());
        m.setPrice(plan.getPrice());
        m.setStatus(status);
        m.setCreatedBy(createdBy);
        return m;
    }
}
