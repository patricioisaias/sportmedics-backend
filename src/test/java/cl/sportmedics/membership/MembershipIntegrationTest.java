package cl.sportmedics.membership;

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
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class MembershipIntegrationTest {

    private static final ZoneId CHILE_ZONE = ZoneId.of("America/Santiago");

    @LocalServerPort
    private int port;

    @Autowired
    private UserRepository userRepository;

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
    private final List<Long> createdPlanIds = new ArrayList<>();
    private final List<Long> createdMembershipIds = new ArrayList<>();

    private String suffix;
    private User ownerUser;
    private User trainerUser;

    @BeforeEach
    void setUp() {
        suffix = UUID.randomUUID().toString().substring(0, 8);
        ownerUser = createDbUser("owner_mem_" + suffix, "Dueño Membresías", "OwnerPass123!", UserRole.OWNER);
        trainerUser = createDbUser("trainer_mem_" + suffix, "Entrenador Membresías", "TrainerPass123!", UserRole.TRAINER);
    }

    @AfterEach
    void tearDown() {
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
        if (!createdPlanIds.isEmpty()) {
            String ph = placeholders(createdPlanIds.size());
            Object[] args = createdPlanIds.toArray();
            jdbcTemplate.update("DELETE FROM audit_logs WHERE entity_name = 'MEMBERSHIP_PLAN' AND entity_id IN (" + ph + ")", args);
            jdbcTemplate.update("DELETE FROM membership_plans WHERE id IN (" + ph + ")", args);
            createdPlanIds.clear();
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
    void anonymousUserReceives401OnMemberships() throws Exception {
        TestApiSession anonymous = new TestApiSession(port, objectMapper);
        assertThat(anonymous.get("/api/v1/memberships").statusCode()).isEqualTo(401);
        assertThat(anonymous.get("/api/v1/memberships/expiring").statusCode()).isEqualTo(401);
    }

    @Test
    void trainerCanContractKeepHistoricalSnapshotAfterPriceChangeRenewEarlyAndViewHistory() throws Exception {
        LocalDate today = LocalDate.now(CHILE_ZONE);

        TestApiSession owner = new TestApiSession(port, objectMapper);
        owner.login(ownerUser.getUsername(), "OwnerPass123!");
        Long planId = createPlan(owner, "Mensualidad " + suffix, 30, new BigDecimal("25000.00"));

        TestApiSession trainer = new TestApiSession(port, objectMapper);
        trainer.login(trainerUser.getUsername(), "TrainerPass123!");
        Long studentId = createStudent(trainer, "Lucía", "Vega_" + suffix, "9100" + suffix);

        // 1. Contratar membresía de 30 días desde hoy
        HttpResponse<String> createResp = trainer.post("/api/v1/memberships", Map.of(
                "studentId", studentId,
                "planId", planId,
                "startDate", today.toString()
        ));
        assertThat(createResp.statusCode()).isEqualTo(201);
        assertThat(createResp.headers().firstValue("Location")).isPresent();

        JsonNode first = objectMapper.readTree(createResp.body());
        Long firstId = first.get("id").asLong();
        createdMembershipIds.add(firstId);
        assertThat(first.get("startDate").asString()).isEqualTo(today.toString());
        assertThat(first.get("endDate").asString()).isEqualTo(today.plusDays(29).toString());
        assertThat(first.get("price").decimalValue()).isEqualByComparingTo("25000.00");
        assertThat(first.get("paidAmount").decimalValue()).isEqualByComparingTo("0.00");
        assertThat(first.get("balance").decimalValue()).isEqualByComparingTo("25000.00");
        assertThat(first.get("status").asString()).isEqualTo("ACTIVE");

        // 2. OWNER actualiza precio y nombre del plan (RN06: contrato histórico no cambia)
        HttpResponse<String> updatePlan = owner.put("/api/v1/membership-plans/" + planId, Map.of(
                "name", "Mensualidad Reajustada " + suffix,
                "durationDays", 30,
                "price", new BigDecimal("30000.00")
        ));
        assertThat(updatePlan.statusCode()).isEqualTo(200);

        HttpResponse<String> reloadedFirst = trainer.get("/api/v1/memberships/" + firstId);
        assertThat(reloadedFirst.statusCode()).isEqualTo(200);
        JsonNode reloadedJson = objectMapper.readTree(reloadedFirst.body());
        assertThat(reloadedJson.get("planNameSnapshot").asString()).isEqualTo("Mensualidad " + suffix);
        assertThat(reloadedJson.get("price").decimalValue()).isEqualByComparingTo("25000.00");

        // 3. Renovación anticipada manual (RN04: inicia día siguiente al vencimiento y toma nuevo precio)
        HttpResponse<String> renewResp = trainer.post("/api/v1/memberships/" + firstId + "/renew", null);
        assertThat(renewResp.statusCode()).isEqualTo(201);
        JsonNode renewed = objectMapper.readTree(renewResp.body());
        Long renewedId = renewed.get("id").asLong();
        createdMembershipIds.add(renewedId);
        assertThat(renewed.get("startDate").asString()).isEqualTo(today.plusDays(30).toString());
        assertThat(renewed.get("endDate").asString()).isEqualTo(today.plusDays(59).toString());
        assertThat(renewed.get("price").decimalValue()).isEqualByComparingTo("30000.00");
        assertThat(renewed.get("planNameSnapshot").asString()).isEqualTo("Mensualidad Reajustada " + suffix);

        // 4. Bloquear contratación solapada -> 409 Conflict
        HttpResponse<String> overlapResp = trainer.post("/api/v1/memberships", Map.of(
                "studentId", studentId,
                "planId", planId,
                "startDate", today.plusDays(10).toString()
        ));
        assertThat(overlapResp.statusCode()).isEqualTo(409);

        // 5. Historial del alumno conserva ambas membresías ordenadas por startDate desc
        HttpResponse<String> historyResp = trainer.get("/api/v1/students/" + studentId + "/memberships");
        assertThat(historyResp.statusCode()).isEqualTo(200);
        JsonNode history = objectMapper.readTree(historyResp.body());
        assertThat(history.size()).isEqualTo(2);
        assertThat(history.get(0).get("id").asLong()).isEqualTo(renewedId);
        assertThat(history.get(1).get("id").asLong()).isEqualTo(firstId);
    }

    @Test
    void expiredAndExpiringQueriesAndRenewalAfterExpirationWorkCorrectly() throws Exception {
        LocalDate today = LocalDate.now(CHILE_ZONE);

        TestApiSession owner = new TestApiSession(port, objectMapper);
        owner.login(ownerUser.getUsername(), "OwnerPass123!");
        Long plan30Id = createPlan(owner, "Plan 30 " + suffix, 30, new BigDecimal("25000.00"));
        Long plan5Id = createPlan(owner, "Plan 5 " + suffix, 5, new BigDecimal("10000.00"));

        TestApiSession trainer = new TestApiSession(port, objectMapper);
        trainer.login(trainerUser.getUsername(), "TrainerPass123!");
        Long studentA = createStudent(trainer, "Diego", "Araya_" + suffix, "9200" + suffix);
        Long studentB = createStudent(trainer, "Sofía", "Mora_" + suffix, "9300" + suffix);

        // Membresía ya vencida para Alumno A (hace 40 días -> venció hace 11 días)
        HttpResponse<String> pastResp = trainer.post("/api/v1/memberships", Map.of(
                "studentId", studentA,
                "planId", plan30Id,
                "startDate", today.minusDays(40).toString()
        ));
        assertThat(pastResp.statusCode()).isEqualTo(201);
        JsonNode past = objectMapper.readTree(pastResp.body());
        Long pastId = past.get("id").asLong();
        createdMembershipIds.add(pastId);
        assertThat(past.get("status").asString()).isEqualTo("EXPIRED");

        // Filtro por status efectivo EXPIRED vs ACTIVE
        JsonNode expiredList = objectMapper.readTree(
                trainer.get("/api/v1/memberships?studentId=" + studentA + "&status=EXPIRED").body()
        );
        assertThat(expiredList.get("page").get("totalElements").asInt()).isEqualTo(1);
        assertThat(expiredList.get("content").get(0).get("id").asLong()).isEqualTo(pastId);

        JsonNode activeListBeforeRenew = objectMapper.readTree(
                trainer.get("/api/v1/memberships?studentId=" + studentA + "&status=ACTIVE").body()
        );
        assertThat(activeListBeforeRenew.get("page").get("totalElements").asInt()).isEqualTo(0);

        // Renovar la vencida comienza hoy (RN03 + RN05)
        HttpResponse<String> renewExpired = trainer.post("/api/v1/memberships/" + pastId + "/renew", null);
        assertThat(renewExpired.statusCode()).isEqualTo(201);
        JsonNode renewedA = objectMapper.readTree(renewExpired.body());
        Long renewedAId = renewedA.get("id").asLong();
        createdMembershipIds.add(renewedAId);
        assertThat(renewedA.get("startDate").asString()).isEqualTo(today.toString());
        assertThat(renewedA.get("endDate").asString()).isEqualTo(today.plusDays(29).toString());

        // Membresía de 5 días para Alumno B -> vence en 4 días (debe aparecer en expiring?days=7)
        HttpResponse<String> expiringResp = trainer.post("/api/v1/memberships", Map.of(
                "studentId", studentB,
                "planId", plan5Id,
                "startDate", today.toString()
        ));
        assertThat(expiringResp.statusCode()).isEqualTo(201);
        Long expiringId = objectMapper.readTree(expiringResp.body()).get("id").asLong();
        createdMembershipIds.add(expiringId);

        HttpResponse<String> expiringQuery = trainer.get("/api/v1/memberships/expiring?days=7");
        assertThat(expiringQuery.statusCode()).isEqualTo(200);
        List<Long> expiringIds = new ArrayList<>();
        for (JsonNode node : objectMapper.readTree(expiringQuery.body())) {
            expiringIds.add(node.get("id").asLong());
        }
        assertThat(expiringIds).contains(expiringId);
        assertThat(expiringIds).doesNotContain(pastId, renewedAId);
    }

    @Test
    void trainerCanCancelActiveMembershipAndInactiveStudentCannotContract() throws Exception {
        TestApiSession owner = new TestApiSession(port, objectMapper);
        owner.login(ownerUser.getUsername(), "OwnerPass123!");
        Long planId = createPlan(owner, "Plan Cancel " + suffix, 30, new BigDecimal("25000.00"));

        TestApiSession trainer = new TestApiSession(port, objectMapper);
        trainer.login(trainerUser.getUsername(), "TrainerPass123!");
        Long studentId = createStudent(trainer, "Andrés", "Fuentes_" + suffix, "9400" + suffix);

        HttpResponse<String> createResp = trainer.post("/api/v1/memberships", Map.of(
                "studentId", studentId,
                "planId", planId
        ));
        assertThat(createResp.statusCode()).isEqualTo(201);
        Long membershipId = objectMapper.readTree(createResp.body()).get("id").asLong();
        createdMembershipIds.add(membershipId);

        // TRAINER puede cancelar membresía activa
        HttpResponse<String> cancelResp = trainer.post("/api/v1/memberships/" + membershipId + "/cancel", null);
        assertThat(cancelResp.statusCode()).isEqualTo(200);
        assertThat(objectMapper.readTree(cancelResp.body()).get("status").asString()).isEqualTo("CANCELLED");

        // No se puede renovar una membresía cancelada
        HttpResponse<String> renewCancelled = trainer.post("/api/v1/memberships/" + membershipId + "/renew", null);
        assertThat(renewCancelled.statusCode()).isEqualTo(400);

        // Alumno inactivo no puede contratar hasta reactivarse
        assertThat(trainer.patch("/api/v1/students/" + studentId + "/status", Map.of("status", "INACTIVE")).statusCode())
                .isEqualTo(200);
        assertThat(trainer.post("/api/v1/memberships", Map.of(
                "studentId", studentId,
                "planId", planId
        )).statusCode()).isEqualTo(400);

        // Verificar auditoría de creación y cancelación
        List<AuditAction> actions = auditLogRepository
                .findByEntityNameAndEntityIdOrderByCreatedAtDesc("MEMBERSHIP", membershipId, Pageable.unpaged())
                .getContent()
                .stream()
                .map(AuditLog::getAction)
                .toList();
        assertThat(actions).contains(AuditAction.MEMBERSHIP_CREATED, AuditAction.MEMBERSHIP_CANCELLED);
    }

    private Long createPlan(TestApiSession owner, String name, int days, BigDecimal price) throws Exception {
        HttpResponse<String> response = owner.post("/api/v1/membership-plans", Map.of(
                "name", name,
                "durationDays", days,
                "price", price
        ));
        assertThat(response.statusCode()).isEqualTo(201);
        Long id = objectMapper.readTree(response.body()).get("id").asLong();
        createdPlanIds.add(id);
        return id;
    }

    private Long createStudent(TestApiSession session, String firstName, String lastName, String phone) throws Exception {
        HttpResponse<String> response = session.post("/api/v1/students", Map.of(
                "firstName", firstName,
                "lastName", lastName,
                "phone", phone
        ));
        assertThat(response.statusCode()).isEqualTo(201);
        Long id = objectMapper.readTree(response.body()).get("id").asLong();
        createdStudentIds.add(id);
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
