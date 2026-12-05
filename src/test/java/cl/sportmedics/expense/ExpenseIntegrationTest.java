package cl.sportmedics.expense;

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
class ExpenseIntegrationTest {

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
    private final List<Long> createdExpenseIds = new ArrayList<>();

    private String suffix;
    private User ownerUser;
    private User trainerUser;

    @BeforeEach
    void setUp() {
        suffix = UUID.randomUUID().toString().substring(0, 8);
        ownerUser = createDbUser("owner_exp_" + suffix, "Dueño Gastos", "OwnerPass123!", UserRole.OWNER);
        trainerUser = createDbUser("trainer_exp_" + suffix, "Entrenador Gastos", "TrainerPass123!", UserRole.TRAINER);
    }

    @AfterEach
    void tearDown() {
        if (!createdExpenseIds.isEmpty()) {
            String ph = placeholders(createdExpenseIds.size());
            Object[] args = createdExpenseIds.toArray();
            jdbcTemplate.update("DELETE FROM audit_logs WHERE entity_name = 'EXPENSE' AND entity_id IN (" + ph + ")", args);
            jdbcTemplate.update("DELETE FROM expenses WHERE id IN (" + ph + ")", args);
            createdExpenseIds.clear();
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
    void anonymousGets401AndTrainerGets403OnExpenses() throws Exception {
        TestApiSession anonymous = new TestApiSession(port, objectMapper);
        assertThat(anonymous.get("/api/v1/expenses").statusCode()).isEqualTo(401);

        TestApiSession trainer = new TestApiSession(port, objectMapper);
        trainer.login(trainerUser.getUsername(), "TrainerPass123!");
        assertThat(trainer.get("/api/v1/expenses").statusCode()).isEqualTo(403);
        assertThat(trainer.post("/api/v1/expenses", Map.of(
                "description", "No autorizado",
                "category", "OTHER",
                "amount", new BigDecimal("5000")
        )).statusCode()).isEqualTo(403);
    }

    @Test
    void ownerCanRegisterFilterValidateAndAuditExpenses() throws Exception {
        LocalDate today = LocalDate.now(CHILE_ZONE);
        LocalDate lastWeek = today.minusDays(7);

        TestApiSession owner = new TestApiSession(port, objectMapper);
        owner.login(ownerUser.getUsername(), "OwnerPass123!");

        // 1. Registrar gasto de hoy (categoría UTILITIES)
        HttpResponse<String> utilResp = owner.post("/api/v1/expenses", Map.of(
                "description", "Cuenta de luz " + suffix,
                "category", "UTILITIES",
                "amount", new BigDecimal("45000.00")
        ));
        assertThat(utilResp.statusCode()).isEqualTo(201);
        assertThat(utilResp.headers().firstValue("Location")).isPresent();
        JsonNode utilJson = objectMapper.readTree(utilResp.body());
        Long utilId = utilJson.get("id").asLong();
        createdExpenseIds.add(utilId);
        assertThat(utilJson.get("amount").decimalValue()).isEqualByComparingTo("45000.00");
        assertThat(utilJson.get("expenseDate").asString()).isEqualTo(today.toString());
        assertThat(utilJson.get("registeredById").asLong()).isEqualTo(ownerUser.getId());

        // 2. Registrar gasto semana pasada (categoría MAINTENANCE)
        HttpResponse<String> maintResp = owner.post("/api/v1/expenses", Map.of(
                "description", "Mantención caminadora " + suffix,
                "category", "MAINTENANCE",
                "amount", new BigDecimal("30000"),
                "expenseDate", lastWeek.toString()
        ));
        assertThat(maintResp.statusCode()).isEqualTo(201);
        Long maintId = objectMapper.readTree(maintResp.body()).get("id").asLong();
        createdExpenseIds.add(maintId);

        // 3. Consultar detalle y filtrar por categoría y fechas
        assertThat(owner.get("/api/v1/expenses/" + utilId).statusCode()).isEqualTo(200);

        HttpResponse<String> filtered = owner.get(
                "/api/v1/expenses?category=UTILITIES&fromDate=" + today + "&toDate=" + today + "&size=100"
        );
        assertThat(filtered.statusCode()).isEqualTo(200);
        assertThat(filtered.body()).contains("Cuenta de luz " + suffix).doesNotContain("Mantención caminadora " + suffix);

        // 4. Validaciones: monto <= 0 -> 400 y rango invertido -> 400
        assertThat(owner.post("/api/v1/expenses", Map.of(
                "description", "Inválido",
                "category", "OTHER",
                "amount", BigDecimal.ZERO
        )).statusCode()).isEqualTo(400);
        assertThat(owner.get("/api/v1/expenses?fromDate=" + today + "&toDate=" + lastWeek).statusCode()).isEqualTo(400);

        // 5. Auditoría
        List<AuditAction> actions = auditLogRepository
                .findByEntityNameAndEntityIdOrderByCreatedAtDesc("EXPENSE", utilId, Pageable.unpaged())
                .getContent()
                .stream()
                .map(AuditLog::getAction)
                .toList();
        assertThat(actions).contains(AuditAction.EXPENSE_REGISTERED);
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
