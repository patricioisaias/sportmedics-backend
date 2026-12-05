package cl.sportmedics.payment;

import cl.sportmedics.attendance.repository.AttendanceRepository;
import cl.sportmedics.audit.entity.AuditLog;
import cl.sportmedics.audit.repository.AuditLogRepository;
import cl.sportmedics.common.enums.AuditAction;
import cl.sportmedics.common.enums.UserRole;
import cl.sportmedics.support.TestApiSession;
import cl.sportmedics.user.entity.User;
import cl.sportmedics.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class PaymentIntegrationTest {

    private static final ZoneId CHILE_ZONE = ZoneId.of("America/Santiago");

    @LocalServerPort
    private int port;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AttendanceRepository attendanceRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<Long> createdUserIds = new ArrayList<>();
    private final List<Long> createdStudentIds = new ArrayList<>();
    private final List<Long> createdMembershipPlanIds = new ArrayList<>();
    private final List<Long> createdDailyPassPlanIds = new ArrayList<>();
    private final List<Long> createdMembershipIds = new ArrayList<>();
    private final List<Long> createdPaymentIds = new ArrayList<>();

    private String suffix;
    private User ownerUser;
    private User trainerUser;

    @BeforeEach
    void setUp() {
        suffix = UUID.randomUUID().toString().substring(0, 8);
        ownerUser = createDbUser("owner_pay_" + suffix, "Dueño Pagos", "OwnerPass123!", UserRole.OWNER);
        trainerUser = createDbUser("trainer_pay_" + suffix, "Entrenador Pagos", "TrainerPass123!", UserRole.TRAINER);
    }

    @AfterEach
    void tearDown() {
        if (!createdPaymentIds.isEmpty()) {
            String ph = placeholders(createdPaymentIds.size());
            Object[] args = createdPaymentIds.toArray();
            jdbcTemplate.update("DELETE FROM audit_logs WHERE entity_name = 'PAYMENT' AND entity_id IN (" + ph + ")", args);
            jdbcTemplate.update("DELETE FROM payments WHERE id IN (" + ph + ")", args);
            createdPaymentIds.clear();
        }
        if (!createdMembershipIds.isEmpty()) {
            String ph = placeholders(createdMembershipIds.size());
            Object[] args = createdMembershipIds.toArray();
            jdbcTemplate.update("DELETE FROM audit_logs WHERE entity_name = 'MEMBERSHIP' AND entity_id IN (" + ph + ")", args);
            jdbcTemplate.update("DELETE FROM memberships WHERE id IN (" + ph + ")", args);
            createdMembershipIds.clear();
        }
        if (!createdStudentIds.isEmpty()) {
            String ph = placeholders(createdStudentIds.size());
            Object[] args = createdStudentIds.toArray();
            jdbcTemplate.update("DELETE FROM audit_logs WHERE entity_name = 'STUDENT' AND entity_id IN (" + ph + ")", args);
            jdbcTemplate.update("DELETE FROM students WHERE id IN (" + ph + ")", args);
            createdStudentIds.clear();
        }
        if (!createdMembershipPlanIds.isEmpty()) {
            String ph = placeholders(createdMembershipPlanIds.size());
            Object[] args = createdMembershipPlanIds.toArray();
            jdbcTemplate.update("DELETE FROM audit_logs WHERE entity_name = 'MEMBERSHIP_PLAN' AND entity_id IN (" + ph + ")", args);
            jdbcTemplate.update("DELETE FROM membership_plans WHERE id IN (" + ph + ")", args);
            createdMembershipPlanIds.clear();
        }
        if (!createdDailyPassPlanIds.isEmpty()) {
            String ph = placeholders(createdDailyPassPlanIds.size());
            Object[] args = createdDailyPassPlanIds.toArray();
            jdbcTemplate.update("DELETE FROM audit_logs WHERE entity_name = 'DAILY_PASS_PLAN' AND entity_id IN (" + ph + ")", args);
            jdbcTemplate.update("DELETE FROM daily_pass_plans WHERE id IN (" + ph + ")", args);
            createdDailyPassPlanIds.clear();
        }
        if (!createdUserIds.isEmpty()) {
            String ph = placeholders(createdUserIds.size());
            Object[] args = createdUserIds.toArray();
            jdbcTemplate.update("DELETE FROM audit_logs WHERE user_id IN (" + ph + ")", args);
            jdbcTemplate.update("DELETE FROM users WHERE id IN (" + ph + ")", args);
            createdUserIds.clear();
        }
    }

    @Test
    void anonymousUserReceives401OnPayments() throws Exception {
        TestApiSession anonymous = new TestApiSession(port, objectMapper);
        assertThat(anonymous.get("/api/v1/payments").statusCode()).isEqualTo(401);
    }

    @Test
    void partialPaymentsRecalculateBalanceAndOnlyOwnerCanVoidRestoringBalance() throws Exception {
        TestApiSession owner = new TestApiSession(port, objectMapper);
        owner.login(ownerUser.getUsername(), "OwnerPass123!");
        Long planId = createMembershipPlan(owner, "Mensualidad Pagos " + suffix, 30, new BigDecimal("25000.00"));

        TestApiSession trainer = new TestApiSession(port, objectMapper);
        trainer.login(trainerUser.getUsername(), "TrainerPass123!");
        Long studentId = createStudent(trainer, "Matías", "Reyes_" + suffix, "9500" + suffix);
        Long membershipId = createMembership(trainer, studentId, planId, null);

        // 1. Abono parcial 1 por transferencia ($15.000)
        HttpResponse<String> pay1Resp = trainer.post("/api/v1/payments", Map.of(
                "type", "MEMBERSHIP",
                "membershipId", membershipId,
                "amount", new BigDecimal("15000"),
                "method", "BANK_TRANSFER",
                "description", "Primer abono transferencia"
        ));
        assertThat(pay1Resp.statusCode()).isEqualTo(201);
        Long pay1Id = objectMapper.readTree(pay1Resp.body()).get("id").asLong();
        createdPaymentIds.add(pay1Id);

        JsonNode afterPay1 = objectMapper.readTree(trainer.get("/api/v1/memberships/" + membershipId).body());
        assertThat(afterPay1.get("paidAmount").decimalValue()).isEqualByComparingTo("15000.00");
        assertThat(afterPay1.get("balance").decimalValue()).isEqualByComparingTo("10000.00");

        // 2. Sobrepago bloqueado ($12.000 > $10.000 saldo) -> 400
        HttpResponse<String> overpayResp = trainer.post("/api/v1/payments", Map.of(
                "type", "MEMBERSHIP",
                "membershipId", membershipId,
                "amount", new BigDecimal("12000"),
                "method", "CASH"
        ));
        assertThat(overpayResp.statusCode()).isEqualTo(400);

        // 3. Abono parcial 2 en efectivo ($10.000) -> saldo $0
        HttpResponse<String> pay2Resp = trainer.post("/api/v1/payments", Map.of(
                "type", "MEMBERSHIP",
                "membershipId", membershipId,
                "amount", new BigDecimal("10000"),
                "method", "CASH"
        ));
        assertThat(pay2Resp.statusCode()).isEqualTo(201);
        Long pay2Id = objectMapper.readTree(pay2Resp.body()).get("id").asLong();
        createdPaymentIds.add(pay2Id);

        JsonNode afterPay2 = objectMapper.readTree(trainer.get("/api/v1/memberships/" + membershipId).body());
        assertThat(afterPay2.get("paidAmount").decimalValue()).isEqualByComparingTo("25000.00");
        assertThat(afterPay2.get("balance").decimalValue()).isEqualByComparingTo("0.00");

        // Historial por membresía y por alumno
        JsonNode byMembership = objectMapper.readTree(trainer.get("/api/v1/memberships/" + membershipId + "/payments").body());
        assertThat(byMembership.size()).isEqualTo(2);
        JsonNode byStudent = objectMapper.readTree(trainer.get("/api/v1/students/" + studentId + "/payments").body());
        assertThat(byStudent.get("page").get("totalElements").asInt()).isEqualTo(2);

        // 4. TRAINER NO puede anular pagos -> 403
        HttpResponse<String> trainerVoid = trainer.post("/api/v1/payments/" + pay2Id + "/void", Map.of(
                "reason", "Intento no autorizado"
        ));
        assertThat(trainerVoid.statusCode()).isEqualTo(403);

        // 5. OWNER anula pago 2 -> se conserva como VOIDED y el saldo vuelve a $10.000 (RN13/RN14)
        HttpResponse<String> ownerVoid = owner.post("/api/v1/payments/" + pay2Id + "/void", Map.of(
                "reason", "Efectivo registrado por error"
        ));
        assertThat(ownerVoid.statusCode()).isEqualTo(200);
        JsonNode voidedJson = objectMapper.readTree(ownerVoid.body());
        assertThat(voidedJson.get("status").asString()).isEqualTo("VOIDED");
        assertThat(voidedJson.get("voidedById").asLong()).isEqualTo(ownerUser.getId());
        assertThat(voidedJson.get("voidReason").asString()).isEqualTo("Efectivo registrado por error");
        assertThat(voidedJson.get("voidedAt").isNull()).isFalse();

        // El registro sigue existiendo al consultarlo por ID
        assertThat(owner.get("/api/v1/payments/" + pay2Id).statusCode()).isEqualTo(200);

        // Saldo de la membresía recalculado sin el pago anulado
        JsonNode afterVoid = objectMapper.readTree(owner.get("/api/v1/memberships/" + membershipId).body());
        assertThat(afterVoid.get("paidAmount").decimalValue()).isEqualByComparingTo("15000.00");
        assertThat(afterVoid.get("balance").decimalValue()).isEqualByComparingTo("10000.00");

        // Auditoría
        List<AuditAction> actions = auditLogRepository
                .findByEntityNameAndEntityIdOrderByCreatedAtDesc("PAYMENT", pay2Id, Pageable.unpaged())
                .getContent()
                .stream()
                .map(AuditLog::getAction)
                .toList();
        assertThat(actions).contains(AuditAction.PAYMENT_REGISTERED, AuditAction.PAYMENT_VOIDED);
    }

    @Test
    void scholarshipAndDiscountedMembershipsWorkEndToEndWithFlywayV2() throws Exception {
        TestApiSession owner = new TestApiSession(port, objectMapper);
        owner.login(ownerUser.getUsername(), "OwnerPass123!");
        Long planId = createMembershipPlan(owner, "Mensualidad Beca " + suffix, 30, new BigDecimal("25000.00"));

        TestApiSession trainer = new TestApiSession(port, objectMapper);
        trainer.login(trainerUser.getUsername(), "TrainerPass123!");
        Long becadoId = createStudent(trainer, "Tomás", "Becado_" + suffix, "9600" + suffix);
        Long descuentoId = createStudent(trainer, "Valentina", "Desc_" + suffix, "9700" + suffix);

        // Becado (agreedPrice = 0) persiste en MySQL gracias a V2 y nace con saldo $0
        Long becadoMemId = createMembership(trainer, becadoId, planId, BigDecimal.ZERO);
        JsonNode becadoMem = objectMapper.readTree(trainer.get("/api/v1/memberships/" + becadoMemId).body());
        assertThat(becadoMem.get("price").decimalValue()).isEqualByComparingTo("0.00");
        assertThat(becadoMem.get("balance").decimalValue()).isEqualByComparingTo("0.00");

        // Intentar cobrar sobre membresía becada -> 400
        assertThat(trainer.post("/api/v1/payments", Map.of(
                "type", "MEMBERSHIP",
                "membershipId", becadoMemId,
                "amount", new BigDecimal("1000"),
                "method", "CASH"
        )).statusCode()).isEqualTo(400);

        // Descuento (agreedPrice = 18000) -> queda al día al transferir $18.000
        Long descMemId = createMembership(trainer, descuentoId, planId, new BigDecimal("18000"));
        HttpResponse<String> payDesc = trainer.post("/api/v1/payments", Map.of(
                "type", "MEMBERSHIP",
                "membershipId", descMemId,
                "amount", new BigDecimal("18000"),
                "method", "BANK_TRANSFER"
        ));
        assertThat(payDesc.statusCode()).isEqualTo(201);
        createdPaymentIds.add(objectMapper.readTree(payDesc.body()).get("id").asLong());

        JsonNode descMemAfter = objectMapper.readTree(trainer.get("/api/v1/memberships/" + descMemId).body());
        assertThat(descMemAfter.get("price").decimalValue()).isEqualByComparingTo("18000.00");
        assertThat(descMemAfter.get("paidAmount").decimalValue()).isEqualByComparingTo("18000.00");
        assertThat(descMemAfter.get("balance").decimalValue()).isEqualByComparingTo("0.00");
    }

    @Test
    void dailyPassSalesSupportAnonymousFutureDateCustomAmountAndCreateNoAttendance() throws Exception {
        LocalDate futureValidOn = LocalDate.now(CHILE_ZONE).plusDays(2);
        long attendanceCountBefore = attendanceRepository.count();

        TestApiSession owner = new TestApiSession(port, objectMapper);
        owner.login(ownerUser.getUsername(), "OwnerPass123!");
        Long passPlanId = createDailyPassPlan(owner, "Pase Diario " + suffix, new BigDecimal("3000.00"));

        TestApiSession trainer = new TestApiSession(port, objectMapper);
        trainer.login(trainerUser.getUsername(), "TrainerPass123!");
        Long studentId = createStudent(trainer, "Ignacio", "Visita_" + suffix, "9800" + suffix);

        // 1. Venta anónima sin alumno y con fecha futura (usa precio catálogo $3.000)
        HttpResponse<String> anonPassResp = trainer.post("/api/v1/payments", Map.of(
                "type", "DAILY_PASS",
                "dailyPassPlanId", passPlanId,
                "method", "CASH",
                "validOn", futureValidOn.toString(),
                "description", "Visita turista"
        ));
        assertThat(anonPassResp.statusCode()).isEqualTo(201);
        JsonNode anonPass = objectMapper.readTree(anonPassResp.body());
        Long anonPassId = anonPass.get("id").asLong();
        createdPaymentIds.add(anonPassId);
        assertThat(anonPass.get("studentId").isNull()).isTrue();
        assertThat(anonPass.get("amount").decimalValue()).isEqualByComparingTo("3000.00");
        assertThat(anonPass.get("validOn").asString()).isEqualTo(futureValidOn.toString());

        // 2. Venta asociada a alumno con precio efectivamente cobrado con descuento ($2.500)
        HttpResponse<String> studentPassResp = trainer.post("/api/v1/payments", Map.of(
                "type", "DAILY_PASS",
                "dailyPassPlanId", passPlanId,
                "studentId", studentId,
                "amount", new BigDecimal("2500.00"),
                "method", "BANK_TRANSFER"
        ));
        assertThat(studentPassResp.statusCode()).isEqualTo(201);
        Long studentPassId = objectMapper.readTree(studentPassResp.body()).get("id").asLong();
        createdPaymentIds.add(studentPassId);

        // 3. OWNER cambia precio del catálogo a $4.000 -> ventas históricas mantienen sus montos
        assertThat(owner.put("/api/v1/daily-pass-plans/" + passPlanId, Map.of(
                "name", "Pase Diario " + suffix,
                "price", new BigDecimal("4000.00")
        )).statusCode()).isEqualTo(200);

        assertThat(objectMapper.readTree(owner.get("/api/v1/payments/" + anonPassId).body()).get("amount").decimalValue())
                .isEqualByComparingTo("3000.00");
        assertThat(objectMapper.readTree(owner.get("/api/v1/payments/" + studentPassId).body()).get("amount").decimalValue())
                .isEqualByComparingTo("2500.00");

        // 4. RN09: No se crearon asistencias automáticamente
        assertThat(attendanceRepository.count()).isEqualTo(attendanceCountBefore);

        // 5. Filtro GET /api/v1/payments?type=DAILY_PASS&status=VALID
        HttpResponse<String> filtered = owner.get("/api/v1/payments?type=DAILY_PASS&status=VALID&size=100");
        assertThat(filtered.statusCode()).isEqualTo(200);
        assertThat(filtered.body()).contains(String.valueOf(anonPassId)).contains(String.valueOf(studentPassId));
    }

    private Long createMembershipPlan(TestApiSession owner, String name, int days, BigDecimal price) throws Exception {
        HttpResponse<String> resp = owner.post("/api/v1/membership-plans", Map.of(
                "name", name,
                "durationDays", days,
                "price", price
        ));
        assertThat(resp.statusCode()).isEqualTo(201);
        Long id = objectMapper.readTree(resp.body()).get("id").asLong();
        createdMembershipPlanIds.add(id);
        return id;
    }

    private Long createDailyPassPlan(TestApiSession owner, String name, BigDecimal price) throws Exception {
        HttpResponse<String> resp = owner.post("/api/v1/daily-pass-plans", Map.of(
                "name", name,
                "price", price
        ));
        assertThat(resp.statusCode()).isEqualTo(201);
        Long id = objectMapper.readTree(resp.body()).get("id").asLong();
        createdDailyPassPlanIds.add(id);
        return id;
    }

    private Long createStudent(TestApiSession session, String firstName, String lastName, String phone) throws Exception {
        HttpResponse<String> resp = session.post("/api/v1/students", Map.of(
                "firstName", firstName,
                "lastName", lastName,
                "phone", phone
        ));
        assertThat(resp.statusCode()).isEqualTo(201);
        Long id = objectMapper.readTree(resp.body()).get("id").asLong();
        createdStudentIds.add(id);
        return id;
    }

    private Long createMembership(TestApiSession session, Long studentId, Long planId, BigDecimal agreedPrice) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("studentId", studentId);
        body.put("planId", planId);
        if (agreedPrice != null) {
            body.put("agreedPrice", agreedPrice);
        }
        HttpResponse<String> resp = session.post("/api/v1/memberships", body);
        assertThat(resp.statusCode()).isEqualTo(201);
        Long id = objectMapper.readTree(resp.body()).get("id").asLong();
        createdMembershipIds.add(id);
        return id;
    }

    private User createDbUser(String username, String fullName, String rawPassword, UserRole role) {
        User user = new User();
        user.setUsername(username);
        user.setFullName(fullName);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setRole(role);
        user.setActive(true);
        User saved = userRepository.save(user);
        createdUserIds.add(saved.getId());
        return saved;
    }

    private String placeholders(int count) {
        return String.join(",", Collections.nCopies(count, "?"));
    }
}
