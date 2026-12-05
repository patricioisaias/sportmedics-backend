package cl.sportmedics.attendance;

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

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class AttendanceIntegrationTest {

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
    private final List<Long> createdAttendanceIds = new ArrayList<>();

    private String suffix;
    private User trainerUser;

    @BeforeEach
    void setUp() {
        suffix = UUID.randomUUID().toString().substring(0, 8);
        trainerUser = createDbUser("trainer_att_" + suffix, "Entrenador Asist", "TrainerPass123!", UserRole.TRAINER);
    }

    @AfterEach
    void tearDown() {
        if (!createdAttendanceIds.isEmpty()) {
            String ph = placeholders(createdAttendanceIds.size());
            Object[] args = createdAttendanceIds.toArray();
            jdbcTemplate.update("DELETE FROM audit_logs WHERE entity_name = 'ATTENDANCE' AND entity_id IN (" + ph + ")", args);
            jdbcTemplate.update("DELETE FROM attendances WHERE id IN (" + ph + ")", args);
            createdAttendanceIds.clear();
        }
        if (!createdStudentIds.isEmpty()) {
            String ph = placeholders(createdStudentIds.size());
            Object[] args = createdStudentIds.toArray();
            jdbcTemplate.update("DELETE FROM audit_logs WHERE entity_name = 'STUDENT' AND entity_id IN (" + ph + ")", args);
            jdbcTemplate.update("DELETE FROM students WHERE id IN (" + ph + ")", args);
            createdStudentIds.clear();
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
    void anonymousUserReceives401OnAttendances() throws Exception {
        TestApiSession anonymous = new TestApiSession(port, objectMapper);
        assertThat(anonymous.get("/api/v1/attendances").statusCode()).isEqualTo(401);
    }

    @Test
    void trainerCanRegisterAttendanceWithoutMembershipBlocksSameDayDuplicateAndFiltersByPeriod() throws Exception {
        LocalDate today = LocalDate.now(CHILE_ZONE);
        LocalDate yesterday = today.minusDays(1);

        TestApiSession trainer = new TestApiSession(port, objectMapper);
        trainer.login(trainerUser.getUsername(), "TrainerPass123!");
        Long studentId = createStudent(trainer, "Felipe", "Castro_" + suffix, "9011" + suffix);

        // 1. Registrar visita de hoy sin tener membresía (RN16)
        HttpResponse<String> todayResp = trainer.post("/api/v1/attendances", Map.of(
                "studentId", studentId,
                "attendedAt", LocalDateTime.of(today.getYear(), today.getMonth(), today.getDayOfMonth(), 10, 0).toString(),
                "notes", "Sesión mañana"
        ));
        assertThat(todayResp.statusCode()).isEqualTo(201);
        assertThat(todayResp.headers().firstValue("Location")).isPresent();
        JsonNode todayJson = objectMapper.readTree(todayResp.body());
        Long todayAttId = todayJson.get("id").asLong();
        createdAttendanceIds.add(todayAttId);
        assertThat(todayJson.get("registeredById").asLong()).isEqualTo(trainerUser.getId());

        // 2. Duplicado el mismo día bloqueado -> 409 Conflict (allow-multiple-per-day = false)
        HttpResponse<String> duplicateResp = trainer.post("/api/v1/attendances", Map.of(
                "studentId", studentId,
                "attendedAt", LocalDateTime.of(today.getYear(), today.getMonth(), today.getDayOfMonth(), 18, 30).toString()
        ));
        assertThat(duplicateResp.statusCode()).isEqualTo(409);

        // 3. Visita de ayer permitida -> 201 Created
        HttpResponse<String> yesterdayResp = trainer.post("/api/v1/attendances", Map.of(
                "studentId", studentId,
                "attendedAt", LocalDateTime.of(yesterday.getYear(), yesterday.getMonth(), yesterday.getDayOfMonth(), 19, 0).toString()
        ));
        assertThat(yesterdayResp.statusCode()).isEqualTo(201);
        Long yesterdayAttId = objectMapper.readTree(yesterdayResp.body()).get("id").asLong();
        createdAttendanceIds.add(yesterdayAttId);

        // 4. Filtro por período (solo hoy)
        HttpResponse<String> onlyToday = trainer.get(
                "/api/v1/attendances?studentId=" + studentId + "&fromDate=" + today + "&toDate=" + today
        );
        assertThat(onlyToday.statusCode()).isEqualTo(200);
        JsonNode onlyTodayPage = objectMapper.readTree(onlyToday.body());
        assertThat(onlyTodayPage.get("page").get("totalElements").asInt()).isEqualTo(1);
        assertThat(onlyTodayPage.get("content").get(0).get("id").asLong()).isEqualTo(todayAttId);

        // Rango de fechas inválido -> 400
        assertThat(trainer.get("/api/v1/attendances?fromDate=" + today + "&toDate=" + yesterday).statusCode())
                .isEqualTo(400);

        // 5. Historial del alumno
        HttpResponse<String> studentHistory = trainer.get("/api/v1/students/" + studentId + "/attendances");
        assertThat(studentHistory.statusCode()).isEqualTo(200);
        assertThat(objectMapper.readTree(studentHistory.body()).get("page").get("totalElements").asInt()).isEqualTo(2);

        // 6. Auditoría
        List<AuditAction> actions = auditLogRepository
                .findByEntityNameAndEntityIdOrderByCreatedAtDesc("ATTENDANCE", todayAttId, Pageable.unpaged())
                .getContent()
                .stream()
                .map(AuditLog::getAction)
                .toList();
        assertThat(actions).contains(AuditAction.ATTENDANCE_REGISTERED);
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
