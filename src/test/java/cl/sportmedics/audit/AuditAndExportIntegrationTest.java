package cl.sportmedics.audit;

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
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class AuditAndExportIntegrationTest {

    private static final ZoneId CHILE_ZONE = ZoneId.of("America/Santiago");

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
    private final List<Long> createdPlanIds = new ArrayList<>();
    private final List<Long> createdMembershipIds = new ArrayList<>();
    private final List<Long> createdPaymentIds = new ArrayList<>();
    private final List<Long> createdExpenseIds = new ArrayList<>();

    private String suffix;
    private User ownerUser;
    private User trainerUser;

    @BeforeEach
    void setUp() {
        suffix = UUID.randomUUID().toString().substring(0, 8);
        ownerUser = createDbUser("owner_exp2_" + suffix, "Dueño Export", "OwnerPass123!", UserRole.OWNER);
        trainerUser = createDbUser("trainer_exp2_" + suffix, "Entrenador Export", "TrainerPass123!", UserRole.TRAINER);
    }

    @AfterEach
    void tearDown() {
        deleteByIds("expenses", "EXPENSE", createdExpenseIds);
        deleteByIds("payments", "PAYMENT", createdPaymentIds);
        deleteByIds("memberships", "MEMBERSHIP", createdMembershipIds);
        deleteByIds("students", "STUDENT", createdStudentIds);
        deleteByIds("membership_plans", "MEMBERSHIP_PLAN", createdPlanIds);
        if (!createdUserIds.isEmpty()) {
            String ph = placeholders(createdUserIds.size());
            Object[] args = createdUserIds.toArray();
            jdbcTemplate.update("DELETE FROM audit_logs WHERE user_id IN (" + ph + ")", args);
            jdbcTemplate.update("DELETE FROM users WHERE id IN (" + ph + ")", args);
            createdUserIds.clear();
        }
    }

    @Test
    void studentOperationalFiltersSortingEnrichmentAndCsvExportWork() throws Exception {
        LocalDate today = LocalDate.now(CHILE_ZONE);
        TestApiSession owner = new TestApiSession(port, objectMapper);
        owner.login(ownerUser.getUsername(), "OwnerPass123!");
        Long plan5Id = createPlan(owner, "Plan 5d " + suffix, 5, new BigDecimal("10000.00"));
        Long plan30Id = createPlan(owner, "Plan 30d " + suffix, 30, new BigDecimal("25000.00"));

        TestApiSession trainer = new TestApiSession(port, objectMapper);
        trainer.login(trainerUser.getUsername(), "TrainerPass123!");

        Long stuExpiring = createStudent(trainer, "Ana", "Alpha_" + suffix, "9010" + suffix, today.minusDays(10));
        Long stuExpired = createStudent(trainer, "Zoe", "Beta_" + suffix, "9020" + suffix, today.minusDays(2));
        Long stuNoMem = createStudent(trainer, "Bruno", "Gamma_" + suffix, "9030" + suffix, today);

        // Ana: membresía por vencer en 4 días con saldo pendiente ($10.000)
        Long memExpiring = createMembership(trainer, stuExpiring, plan5Id, today);
        assertThat(memExpiring).isPositive();

        // Zoe: membresía vencida pagada completa
        Long memExpired = createMembership(trainer, stuExpired, plan30Id, today.minusDays(40));
        HttpResponse<String> payResp = trainer.post("/api/v1/payments", Map.of(
                "type", "MEMBERSHIP",
                "membershipId", memExpired,
                "amount", new BigDecimal("25000.00"),
                "method", "BANK_TRANSFER"
        ));
        assertThat(payResp.statusCode()).isEqualTo(201);
        createdPaymentIds.add(objectMapper.readTree(payResp.body()).get("id").asLong());

        // Ordenar por firstName asc: Ana, Bruno, Zoe
        JsonNode byName = objectMapper.readTree(
                trainer.get("/api/v1/students?query=" + suffix + "&sort=firstName,asc").body()
        );
        assertThat(byName.get("content").get(0).get("id").asLong()).isEqualTo(stuExpiring);
        assertThat(byName.get("content").get(0).get("latestMembership").get("expiringSoon").asBoolean()).isTrue();
        assertThat(byName.get("content").get(0).get("totalPendingBalance").decimalValue())
                .isEqualByComparingTo("10000.00");
        assertThat(byName.get("content").get(1).get("id").asLong()).isEqualTo(stuNoMem);
        assertThat(byName.get("content").get(2).get("id").asLong()).isEqualTo(stuExpired);

        // Ordenar por registrationDate desc: Bruno (hoy), Zoe (-2d), Ana (-10d)
        JsonNode byDate = objectMapper.readTree(
                trainer.get("/api/v1/students?query=" + suffix + "&sort=registrationDate,desc").body()
        );
        assertThat(byDate.get("content").get(0).get("id").asLong()).isEqualTo(stuNoMem);
        assertThat(byDate.get("content").get(2).get("id").asLong()).isEqualTo(stuExpiring);

        // Filtros operativos
        assertSingleResult(trainer, "/api/v1/students?query=" + suffix + "&membershipFilter=EXPIRING", stuExpiring);
        assertSingleResult(trainer, "/api/v1/students?query=" + suffix + "&membershipFilter=PENDING_BALANCE", stuExpiring);
        assertSingleResult(trainer, "/api/v1/students?query=" + suffix + "&membershipFilter=EXPIRED", stuExpired);
        assertSingleResult(trainer, "/api/v1/students?query=" + suffix + "&membershipFilter=NO_MEMBERSHIP", stuNoMem);

        // Exportación Excel .xlsx alumnos (TRAINER permitido) con fecha y filtro en el nombre
        HttpResponse<byte[]> xlsxResp = trainer.getBytes(
                "/api/v1/students/export?query=" + suffix + "&membershipFilter=EXPIRING&sort=firstName,asc"
        );
        assertThat(xlsxResp.statusCode()).isEqualTo(200);
        assertThat(xlsxResp.headers().firstValue("Content-Type").orElse(""))
                .contains("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        assertThat(xlsxResp.headers().firstValue("Content-Disposition").orElse(""))
                .contains("sportmedics-alumnos-por-vencer-" + today + ".xlsx");
        assertThat(xlsxResp.body().length).isGreaterThan(500);
        // Archivo .xlsx es un contenedor ZIP que comienza con "PK"
        assertThat(xlsxResp.body()[0]).isEqualTo((byte) 'P');
        assertThat(xlsxResp.body()[1]).isEqualTo((byte) 'K');
    }

    @Test
    void auditLogsAndFinancialCsvExportsAreRestrictedToOwner() throws Exception {
        TestApiSession anonymous = new TestApiSession(port, objectMapper);
        assertThat(anonymous.get("/api/v1/audit-logs").statusCode()).isEqualTo(401);

        TestApiSession trainer = new TestApiSession(port, objectMapper);
        trainer.login(trainerUser.getUsername(), "TrainerPass123!");
        assertThat(trainer.get("/api/v1/audit-logs").statusCode()).isEqualTo(403);
        assertThat(trainer.get("/api/v1/payments/export").statusCode()).isEqualTo(403);
        assertThat(trainer.get("/api/v1/expenses/export").statusCode()).isEqualTo(403);

        TestApiSession owner = new TestApiSession(port, objectMapper);
        owner.login(ownerUser.getUsername(), "OwnerPass123!");

        HttpResponse<String> expResp = owner.post("/api/v1/expenses", Map.of(
                "description", "Gasto CSV " + suffix,
                "category", "OTHER",
                "amount", new BigDecimal("7500.00")
        ));
        assertThat(expResp.statusCode()).isEqualTo(201);
        createdExpenseIds.add(objectMapper.readTree(expResp.body()).get("id").asLong());

        HttpResponse<String> auditResp = owner.get("/api/v1/audit-logs?action=EXPENSE_REGISTERED&entityName=EXPENSE");
        assertThat(auditResp.statusCode()).isEqualTo(200);
        assertThat(objectMapper.readTree(auditResp.body()).get("page").get("totalElements").asInt()).isGreaterThanOrEqualTo(1);

        LocalDate today = LocalDate.now(CHILE_ZONE);
        HttpResponse<byte[]> paymentsXlsx = owner.getBytes("/api/v1/payments/export");
        assertThat(paymentsXlsx.statusCode()).isEqualTo(200);
        assertThat(paymentsXlsx.headers().firstValue("Content-Disposition").orElse(""))
                .contains("sportmedics-pagos-" + today + ".xlsx");
        assertThat(paymentsXlsx.body()[0]).isEqualTo((byte) 'P');
        assertThat(paymentsXlsx.body()[1]).isEqualTo((byte) 'K');

        HttpResponse<byte[]> expensesXlsx = owner.getBytes("/api/v1/expenses/export");
        assertThat(expensesXlsx.statusCode()).isEqualTo(200);
        assertThat(expensesXlsx.headers().firstValue("Content-Disposition").orElse(""))
                .contains("sportmedics-gastos-" + today + ".xlsx");
        assertThat(expensesXlsx.body()[0]).isEqualTo((byte) 'P');
        assertThat(expensesXlsx.body()[1]).isEqualTo((byte) 'K');
    }

    private void assertSingleResult(TestApiSession session, String url, Long expectedStudentId) throws Exception {
        HttpResponse<String> resp = session.get(url);
        assertThat(resp.statusCode()).isEqualTo(200);
        JsonNode page = objectMapper.readTree(resp.body());
        assertThat(page.get("page").get("totalElements").asInt()).isEqualTo(1);
        assertThat(page.get("content").get(0).get("id").asLong()).isEqualTo(expectedStudentId);
    }

    private Long createPlan(TestApiSession owner, String name, int days, BigDecimal price) throws Exception {
        HttpResponse<String> resp = owner.post("/api/v1/membership-plans", Map.of(
                "name", name, "durationDays", days, "price", price
        ));
        assertThat(resp.statusCode()).isEqualTo(201);
        Long id = objectMapper.readTree(resp.body()).get("id").asLong();
        createdPlanIds.add(id);
        return id;
    }

    private Long createStudent(TestApiSession session, String firstName, String lastName, String phone, LocalDate regDate)
            throws Exception {
        HttpResponse<String> resp = session.post("/api/v1/students", Map.of(
                "firstName", firstName,
                "lastName", lastName,
                "phone", phone,
                "registrationDate", regDate.toString()
        ));
        assertThat(resp.statusCode()).isEqualTo(201);
        Long id = objectMapper.readTree(resp.body()).get("id").asLong();
        createdStudentIds.add(id);
        return id;
    }

    private Long createMembership(TestApiSession session, Long studentId, Long planId, LocalDate startDate) throws Exception {
        HttpResponse<String> resp = session.post("/api/v1/memberships", Map.of(
                "studentId", studentId,
                "planId", planId,
                "startDate", startDate.toString()
        ));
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
