package cl.sportmedics.config;

import cl.sportmedics.attendance.entity.Attendance;
import cl.sportmedics.attendance.repository.AttendanceRepository;
import cl.sportmedics.common.enums.ExpenseCategory;
import cl.sportmedics.common.enums.MembershipStatus;
import cl.sportmedics.common.enums.PaymentMethod;
import cl.sportmedics.common.enums.PaymentStatus;
import cl.sportmedics.common.enums.PaymentType;
import cl.sportmedics.common.enums.StudentStatus;
import cl.sportmedics.common.enums.UserRole;
import cl.sportmedics.daily_pass.entity.DailyPassPlan;
import cl.sportmedics.daily_pass.repository.DailyPassPlanRepository;
import cl.sportmedics.expense.entity.Expense;
import cl.sportmedics.expense.repository.ExpenseRepository;
import cl.sportmedics.membership.entity.Membership;
import cl.sportmedics.membership.entity.MembershipPlan;
import cl.sportmedics.membership.repository.MembershipPlanRepository;
import cl.sportmedics.membership.repository.MembershipRepository;
import cl.sportmedics.membership.service.MembershipService;
import cl.sportmedics.payment.entity.Payment;
import cl.sportmedics.payment.repository.PaymentRepository;
import cl.sportmedics.student.entity.Student;
import cl.sportmedics.student.repository.StudentRepository;
import cl.sportmedics.user.entity.User;
import cl.sportmedics.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Component
@Profile("demo")
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private final UserRepository userRepository;
    private final StudentRepository studentRepository;
    private final MembershipPlanRepository membershipPlanRepository;
    private final DailyPassPlanRepository dailyPassPlanRepository;
    private final MembershipRepository membershipRepository;
    private final PaymentRepository paymentRepository;
    private final ExpenseRepository expenseRepository;
    private final AttendanceRepository attendanceRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final String defaultDemoPassword;

    public DemoDataSeeder(
            UserRepository userRepository,
            StudentRepository studentRepository,
            MembershipPlanRepository membershipPlanRepository,
            DailyPassPlanRepository dailyPassPlanRepository,
            MembershipRepository membershipRepository,
            PaymentRepository paymentRepository,
            ExpenseRepository expenseRepository,
            AttendanceRepository attendanceRepository,
            PasswordEncoder passwordEncoder,
            Clock clock,
            @Value("${app.demo.default-password:Demo1234!}") String defaultDemoPassword
    ) {
        this.userRepository = userRepository;
        this.studentRepository = studentRepository;
        this.membershipPlanRepository = membershipPlanRepository;
        this.dailyPassPlanRepository = dailyPassPlanRepository;
        this.membershipRepository = membershipRepository;
        this.paymentRepository = paymentRepository;
        this.expenseRepository = expenseRepository;
        this.attendanceRepository = attendanceRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.defaultDemoPassword = defaultDemoPassword;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        User owner = findOrCreateUser("dueno.demo", "Patricio Dueño (Demo)", UserRole.OWNER);
        User trainer1 = findOrCreateUser("profe.camila", "Camila Torres (Demo)", UserRole.TRAINER);
        User trainer2 = findOrCreateUser("profe.diego", "Diego Morales (Demo)", UserRole.TRAINER);

        if (studentRepository.count() > 0 || membershipPlanRepository.count() > 0) {
            log.info("Datos de demostración omitidos porque la base ya contiene registros de alumnos o planes.");
            return;
        }

        LocalDate today = LocalDate.now(clock);
        LocalDate monthStart = today.withDayOfMonth(1);

        // 1. Planes de membresía
        MembershipPlan planGeneral = saveMembershipPlan(
                "Mensualidad General", "Acceso libre a sala de musculación por 30 días", 30, new BigDecimal("25000.00")
        );
        MembershipPlan planEstudiante = saveMembershipPlan(
                "Mensualidad Estudiante", "Tarifa preferencial para estudiantes (30 días)", 30, new BigDecimal("20000.00")
        );
        MembershipPlan planTrimestral = saveMembershipPlan(
                "Plan Trimestral", "Plan continuo de 90 días con tarifa rebajada", 90, new BigDecimal("65000.00")
        );

        // 2. Planes de pases diarios
        DailyPassPlan passGeneral = saveDailyPassPlan(
                "Pase Diario General", "Ingreso por una jornada completa", new BigDecimal("3000.00")
        );
        DailyPassPlan passEstudiante = saveDailyPassPlan(
                "Pase Diario Estudiante", "Ingreso diario tarifa estudiante", new BigDecimal("2500.00")
        );

        // 3. 14 alumnos ficticios (11 ACTIVE, 2 INACTIVE, 1 SUSPENDED)
        List<Student> students = List.of(
                saveStudent("Matías", "Rojas", "+56910000001", "demo1@sportmedics.test", today.minusDays(90), StudentStatus.ACTIVE, "Entrena en la tarde"),
                saveStudent("Valentina", "Silva", "+56910000002", "demo2@sportmedics.test", today.minusDays(75), StudentStatus.ACTIVE, "Estudiante universitaria"),
                saveStudent("Sebastián", "Araya", "+56910000003", "demo3@sportmedics.test", today.minusDays(60), StudentStatus.ACTIVE, "Paga por transferencia"),
                saveStudent("Fernanda", "Fuentes", "+56910000004", "demo4@sportmedics.test", today.minusDays(55), StudentStatus.ACTIVE, null),
                saveStudent("Benjamín", "Castro", "+56910000005", "demo5@sportmedics.test", today.minusDays(50), StudentStatus.ACTIVE, "Plan trimestral"),
                saveStudent("Javiera", "Vega", "+56910000006", "demo6@sportmedics.test", today.minusDays(45), StudentStatus.ACTIVE, "Suele abonar en dos cuotas"),
                saveStudent("Tomás", "Mora", "+56910000007", "demo7@sportmedics.test", today.minusDays(40), StudentStatus.ACTIVE, "Pendiente de transferencia"),
                saveStudent("Constanza", "Navarro", "+56910000008", "demo8@sportmedics.test", today.minusDays(38), StudentStatus.ACTIVE, "Alumno becado con autorización del dueño"),
                saveStudent("Cristóbal", "Peña", "+56910000009", "demo9@sportmedics.test", today.minusDays(35), StudentStatus.ACTIVE, "Descuento acordado con el dueño"),
                saveStudent("Antonia", "Paredes", "+56910000010", "demo10@sportmedics.test", today.minusDays(32), StudentStatus.ACTIVE, "Próxima a vencer"),
                saveStudent("Joaquín", "Herrera", "+56910000011", "demo11@sportmedics.test", today.minusDays(28), StudentStatus.ACTIVE, "Membresía vencida recientemente"),
                saveStudent("Catalina", "Salazar", "+56910000012", null, today.minusDays(120), StudentStatus.INACTIVE, "Pausó por viaje"),
                saveStudent("Felipe", "Campos", "+56910000013", null, today.minusDays(100), StudentStatus.INACTIVE, "Sin actividad reciente"),
                saveStudent("Ignacio", "Vargas", "+56910000014", "demo14@sportmedics.test", today.minusDays(80), StudentStatus.SUSPENDED, "Suspendido temporalmente")
        );

        // 4. Membresías variadas (vigentes, por vencer, vencidas, descuento y becado)
        // Vigentes pagadas completas
        Membership m1 = saveMembership(students.get(0), planGeneral, clampToMonth(today.minusDays(5), monthStart), planGeneral.getPrice(), trainer1);
        Membership m2 = saveMembership(students.get(1), planEstudiante, clampToMonth(today.minusDays(4), monthStart), planEstudiante.getPrice(), trainer1);
        Membership m3 = saveMembership(students.get(2), planGeneral, clampToMonth(today.minusDays(2), monthStart), planGeneral.getPrice(), trainer2);
        Membership m4 = saveMembership(students.get(4), planTrimestral, clampToMonth(today.minusDays(3), monthStart), planTrimestral.getPrice(), owner);

        // Vigente con pago parcial (saldo pendiente $10.000)
        Membership m5Partial = saveMembership(students.get(5), planGeneral, clampToMonth(today.minusDays(2), monthStart), planGeneral.getPrice(), trainer1);
        // Vigente con pago parcial + un pago anulado (saldo pendiente $12.000)
        Membership m6PartialVoid = saveMembership(students.get(3), planGeneral, clampToMonth(today.minusDays(1), monthStart), planGeneral.getPrice(), trainer2);
        // Vigente impaga (saldo pendiente $25.000)
        saveMembership(students.get(6), planGeneral, today, planGeneral.getPrice(), trainer1);

        // Becado ($0 -> saldo $0, no requiere pago)
        saveMembership(students.get(7), planGeneral, clampToMonth(today.minusDays(3), monthStart), BigDecimal.ZERO, owner);

        // Con descuento acordado ($18.000 -> pagado completo)
        Membership m9Discount = saveMembership(students.get(8), planGeneral, clampToMonth(today.minusDays(1), monthStart), new BigDecimal("18000.00"), owner);

        // Próxima a vencer en 4 días (inició hace 25 días -> endDate = today + 4)
        Membership m10Expiring = saveMembership(students.get(9), planGeneral, today.minusDays(25), planGeneral.getPrice(), trainer2);

        // Vencida hace 6 días (inició hace 35 días -> endDate = today - 6, con pago completo)
        Membership m11Expired = saveMembership(students.get(10), planEstudiante, today.minusDays(35), planEstudiante.getPrice(), trainer1);

        // 5. Pagos de membresías (en su mayoría BANK_TRANSFER, algunos CASH)
        saveMembershipPayment(m1, new BigDecimal("25000.00"), PaymentMethod.BANK_TRANSFER, atDate(clampToMonth(today.minusDays(4), monthStart), 10, 15), trainer1, "Transferencia mensualidad");
        saveMembershipPayment(m2, new BigDecimal("20000.00"), PaymentMethod.BANK_TRANSFER, atDate(clampToMonth(today.minusDays(3), monthStart), 11, 30), trainer1, "Transferencia estudiante");
        saveMembershipPayment(m3, new BigDecimal("25000.00"), PaymentMethod.CASH, atDate(clampToMonth(today.minusDays(2), monthStart), 18, 0), trainer2, "Pago en efectivo en recepción");
        saveMembershipPayment(m4, new BigDecimal("65000.00"), PaymentMethod.BANK_TRANSFER, atDate(clampToMonth(today.minusDays(3), monthStart), 9, 45), owner, "Transferencia plan trimestral");

        // Pagos parciales
        saveMembershipPayment(m5Partial, new BigDecimal("15000.00"), PaymentMethod.BANK_TRANSFER, atDate(clampToMonth(today.minusDays(2), monthStart), 16, 20), trainer1, "Primer abono transferencia");
        saveMembershipPayment(m6PartialVoid, new BigDecimal("13000.00"), PaymentMethod.BANK_TRANSFER, atDate(clampToMonth(today.minusDays(1), monthStart), 14, 10), trainer2, "Abono inicial");
        // Pago anulado trazable (no cuenta en ingresos ni en saldo pagado)
        saveVoidedMembershipPayment(m6PartialVoid, new BigDecimal("12000.00"), PaymentMethod.BANK_TRANSFER, atDate(clampToMonth(today.minusDays(1), monthStart), 14, 15), trainer2, owner, "Transferencia registrada duplicada");

        // Pago completo de membresía con descuento
        saveMembershipPayment(m9Discount, new BigDecimal("18000.00"), PaymentMethod.BANK_TRANSFER, atDate(clampToMonth(today.minusDays(1), monthStart), 19, 0), owner, "Transferencia tarifa con descuento");

        // Pagos históricos de membresía próxima a vencer y vencida
        saveMembershipPayment(m10Expiring, new BigDecimal("25000.00"), PaymentMethod.BANK_TRANSFER, atDate(today.minusDays(25), 17, 0), trainer2, "Transferencia mes anterior");
        saveMembershipPayment(m11Expired, new BigDecimal("20000.00"), PaymentMethod.CASH, atDate(today.minusDays(35), 18, 30), trainer1, "Efectivo mes anterior");

        // 6. Ventas de pases diarios (anónimos y con alumno, incluyendo validOn futuro; sin crear asistencias)
        saveDailyPassPayment(passGeneral, null, new BigDecimal("3000.00"), PaymentMethod.CASH, today, atDate(today, 9, 30), trainer1, "Visita ocasional sin ficha");
        saveDailyPassPayment(passGeneral, null, new BigDecimal("3000.00"), PaymentMethod.BANK_TRANSFER, today.plusDays(1), atDate(today, 11, 0), trainer2, "Pase reservado para mañana");
        saveDailyPassPayment(passEstudiante, students.get(11), new BigDecimal("2500.00"), PaymentMethod.BANK_TRANSFER, clampToMonth(today.minusDays(1), monthStart), atDate(clampToMonth(today.minusDays(1), monthStart), 17, 45), trainer1, "Ex alumna de visita");
        saveDailyPassPayment(passGeneral, null, new BigDecimal("3000.00"), PaymentMethod.CASH, clampToMonth(today.minusDays(2), monthStart), atDate(clampToMonth(today.minusDays(2), monthStart), 19, 15), trainer2, "Pase diario tarde");

        // 7. Gastos administrativos del mes (distintas categorías)
        saveExpense("Arriendo mensual local", ExpenseCategory.RENT, new BigDecimal("95000.00"), monthStart, owner);
        saveExpense("Cuenta de luz y agua", ExpenseCategory.UTILITIES, new BigDecimal("28500.00"), clampToMonth(today.minusDays(2), monthStart), owner);
        saveExpense("Mantención poleas y cables", ExpenseCategory.MAINTENANCE, new BigDecimal("18000.00"), clampToMonth(today.minusDays(1), monthStart), owner);
        saveExpense("Discos y bandas elásticas", ExpenseCategory.EQUIPMENT, new BigDecimal("24000.00"), clampToMonth(today.minusDays(1), monthStart), owner);
        saveExpense("Artículos de aseo", ExpenseCategory.OTHER, new BigDecimal("9500.00"), today, owner);

        // 8. Asistencias opcionales (parciales)
        saveAttendance(students.get(0), trainer1, atDate(today, 8, 45), "Sesión fuerza");
        saveAttendance(students.get(1), trainer1, atDate(today, 10, 0), null);
        saveAttendance(students.get(7), trainer2, atDate(today, 11, 30), "Alumno becado");
        saveAttendance(students.get(0), trainer2, atDate(clampToMonth(today.minusDays(1), monthStart), 18, 15), null);
        saveAttendance(students.get(2), trainer1, atDate(clampToMonth(today.minusDays(1), monthStart), 19, 0), null);
        saveAttendance(students.get(4), trainer2, atDate(clampToMonth(today.minusDays(2), monthStart), 17, 30), null);

        log.info("Datos de demostración ficticios cargados correctamente (3 usuarios, 14 alumnos, 3 planes, 2 pases diarios, membresías, pagos, gastos y asistencias).");
    }

    private User findOrCreateUser(String username, String fullName, UserRole role) {
        return userRepository.findByUsername(username).orElseGet(() -> {
            User user = new User();
            user.setUsername(username);
            user.setFullName(fullName);
            user.setPasswordHash(passwordEncoder.encode(defaultDemoPassword));
            user.setRole(role);
            user.setActive(true);
            return userRepository.save(user);
        });
    }

    private MembershipPlan saveMembershipPlan(String name, String description, int durationDays, BigDecimal price) {
        MembershipPlan plan = new MembershipPlan();
        plan.setName(name);
        plan.setDescription(description);
        plan.setDurationDays(durationDays);
        plan.setPrice(price);
        plan.setActive(true);
        return membershipPlanRepository.save(plan);
    }

    private DailyPassPlan saveDailyPassPlan(String name, String description, BigDecimal price) {
        DailyPassPlan plan = new DailyPassPlan();
        plan.setName(name);
        plan.setDescription(description);
        plan.setPrice(price);
        plan.setActive(true);
        return dailyPassPlanRepository.save(plan);
    }

    private Student saveStudent(
            String firstName,
            String lastName,
            String phone,
            String email,
            LocalDate registrationDate,
            StudentStatus status,
            String notes
    ) {
        Student s = new Student();
        s.setFirstName(firstName);
        s.setLastName(lastName);
        s.setPhone(phone);
        s.setEmail(email);
        s.setRegistrationDate(registrationDate);
        s.setStatus(status);
        s.setNotes(notes);
        return studentRepository.save(s);
    }

    private Membership saveMembership(
            Student student,
            MembershipPlan plan,
            LocalDate startDate,
            BigDecimal agreedPrice,
            User createdBy
    ) {
        Membership m = new Membership();
        m.setStudent(student);
        m.setPlan(plan);
        m.setPlanNameSnapshot(plan.getName());
        m.setStartDate(startDate);
        m.setEndDate(MembershipService.calculateEndDate(startDate, plan.getDurationDays()));
        m.setDurationDays(plan.getDurationDays());
        m.setPrice(agreedPrice);
        m.setStatus(MembershipStatus.ACTIVE);
        m.setCreatedBy(createdBy);
        return membershipRepository.save(m);
    }

    private void saveMembershipPayment(
            Membership membership,
            BigDecimal amount,
            PaymentMethod method,
            LocalDateTime paidAt,
            User registeredBy,
            String description
    ) {
        Payment p = new Payment();
        p.setStudent(membership.getStudent());
        p.setMembership(membership);
        p.setRegisteredBy(registeredBy);
        p.setAmount(amount);
        p.setType(PaymentType.MEMBERSHIP);
        p.setMethod(method);
        p.setPaidAt(paidAt);
        p.setStatus(PaymentStatus.VALID);
        p.setDescription(description);
        paymentRepository.save(p);
    }

    private void saveVoidedMembershipPayment(
            Membership membership,
            BigDecimal amount,
            PaymentMethod method,
            LocalDateTime paidAt,
            User registeredBy,
            User voidedBy,
            String voidReason
    ) {
        Payment p = new Payment();
        p.setStudent(membership.getStudent());
        p.setMembership(membership);
        p.setRegisteredBy(registeredBy);
        p.setAmount(amount);
        p.setType(PaymentType.MEMBERSHIP);
        p.setMethod(method);
        p.setPaidAt(paidAt);
        p.setStatus(PaymentStatus.VOIDED);
        p.setDescription("Registro anulado de demostración");
        p.setVoidedAt(paidAt.plusMinutes(5));
        p.setVoidedBy(voidedBy);
        p.setVoidReason(voidReason);
        paymentRepository.save(p);
    }

    private void saveDailyPassPayment(
            DailyPassPlan plan,
            Student student,
            BigDecimal amount,
            PaymentMethod method,
            LocalDate validOn,
            LocalDateTime paidAt,
            User registeredBy,
            String description
    ) {
        Payment p = new Payment();
        p.setStudent(student);
        p.setDailyPassPlan(plan);
        p.setRegisteredBy(registeredBy);
        p.setAmount(amount);
        p.setType(PaymentType.DAILY_PASS);
        p.setMethod(method);
        p.setValidOn(validOn);
        p.setPaidAt(paidAt);
        p.setStatus(PaymentStatus.VALID);
        p.setDescription(description);
        paymentRepository.save(p);
    }

    private void saveExpense(
            String description,
            ExpenseCategory category,
            BigDecimal amount,
            LocalDate expenseDate,
            User registeredBy
    ) {
        Expense e = new Expense();
        e.setDescription(description);
        e.setCategory(category);
        e.setAmount(amount);
        e.setExpenseDate(expenseDate);
        e.setRegisteredBy(registeredBy);
        expenseRepository.save(e);
    }

    private void saveAttendance(Student student, User registeredBy, LocalDateTime attendedAt, String notes) {
        Attendance a = new Attendance();
        a.setStudent(student);
        a.setRegisteredBy(registeredBy);
        a.setAttendedAt(attendedAt);
        a.setNotes(notes);
        attendanceRepository.save(a);
    }

    private LocalDate clampToMonth(LocalDate candidate, LocalDate monthStart) {
        return candidate.isBefore(monthStart) ? monthStart : candidate;
    }

    private LocalDateTime atDate(LocalDate date, int hour, int minute) {
        return LocalDateTime.of(date.getYear(), date.getMonth(), date.getDayOfMonth(), hour, minute);
    }
}
