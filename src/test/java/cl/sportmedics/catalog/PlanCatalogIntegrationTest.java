package cl.sportmedics.catalog;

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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class PlanCatalogIntegrationTest {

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
    private final List<Long> createdMembershipPlanIds = new ArrayList<>();
    private final List<Long> createdDailyPassPlanIds = new ArrayList<>();
    private String suffix;
    private User ownerUser;
    private User trainerUser;

    @BeforeEach
    void setUp() {
        suffix = UUID.randomUUID().toString().substring(0, 8);
        ownerUser = createDbUser("owner_plan_" + suffix, "Dueño Planes", "OwnerPass123!", UserRole.OWNER);
        trainerUser = createDbUser("trainer_plan_" + suffix, "Entrenador Planes", "TrainerPass123!", UserRole.TRAINER);
    }

    @AfterEach
    void tearDown() {
        if (!createdMembershipPlanIds.isEmpty()) {
            String placeholders = placeholders(createdMembershipPlanIds.size());
            Object[] args = createdMembershipPlanIds.toArray();
            jdbcTemplate.update(
                    "DELETE FROM audit_logs WHERE entity_name = 'MEMBERSHIP_PLAN' AND entity_id IN (" + placeholders + ")",
                    args
            );
            jdbcTemplate.update("DELETE FROM membership_plans WHERE id IN (" + placeholders + ")", args);
            createdMembershipPlanIds.clear();
        }
        if (!createdDailyPassPlanIds.isEmpty()) {
            String placeholders = placeholders(createdDailyPassPlanIds.size());
            Object[] args = createdDailyPassPlanIds.toArray();
            jdbcTemplate.update(
                    "DELETE FROM audit_logs WHERE entity_name = 'DAILY_PASS_PLAN' AND entity_id IN (" + placeholders + ")",
                    args
            );
            jdbcTemplate.update("DELETE FROM daily_pass_plans WHERE id IN (" + placeholders + ")", args);
            createdDailyPassPlanIds.clear();
        }
        if (!createdUserIds.isEmpty()) {
            String placeholders = placeholders(createdUserIds.size());
            Object[] args = createdUserIds.toArray();
            jdbcTemplate.update("DELETE FROM audit_logs WHERE user_id IN (" + placeholders + ")", args);
            jdbcTemplate.update("DELETE FROM users WHERE id IN (" + placeholders + ")", args);
            createdUserIds.clear();
        }
    }

    @Test
    void anonymousUserReceives401OnPlanCatalogs() throws Exception {
        TestApiSession anonymous = new TestApiSession(port, objectMapper);
        assertThat(anonymous.get("/api/v1/membership-plans").statusCode()).isEqualTo(401);
        assertThat(anonymous.get("/api/v1/daily-pass-plans").statusCode()).isEqualTo(401);
    }

    @Test
    void ownerCanManageMembershipPlansWithUniquenessLogicalDeleteAndAudit() throws Exception {
        TestApiSession owner = new TestApiSession(port, objectMapper);
        owner.login(ownerUser.getUsername(), "OwnerPass123!");

        String planName = "Mensualidad General " + suffix;
        HttpResponse<String> createResp = owner.post("/api/v1/membership-plans", Map.of(
                "name", "  " + planName + "  ",
                "description", "Acceso libre 30 días",
                "durationDays", 30,
                "price", new BigDecimal("25000.00")
        ));
        assertThat(createResp.statusCode()).isEqualTo(201);
        assertThat(createResp.headers().firstValue("Location")).isPresent();

        JsonNode created = objectMapper.readTree(createResp.body());
        Long planId = created.get("id").asLong();
        createdMembershipPlanIds.add(planId);
        assertThat(created.get("name").asString()).isEqualTo(planName);
        assertThat(created.get("durationDays").asInt()).isEqualTo(30);
        assertThat(created.get("price").decimalValue()).isEqualByComparingTo("25000.00");
        assertThat(created.get("active").asBoolean()).isTrue();

        // Duplicado case-insensitive -> 409
        HttpResponse<String> duplicateResp = owner.post("/api/v1/membership-plans", Map.of(
                "name", planName.toUpperCase(),
                "durationDays", 30,
                "price", new BigDecimal("25000")
        ));
        assertThat(duplicateResp.statusCode()).isEqualTo(409);

        // Actualizar precio y descripción
        HttpResponse<String> updateResp = owner.put("/api/v1/membership-plans/" + planId, Map.of(
                "name", planName,
                "description", "Acceso libre actualizado",
                "durationDays", 30,
                "price", new BigDecimal("28000.50")
        ));
        assertThat(updateResp.statusCode()).isEqualTo(200);
        assertThat(objectMapper.readTree(updateResp.body()).get("price").decimalValue())
                .isEqualByComparingTo("28000.50");

        // Baja lógica y filtro activeOnly
        HttpResponse<String> deactivateResp = owner.patch("/api/v1/membership-plans/" + planId + "/status", Map.of(
                "active", false
        ));
        assertThat(deactivateResp.statusCode()).isEqualTo(200);
        assertThat(objectMapper.readTree(deactivateResp.body()).get("active").asBoolean()).isFalse();

        assertThat(owner.get("/api/v1/membership-plans?activeOnly=true").body()).doesNotContain(planName);
        assertThat(owner.get("/api/v1/membership-plans?activeOnly=false").body()).contains(planName);

        // Auditoría
        List<AuditAction> actions = auditLogRepository
                .findByEntityNameAndEntityIdOrderByCreatedAtDesc("MEMBERSHIP_PLAN", planId, Pageable.unpaged())
                .getContent()
                .stream()
                .map(AuditLog::getAction)
                .toList();
        assertThat(actions).contains(AuditAction.MEMBERSHIP_PLAN_CREATED, AuditAction.MEMBERSHIP_PLAN_UPDATED);
    }

    @Test
    void ownerCanManageDailyPassPlansWithUniquenessLogicalDeleteAndAudit() throws Exception {
        TestApiSession owner = new TestApiSession(port, objectMapper);
        owner.login(ownerUser.getUsername(), "OwnerPass123!");

        String passName = "Pase Diario General " + suffix;
        HttpResponse<String> createResp = owner.post("/api/v1/daily-pass-plans", Map.of(
                "name", passName,
                "description", "Uso por el día",
                "price", new BigDecimal("3000.00")
        ));
        assertThat(createResp.statusCode()).isEqualTo(201);
        JsonNode created = objectMapper.readTree(createResp.body());
        Long passId = created.get("id").asLong();
        createdDailyPassPlanIds.add(passId);
        assertThat(created.get("price").decimalValue()).isEqualByComparingTo("3000.00");
        assertThat(created.get("active").asBoolean()).isTrue();

        // Duplicado -> 409
        HttpResponse<String> duplicate = owner.post("/api/v1/daily-pass-plans", Map.of(
                "name", passName.toLowerCase(),
                "price", new BigDecimal("3000")
        ));
        assertThat(duplicate.statusCode()).isEqualTo(409);

        // Actualizar precio
        HttpResponse<String> updateResp = owner.put("/api/v1/daily-pass-plans/" + passId, Map.of(
                "name", passName,
                "description", "Precio ajustado",
                "price", new BigDecimal("3500")
        ));
        assertThat(updateResp.statusCode()).isEqualTo(200);
        assertThat(objectMapper.readTree(updateResp.body()).get("price").decimalValue())
                .isEqualByComparingTo("3500.00");

        // Baja lógica y filtro activeOnly
        HttpResponse<String> deactivate = owner.patch("/api/v1/daily-pass-plans/" + passId + "/status", Map.of(
                "active", false
        ));
        assertThat(deactivate.statusCode()).isEqualTo(200);

        assertThat(owner.get("/api/v1/daily-pass-plans?activeOnly=true").body()).doesNotContain(passName);
        assertThat(owner.get("/api/v1/daily-pass-plans").body()).contains(passName);

        // Auditoría
        List<AuditAction> actions = auditLogRepository
                .findByEntityNameAndEntityIdOrderByCreatedAtDesc("DAILY_PASS_PLAN", passId, Pageable.unpaged())
                .getContent()
                .stream()
                .map(AuditLog::getAction)
                .toList();
        assertThat(actions).contains(AuditAction.DAILY_PASS_PLAN_CREATED, AuditAction.DAILY_PASS_PLAN_UPDATED);
    }

    @Test
    void trainerCanReadPlansButReceives403WhenModifyingEitherCatalog() throws Exception {
        TestApiSession owner = new TestApiSession(port, objectMapper);
        owner.login(ownerUser.getUsername(), "OwnerPass123!");

        HttpResponse<String> mpCreate = owner.post("/api/v1/membership-plans", Map.of(
                "name", "Plan Lectura " + suffix,
                "durationDays", 30,
                "price", new BigDecimal("22000")
        ));
        Long mpId = objectMapper.readTree(mpCreate.body()).get("id").asLong();
        createdMembershipPlanIds.add(mpId);

        HttpResponse<String> dpCreate = owner.post("/api/v1/daily-pass-plans", Map.of(
                "name", "Pase Lectura " + suffix,
                "price", new BigDecimal("3000")
        ));
        Long dpId = objectMapper.readTree(dpCreate.body()).get("id").asLong();
        createdDailyPassPlanIds.add(dpId);

        TestApiSession trainer = new TestApiSession(port, objectMapper);
        trainer.login(trainerUser.getUsername(), "TrainerPass123!");

        // TRAINER puede consultar ambos catálogos
        assertThat(trainer.get("/api/v1/membership-plans").statusCode()).isEqualTo(200);
        assertThat(trainer.get("/api/v1/membership-plans/" + mpId).statusCode()).isEqualTo(200);
        assertThat(trainer.get("/api/v1/daily-pass-plans").statusCode()).isEqualTo(200);
        assertThat(trainer.get("/api/v1/daily-pass-plans/" + dpId).statusCode()).isEqualTo(200);

        // TRAINER recibe 403 al crear, editar o desactivar planes de membresía
        assertThat(trainer.post("/api/v1/membership-plans", Map.of(
                "name", "Bloqueado " + suffix,
                "durationDays", 30,
                "price", new BigDecimal("10000")
        )).statusCode()).isEqualTo(403);
        assertThat(trainer.put("/api/v1/membership-plans/" + mpId, Map.of(
                "name", "Alterado " + suffix,
                "durationDays", 30,
                "price", new BigDecimal("1000")
        )).statusCode()).isEqualTo(403);
        assertThat(trainer.patch("/api/v1/membership-plans/" + mpId + "/status", Map.of(
                "active", false
        )).statusCode()).isEqualTo(403);

        // TRAINER recibe 403 al crear, editar o desactivar pases diarios
        assertThat(trainer.post("/api/v1/daily-pass-plans", Map.of(
                "name", "Pase Bloqueado " + suffix,
                "price", new BigDecimal("1000")
        )).statusCode()).isEqualTo(403);
        assertThat(trainer.put("/api/v1/daily-pass-plans/" + dpId, Map.of(
                "name", "Pase Alterado " + suffix,
                "price", new BigDecimal("500")
        )).statusCode()).isEqualTo(403);
        assertThat(trainer.patch("/api/v1/daily-pass-plans/" + dpId + "/status", Map.of(
                "active", false
        )).statusCode()).isEqualTo(403);
    }

    @Test
    void invalidPricesAndDurationsAreRejectedWith400() throws Exception {
        TestApiSession owner = new TestApiSession(port, objectMapper);
        owner.login(ownerUser.getUsername(), "OwnerPass123!");

        HttpResponse<String> invalidMembership = owner.post("/api/v1/membership-plans", Map.of(
                "name", "",
                "durationDays", 0,
                "price", BigDecimal.ZERO
        ));
        assertThat(invalidMembership.statusCode()).isEqualTo(400);
        JsonNode mpErrors = objectMapper.readTree(invalidMembership.body()).get("fieldErrors");
        assertThat(mpErrors.has("name")).isTrue();
        assertThat(mpErrors.has("durationDays")).isTrue();
        assertThat(mpErrors.has("price")).isTrue();

        HttpResponse<String> invalidDailyPass = owner.post("/api/v1/daily-pass-plans", Map.of(
                "name", "Pase Negativo " + suffix,
                "price", new BigDecimal("-500")
        ));
        assertThat(invalidDailyPass.statusCode()).isEqualTo(400);
        assertThat(objectMapper.readTree(invalidDailyPass.body()).get("fieldErrors").has("price")).isTrue();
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
        return String.join(",", java.util.Collections.nCopies(count, "?"));
    }
}
