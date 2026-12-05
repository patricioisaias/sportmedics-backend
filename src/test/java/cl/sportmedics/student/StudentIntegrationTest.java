package cl.sportmedics.student;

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

import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class StudentIntegrationTest {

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
    private String suffix;
    private User ownerUser;
    private User trainerUser;

    @BeforeEach
    void setUp() {
        suffix = UUID.randomUUID().toString().substring(0, 8);
        ownerUser = createDbUser("owner_stu_" + suffix, "Dueño Alumnos", "OwnerPass123!", UserRole.OWNER);
        trainerUser = createDbUser("trainer_stu_" + suffix, "Entrenador Alumnos", "TrainerPass123!", UserRole.TRAINER);
    }

    @AfterEach
    void tearDown() {
        if (!createdStudentIds.isEmpty()) {
            String studentPlaceholders = String.join(",", createdStudentIds.stream().map(id -> "?").toList());
            Object[] studentArgs = createdStudentIds.toArray();
            jdbcTemplate.update(
                    "DELETE FROM audit_logs WHERE entity_name = 'STUDENT' AND entity_id IN (" + studentPlaceholders + ")",
                    studentArgs
            );
            jdbcTemplate.update("DELETE FROM students WHERE id IN (" + studentPlaceholders + ")", studentArgs);
            createdStudentIds.clear();
        }
        if (!createdUserIds.isEmpty()) {
            String userPlaceholders = String.join(",", createdUserIds.stream().map(id -> "?").toList());
            Object[] userArgs = createdUserIds.toArray();
            jdbcTemplate.update("DELETE FROM audit_logs WHERE user_id IN (" + userPlaceholders + ")", userArgs);
            jdbcTemplate.update("DELETE FROM users WHERE id IN (" + userPlaceholders + ")", userArgs);
            createdUserIds.clear();
        }
    }

    @Test
    void anonymousUserReceives401OnStudentsEndpoint() throws Exception {
        TestApiSession anonymous = new TestApiSession(port, objectMapper);
        HttpResponse<String> response = anonymous.get("/api/v1/students");
        assertThat(response.statusCode()).isEqualTo(401);
    }

    @Test
    void trainerCanCreateUpdateChangeStatusAndAuditLogsArePersisted() throws Exception {
        TestApiSession trainer = new TestApiSession(port, objectMapper);
        trainer.login(trainerUser.getUsername(), "TrainerPass123!");

        HttpResponse<String> createResp = trainer.post("/api/v1/students", Map.of(
                "firstName", "  María  ",
                "lastName", "González_" + suffix,
                "phone", "+5691234" + suffix.substring(0, 4),
                "email", "MARIA." + suffix + "@example.com",
                "notes", "Horario matutino"
        ));
        assertThat(createResp.statusCode()).isEqualTo(201);
        assertThat(createResp.headers().firstValue("Location")).isPresent();

        JsonNode created = objectMapper.readTree(createResp.body());
        Long studentId = created.get("id").asLong();
        createdStudentIds.add(studentId);
        assertThat(created.get("firstName").asString()).isEqualTo("María");
        assertThat(created.get("email").asString()).isEqualTo("maria." + suffix + "@example.com");
        assertThat(created.get("status").asString()).isEqualTo("ACTIVE");
        assertThat(created.get("registrationDate").asString()).isEqualTo(LocalDate.now().toString());

        HttpResponse<String> getResp = trainer.get("/api/v1/students/" + studentId);
        assertThat(getResp.statusCode()).isEqualTo(200);
        assertThat(objectMapper.readTree(getResp.body()).get("notes").asString()).isEqualTo("Horario matutino");

        HttpResponse<String> updateResp = trainer.put("/api/v1/students/" + studentId, Map.of(
                "firstName", "María José",
                "lastName", "González_" + suffix,
                "phone", "+5698888" + suffix.substring(0, 4),
                "email", "",
                "notes", "Cambió a horario tarde"
        ));
        assertThat(updateResp.statusCode()).isEqualTo(200);
        JsonNode updated = objectMapper.readTree(updateResp.body());
        assertThat(updated.get("firstName").asString()).isEqualTo("María José");
        assertThat(updated.get("email").isNull()).isTrue();
        assertThat(updated.get("notes").asString()).isEqualTo("Cambió a horario tarde");

        HttpResponse<String> statusResp = trainer.patch("/api/v1/students/" + studentId + "/status", Map.of(
                "status", "SUSPENDED"
        ));
        assertThat(statusResp.statusCode()).isEqualTo(200);
        assertThat(objectMapper.readTree(statusResp.body()).get("status").asString()).isEqualTo("SUSPENDED");

        List<AuditAction> actions = auditLogRepository
                .findByEntityNameAndEntityIdOrderByCreatedAtDesc("STUDENT", studentId, Pageable.unpaged())
                .getContent()
                .stream()
                .map(AuditLog::getAction)
                .toList();
        assertThat(actions).containsExactlyInAnyOrder(
                AuditAction.STUDENT_CREATED,
                AuditAction.STUDENT_UPDATED,
                AuditAction.STUDENT_STATUS_CHANGED
        );
    }

    @Test
    void ownerCanSearchByNameFullNamePhoneAndFilterByStatusWithStablePagination() throws Exception {
        TestApiSession owner = new TestApiSession(port, objectMapper);
        owner.login(ownerUser.getUsername(), "OwnerPass123!");

        String uniquePhone1 = "9911" + suffix;
        String uniquePhone2 = "9922" + suffix;

        Long student1Id = createStudentViaApi(owner, "Carlos", "Rojas_" + suffix, uniquePhone1);
        Long student2Id = createStudentViaApi(owner, "Camila", "Soto_" + suffix, uniquePhone2);

        HttpResponse<String> deactivate = owner.patch("/api/v1/students/" + student2Id + "/status", Map.of(
                "status", "INACTIVE"
        ));
        assertThat(deactivate.statusCode()).isEqualTo(200);

        // Búsqueda por nombre completo
        String fullNameQuery = URLEncoder.encode("carlos rojas_" + suffix, StandardCharsets.UTF_8);
        HttpResponse<String> byFullName = owner.get("/api/v1/students?query=" + fullNameQuery);
        assertThat(byFullName.statusCode()).isEqualTo(200);
        JsonNode fullNamePage = objectMapper.readTree(byFullName.body());
        assertThat(fullNamePage.get("page").get("totalElements").asInt()).isEqualTo(1);
        assertThat(fullNamePage.get("content").get(0).get("id").asLong()).isEqualTo(student1Id);

        // Búsqueda por teléfono
        HttpResponse<String> byPhone = owner.get("/api/v1/students?query=" + uniquePhone2);
        assertThat(byPhone.statusCode()).isEqualTo(200);
        JsonNode phonePage = objectMapper.readTree(byPhone.body());
        assertThat(phonePage.get("page").get("totalElements").asInt()).isEqualTo(1);
        assertThat(phonePage.get("content").get(0).get("id").asLong()).isEqualTo(student2Id);

        // Filtro combinado query + status
        HttpResponse<String> activeOnly = owner.get("/api/v1/students?query=" + suffix + "&status=ACTIVE");
        assertThat(activeOnly.statusCode()).isEqualTo(200);
        JsonNode activePage = objectMapper.readTree(activeOnly.body());
        assertThat(activePage.get("page").get("totalElements").asInt()).isEqualTo(1);
        assertThat(activePage.get("content").get(0).get("id").asLong()).isEqualTo(student1Id);

        HttpResponse<String> inactiveOnly = owner.get("/api/v1/students?query=" + suffix + "&status=INACTIVE");
        assertThat(inactiveOnly.statusCode()).isEqualTo(200);
        JsonNode inactivePage = objectMapper.readTree(inactiveOnly.body());
        assertThat(inactivePage.get("page").get("totalElements").asInt()).isEqualTo(1);
        assertThat(inactivePage.get("content").get(0).get("id").asLong()).isEqualTo(student2Id);
    }

    @Test
    void validationErrorsReturn400AndUnknownStudentReturns404() throws Exception {
        TestApiSession trainer = new TestApiSession(port, objectMapper);
        trainer.login(trainerUser.getUsername(), "TrainerPass123!");

        HttpResponse<String> invalidCreate = trainer.post("/api/v1/students", Map.of(
                "firstName", "",
                "lastName", "Pérez",
                "phone", "123456",
                "email", "correo-invalido"
        ));
        assertThat(invalidCreate.statusCode()).isEqualTo(400);
        JsonNode error = objectMapper.readTree(invalidCreate.body());
        assertThat(error.get("fieldErrors").has("firstName")).isTrue();
        assertThat(error.get("fieldErrors").has("email")).isTrue();

        HttpResponse<String> notFound = trainer.get("/api/v1/students/999999999");
        assertThat(notFound.statusCode()).isEqualTo(404);
    }

    private Long createStudentViaApi(TestApiSession session, String firstName, String lastName, String phone) throws Exception {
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
}
