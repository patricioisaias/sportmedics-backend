package cl.sportmedics.dashboard;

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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class DashboardIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private UserRepository userRepository;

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
    private final List<Long> createdExpenseIds = new ArrayList<>();
    private final List<Long> createdAttendanceIds = new ArrayList<>();

    private String suffix;
    private User ownerUser;
    private User trainerUser;

    @BeforeEach
    void setUp() {
        suffix = UUID.randomUUID().toString().substring(0, 8);
        ownerUser = createDbUser("owner_dash_" + suffix, "Dueño Dashboard", "OwnerPass123!", UserRole.OWNER);
        trainerUser = createDbUser("trainer_dash_" + suffix, "Entrenador Dashboard", "TrainerPass123!", UserRole.TRAINER);
    }

    @AfterEach
    void tearDown() {
        deleteByIds("attendances", "ATTENDANCE", createdAttendanceIds);
        deleteByIds("expenses", "EXPENSE", createdExpenseIds);
        deleteByIds("payments", "PAYMENT", createdPaymentIds);
        deleteByIds("memberships", "MEMBERSHIP", createdMembershipIds);
        deleteByIds("students", "STUDENT", createdStudentIds);
        deleteByIds("membership_plans", "MEMBERSHIP_PLAN", createdMembershipPlanIds);
        deleteByIds("daily_pass_plans", "DAILY_PASS_PLAN", createdDailyPassPlanIds);
        if (!createdUserIds.isEmpty()) {
            String ph = placeholders(createdUserIds.size());
            Object[] args = createdUserIds.toArray();
            jdbcTemplate.update("DELETE FROM audit_logs WHERE user_id IN (" + ph + ")", args);
            jdbcTemplate.update("DELETE FROM users WHERE id IN (" + ph + ")", args);
            createdUserIds.clear();
        }
    }

    @Test
    void anonymousGets401AndTrainerAccessesOnlyOperationalView() throws Exception {
        TestApiSession anonymous = new TestApiSession(port, objectMapper);
        assertThat(anonymous.get("/api/v1/dashboard/operational").statusCode()).isEqualTo(401);
        assertThat(anonymous.get("/api/v1/dashboard/summary").statusCode()).isEqualTo(401);

        TestApiSession trainer = new TestApiSession(port, objectMapper);
        trainer.login(trainerUser.getUsername(), "TrainerPass123!");

        HttpResponse<String> operational = trainer.get("/api/v1/dashboard/operational");
        assertThat(operational.statusCode()).isEqualTo(200);
        JsonNode opJson = objectMapper.readTree(operational.body());
        assertThat(opJson.get("attendancesArePartial").asBoolean()).isTrue();
        assertThat(opJson.has("totalRevenue")).isFalse();
        assertThat(opJson.has("totalExpenses")).isFalse();

        assertThat(trainer.get("/api/v1/dashboard/summary").statusCode()).isEqualTo(403);
        assertThat(trainer.get("/api/v1/dashboard/revenue").statusCode()).isEqualTo(403);
        assertThat(trainer.get("/api/v1/dashboard/revenue-by-type").statusCode()).isEqualTo(403);
    }

    @Test
    void ownerDashboardCountsOnlyValidPaymentsSeparatesPendingBalanceAndComputesDailySeriesAndBreakdowns() throws Exception {
        LocalDate day1 = LocalDate.of(2099, 1, 10);
        LocalDate day2 = LocalDate.of(2099, 1, 11);
        LocalDate day3 = LocalDate.of(2099, 1, 12);

        TestApiSession owner = new TestApiSession(port, objectMapper);
        owner.login(ownerUser.getUsername(), "OwnerPass123!");

        // Baseline global de saldos pendientes antes de crear nuestros registros de prueba
        JsonNode baseline = objectMapper.readTree(
                owner.get("/api/v1/dashboard/summary?fromDate=" + day1 + "&toDate=" + day3).body()
        );
        BigDecimal baselinePendingBalance = baseline.get("pendingBalance").decimalValue();

        Long planId = createMembershipPlan(owner, "Plan Dash " + suffix, 30, new BigDecimal("25000.00"));
        Long passPlanId = createDailyPassPlan(owner, "Pase Dash " + suffix, new BigDecimal("3000.00"));

        Long stuPartial = createStudent(owner, "Pedro", "Parcial_" + suffix, "9001" + suffix);
        Long stuUnpaid = createStudent(owner, "Laura", "Impaga_" + suffix, "9002" + suffix);
        Long stuScholarship = createStudent(owner, "Nicolás", "Becado_" + suffix, "9003" + suffix);

        // 1. Membresía $25.000: pago válido $15.000 (transferencia) + pago anulado $5.000 -> saldo $10.000
        Long memPartial = createMembership(owner, stuPartial, planId, null);
        Long validPayId = registerPayment(owner, Map.of(
                "type", "MEMBERSHIP",
                "membershipId", memPartial,
                "amount", new BigDecimal("15000.00"),
                "method", "BANK_TRANSFER",
                "paidAt", LocalDateTime.of(2099, 1, 10, 11, 0).toString()
        ));
        Long voidedPayId = registerPayment(owner, Map.of(
                "type", "MEMBERSHIP",
                "membershipId", memPartial,
                "amount", new BigDecimal("5000.00"),
                "method", "CASH",
                "paidAt", LocalDateTime.of(2099, 1, 10, 12, 0).toString()
        ));
        assertThat(owner.post("/api/v1/payments/" + voidedPayId + "/void", Map.of("reason", "Error de prueba")).statusCode())
                .isEqualTo(200);
        assertThat(validPayId).isPositive();

        // 2. Membresía contratada con descuento ($20.000) SIN pagos -> saldo $20.000, NO suma a ingresos
        createMembership(owner, stuUnpaid, planId, new BigDecimal("20000.00"));

        // 3. Membresía becada ($0) -> saldo $0, ingreso $0
        createMembership(owner, stuScholarship, planId, BigDecimal.ZERO);

        // 4. Venta anónima de pase diario ($3.000 en efectivo el día 2)
        registerPayment(owner, Map.of(
                "type", "DAILY_PASS",
                "dailyPassPlanId", passPlanId,
                "method", "CASH",
                "validOn", day2.toString(),
                "paidAt", LocalDateTime.of(2099, 1, 11, 16, 0).toString()
        ));

        // 5. Gasto ($10.000 UTILITIES el día 2)
        HttpResponse<String> expenseResp = owner.post("/api/v1/expenses", Map.of(
                "description", "Luz test " + suffix,
                "category", "UTILITIES",
                "amount", new BigDecimal("10000.00"),
                "expenseDate", day2.toString()
        ));
        assertThat(expenseResp.statusCode()).isEqualTo(201);
        createdExpenseIds.add(objectMapper.readTree(expenseResp.body()).get("id").asLong());

        // 6. Asistencia opcional registrada el día 1
        HttpResponse<String> attResp = owner.post("/api/v1/attendances", Map.of(
                "studentId", stuPartial,
                "attendedAt", LocalDateTime.of(2099, 1, 10, 18, 0).toString()
        ));
        assertThat(attResp.statusCode()).isEqualTo(201);
        createdAttendanceIds.add(objectMapper.readTree(attResp.body()).get("id").asLong());

        // Verificar /summary
        HttpResponse<String> summaryResp = owner.get("/api/v1/dashboard/summary?fromDate=" + day1 + "&toDate=" + day3);
        assertThat(summaryResp.statusCode()).isEqualTo(200);
        JsonNode summary = objectMapper.readTree(summaryResp.body());
        assertThat(summary.get("membershipRevenue").decimalValue()).isEqualByComparingTo("15000.00");
        assertThat(summary.get("dailyPassRevenue").decimalValue()).isEqualByComparingTo("3000.00");
        assertThat(summary.get("totalRevenue").decimalValue()).isEqualByComparingTo("18000.00");
        assertThat(summary.get("dailyPassesSoldCount").asLong()).isEqualTo(1L);
        assertThat(summary.get("totalExpenses").decimalValue()).isEqualByComparingTo("10000.00");
        assertThat(summary.get("administrativeResult").decimalValue()).isEqualByComparingTo("8000.00");
        assertThat(summary.get("pendingBalance").decimalValue())
                .isEqualByComparingTo(baselinePendingBalance.add(new BigDecimal("30000.00")));
        assertThat(summary.get("registeredAttendancesCount").asLong()).isEqualTo(1L);
        assertThat(summary.get("attendancesArePartial").asBoolean()).isTrue();
        assertThat(summary.get("administrativeResultNote").asString()).containsIgnoringCase("no constituye utilidad");

        // Verificar serie diaria /revenue
        HttpResponse<String> revenueResp = owner.get("/api/v1/dashboard/revenue?fromDate=" + day1 + "&toDate=" + day3);
        assertThat(revenueResp.statusCode()).isEqualTo(200);
        JsonNode series = objectMapper.readTree(revenueResp.body());
        assertThat(series.size()).isEqualTo(3);

        assertThat(series.get(0).get("date").asString()).isEqualTo(day1.toString());
        assertThat(series.get(0).get("membershipRevenue").decimalValue()).isEqualByComparingTo("15000.00");
        assertThat(series.get(0).get("expenses").decimalValue()).isEqualByComparingTo("0.00");
        assertThat(series.get(0).get("administrativeResult").decimalValue()).isEqualByComparingTo("15000.00");

        assertThat(series.get(1).get("date").asString()).isEqualTo(day2.toString());
        assertThat(series.get(1).get("dailyPassRevenue").decimalValue()).isEqualByComparingTo("3000.00");
        assertThat(series.get(1).get("expenses").decimalValue()).isEqualByComparingTo("10000.00");
        assertThat(series.get(1).get("administrativeResult").decimalValue()).isEqualByComparingTo("-7000.00");

        assertThat(series.get(2).get("date").asString()).isEqualTo(day3.toString());
        assertThat(series.get(2).get("totalRevenue").decimalValue()).isEqualByComparingTo("0.00");

        // Verificar desglose /revenue-by-type
        HttpResponse<String> breakdownResp = owner.get("/api/v1/dashboard/revenue-by-type?fromDate=" + day1 + "&toDate=" + day3);
        assertThat(breakdownResp.statusCode()).isEqualTo(200);
        JsonNode breakdown = objectMapper.readTree(breakdownResp.body());
        assertThat(breakdown.get("totalRevenue").decimalValue()).isEqualByComparingTo("18000.00");
        assertThat(breakdown.get("totalExpenses").decimalValue()).isEqualByComparingTo("10000.00");
        assertThat(findByKey(breakdown.get("revenueByType"), "type", "MEMBERSHIP").get("amount").decimalValue())
                .isEqualByComparingTo("15000.00");
        assertThat(findByKey(breakdown.get("revenueByType"), "type", "DAILY_PASS").get("amount").decimalValue())
                .isEqualByComparingTo("3000.00");
        assertThat(findByKey(breakdown.get("revenueByMethod"), "method", "BANK_TRANSFER").get("amount").decimalValue())
                .isEqualByComparingTo("15000.00");
        assertThat(findByKey(breakdown.get("revenueByMethod"), "method", "CASH").get("amount").decimalValue())
                .isEqualByComparingTo("3000.00");
        assertThat(findByKey(breakdown.get("expensesByCategory"), "category", "UTILITIES").get("percentage").decimalValue())
                .isEqualByComparingTo("100.00");
    }

    private JsonNode findByKey(JsonNode arrayNode, String keyField, String expectedValue) {
        for (JsonNode item : arrayNode) {
            if (expectedValue.equals(item.get(keyField).asString())) {
                return item;
            }
        }
        throw new AssertionError("No se encontró " + keyField + "=" + expectedValue);
    }

    private Long createMembershipPlan(TestApiSession owner, String name, int days, BigDecimal price) throws Exception {
        HttpResponse<String> resp = owner.post("/api/v1/membership-plans", Map.of(
                "name", name, "durationDays", days, "price", price
        ));
        assertThat(resp.statusCode()).isEqualTo(201);
        Long id = objectMapper.readTree(resp.body()).get("id").asLong();
        createdMembershipPlanIds.add(id);
        return id;
    }

    private Long createDailyPassPlan(TestApiSession owner, String name, BigDecimal price) throws Exception {
        HttpResponse<String> resp = owner.post("/api/v1/daily-pass-plans", Map.of("name", name, "price", price));
        assertThat(resp.statusCode()).isEqualTo(201);
        Long id = objectMapper.readTree(resp.body()).get("id").asLong();
        createdDailyPassPlanIds.add(id);
        return id;
    }

    private Long createStudent(TestApiSession session, String firstName, String lastName, String phone) throws Exception {
        HttpResponse<String> resp = session.post("/api/v1/students", Map.of(
                "firstName", firstName, "lastName", lastName, "phone", phone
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

    private Long registerPayment(TestApiSession session, Map<String, Object> body) throws Exception {
        HttpResponse<String> resp = session.post("/api/v1/payments", body);
        assertThat(resp.statusCode()).isEqualTo(201);
        Long id = objectMapper.readTree(resp.body()).get("id").asLong();
        createdPaymentIds.add(id);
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

    private void deleteByIds(String tableName, String auditEntityName, List<Long> ids) {
        if (!ids.isEmpty()) {
            String ph = placeholders(ids.size());
            Object[] args = ids.toArray();
            jdbcTemplate.update(
                    "DELETE FROM audit_logs WHERE entity_name = '" + auditEntityName + "' AND entity_id IN (" + ph + ")",
                    args
            );
            jdbcTemplate.update("DELETE FROM " + tableName + " WHERE id IN (" + ph + ")", args);
            ids.clear();
        }
    }

    private String placeholders(int count) {
        return String.join(",", Collections.nCopies(count, "?"));
    }
}
