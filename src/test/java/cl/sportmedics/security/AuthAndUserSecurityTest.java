package cl.sportmedics.security;

import cl.sportmedics.audit.entity.AuditLog;
import cl.sportmedics.audit.repository.AuditLogRepository;
import cl.sportmedics.common.enums.AuditAction;
import cl.sportmedics.common.enums.UserRole;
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

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class AuthAndUserSecurityTest {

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
    private String suffix;
    private User ownerUser;
    private User trainerUser;
    private User inactiveUser;

    @BeforeEach
    void setUp() {
        suffix = UUID.randomUUID().toString().substring(0, 8);
        ownerUser = createDbUser("owner_" + suffix, "Dueño Test", "OwnerPass123!", UserRole.OWNER, true);
        trainerUser = createDbUser("trainer_" + suffix, "Entrenador Test", "TrainerPass123!", UserRole.TRAINER, true);
        inactiveUser = createDbUser("inactive_" + suffix, "Inactivo Test", "InactivePass123!", UserRole.TRAINER, false);
    }

    @AfterEach
    void tearDown() {
        if (!createdUserIds.isEmpty()) {
            String placeholders = String.join(",", createdUserIds.stream().map(id -> "?").toList());
            Object[] args = createdUserIds.toArray();
            jdbcTemplate.update("DELETE FROM audit_logs WHERE user_id IN (" + placeholders + ")", args);
            jdbcTemplate.update(
                    "DELETE FROM audit_logs WHERE entity_name = 'USER' AND entity_id IN (" + placeholders + ")",
                    args
            );
            jdbcTemplate.update("DELETE FROM users WHERE id IN (" + placeholders + ")", args);
            createdUserIds.clear();
        }
    }

    @Test
    void csrfEndpointIssuesXsrfCookieAndPostWithoutCsrfIsRejected() throws Exception {
        TestSessionClient client = newClient();

        HttpResponse<String> csrfResponse = client.get("/api/v1/auth/csrf");
        assertThat(csrfResponse.statusCode()).isEqualTo(200);
        JsonNode csrfBody = objectMapper.readTree(csrfResponse.body());
        assertThat(csrfBody.get("token").asString()).isNotBlank();
        assertThat(csrfBody.get("headerName").asString()).isEqualTo("X-XSRF-TOKEN");
        assertThat(client.cookieValue("XSRF-TOKEN")).isNotBlank();

        HttpResponse<String> postWithoutCsrf = client.postWithoutCsrf(
                "/api/v1/auth/login",
                Map.of("username", ownerUser.getUsername(), "password", "OwnerPass123!")
        );
        assertThat(postWithoutCsrf.statusCode()).isEqualTo(403);
        JsonNode errorBody = objectMapper.readTree(postWithoutCsrf.body());
        assertThat(errorBody.get("status").asInt()).isEqualTo(403);
    }

    @Test
    void anonymousUserGets401OnProtectedEndpoints() throws Exception {
        TestSessionClient anonymous = newClient();

        HttpResponse<String> meResponse = anonymous.get("/api/v1/auth/me");
        assertThat(meResponse.statusCode()).isEqualTo(401);
        assertThat(objectMapper.readTree(meResponse.body()).get("status").asInt()).isEqualTo(401);

        HttpResponse<String> usersResponse = anonymous.get("/api/v1/users");
        assertThat(usersResponse.statusCode()).isEqualTo(401);
        assertThat(objectMapper.readTree(usersResponse.body()).get("status").asInt()).isEqualTo(401);
    }

    @Test
    void loginSetsHttpOnlySessionCookieAllowsAuthMeAndLogoutInvalidatesSession() throws Exception {
        TestSessionClient client = newClient();
        String csrf = client.fetchCsrfToken();

        HttpResponse<String> loginResponse = client.post(
                "/api/v1/auth/login",
                csrf,
                Map.of("username", ownerUser.getUsername(), "password", "OwnerPass123!")
        );
        assertThat(loginResponse.statusCode()).isEqualTo(200);

        List<String> setCookies = loginResponse.headers().allValues("Set-Cookie");
        assertThat(setCookies).anyMatch(c -> c.contains("SPORTMEDICS_SESSION=") && c.contains("HttpOnly"));

        JsonNode loginBody = objectMapper.readTree(loginResponse.body());
        assertThat(loginBody.get("username").asString()).isEqualTo(ownerUser.getUsername());
        assertThat(loginBody.get("role").asString()).isEqualTo("OWNER");
        assertThat(loginBody.has("passwordHash")).isFalse();

        HttpResponse<String> meResponse = client.get("/api/v1/auth/me");
        assertThat(meResponse.statusCode()).isEqualTo(200);
        assertThat(objectMapper.readTree(meResponse.body()).get("id").asLong()).isEqualTo(ownerUser.getId());

        HttpResponse<String> logoutResponse = client.post("/api/v1/auth/logout", client.currentCsrfToken(), null);
        assertThat(logoutResponse.statusCode()).isEqualTo(204);

        HttpResponse<String> meAfterLogout = client.get("/api/v1/auth/me");
        assertThat(meAfterLogout.statusCode()).isEqualTo(401);
    }

    @Test
    void loginRejectsInvalidCredentialsAndInactiveUsersWith401() throws Exception {
        TestSessionClient client = newClient();
        String csrf = client.fetchCsrfToken();

        HttpResponse<String> wrongPass = client.post(
                "/api/v1/auth/login",
                csrf,
                Map.of("username", ownerUser.getUsername(), "password", "WrongPassword!")
        );
        assertThat(wrongPass.statusCode()).isEqualTo(401);
        assertThat(objectMapper.readTree(wrongPass.body()).get("status").asInt()).isEqualTo(401);

        HttpResponse<String> unknownUser = client.post(
                "/api/v1/auth/login",
                client.currentCsrfToken(),
                Map.of("username", "nonexistent_" + suffix, "password", "SomePass123!")
        );
        assertThat(unknownUser.statusCode()).isEqualTo(401);

        HttpResponse<String> inactiveLogin = client.post(
                "/api/v1/auth/login",
                client.currentCsrfToken(),
                Map.of("username", inactiveUser.getUsername(), "password", "InactivePass123!")
        );
        assertThat(inactiveLogin.statusCode()).isEqualTo(401);
        assertThat(objectMapper.readTree(inactiveLogin.body()).get("message").asString())
                .containsIgnoringCase("desactivada");
    }

    @Test
    void trainerCanAccessAuthMeButReceives403OnUserAdministration() throws Exception {
        TestSessionClient trainerClient = newClient();
        String csrf = trainerClient.fetchCsrfToken();

        HttpResponse<String> login = trainerClient.post(
                "/api/v1/auth/login",
                csrf,
                Map.of("username", trainerUser.getUsername(), "password", "TrainerPass123!")
        );
        assertThat(login.statusCode()).isEqualTo(200);

        HttpResponse<String> me = trainerClient.get("/api/v1/auth/me");
        assertThat(me.statusCode()).isEqualTo(200);
        assertThat(objectMapper.readTree(me.body()).get("role").asString()).isEqualTo("TRAINER");

        HttpResponse<String> listUsers = trainerClient.get("/api/v1/users");
        assertThat(listUsers.statusCode()).isEqualTo(403);
        assertThat(objectMapper.readTree(listUsers.body()).get("status").asInt()).isEqualTo(403);

        HttpResponse<String> createUser = trainerClient.post(
                "/api/v1/users",
                trainerClient.currentCsrfToken(),
                Map.of(
                        "username", "blocked_" + suffix,
                        "fullName", "No Permitido",
                        "password", "Password123!",
                        "role", "TRAINER"
                )
        );
        assertThat(createUser.statusCode()).isEqualTo(403);
    }

    @Test
    void ownerCanManageUsersWithAuditLogsAndDeactivationRevokesActiveSession() throws Exception {
        TestSessionClient ownerClient = newClient();
        String csrf = ownerClient.fetchCsrfToken();

        HttpResponse<String> login = ownerClient.post(
                "/api/v1/auth/login",
                csrf,
                Map.of("username", ownerUser.getUsername(), "password", "OwnerPass123!")
        );
        assertThat(login.statusCode()).isEqualTo(200);

        // 1. Crear usuario TRAINER
        String newUsername = "staff_" + suffix;
        HttpResponse<String> createResp = ownerClient.post(
                "/api/v1/users",
                ownerClient.currentCsrfToken(),
                Map.of(
                        "username", newUsername,
                        "fullName", "Profesor Nuevo",
                        "password", "InitialPass123!",
                        "role", "TRAINER"
                )
        );
        assertThat(createResp.statusCode()).isEqualTo(201);
        assertThat(createResp.headers().firstValue("Location")).isPresent();
        JsonNode createdBody = objectMapper.readTree(createResp.body());
        Long createdId = createdBody.get("id").asLong();
        createdUserIds.add(createdId);
        assertThat(createdBody.get("username").asString()).isEqualTo(newUsername);
        assertThat(createdBody.get("active").asBoolean()).isTrue();
        assertThat(createdBody.has("passwordHash")).isFalse();

        // 2. Rechazar username duplicado (409)
        HttpResponse<String> duplicateResp = ownerClient.post(
                "/api/v1/users",
                ownerClient.currentCsrfToken(),
                Map.of(
                        "username", newUsername.toUpperCase(),
                        "fullName", "Duplicado",
                        "password", "AnotherPass123!",
                        "role", "TRAINER"
                )
        );
        assertThat(duplicateResp.statusCode()).isEqualTo(409);

        // 3. Listar y consultar usuario
        HttpResponse<String> listResp = ownerClient.get("/api/v1/users?size=100");
        assertThat(listResp.statusCode()).isEqualTo(200);
        assertThat(listResp.body()).contains(newUsername);

        HttpResponse<String> getResp = ownerClient.get("/api/v1/users/" + createdId);
        assertThat(getResp.statusCode()).isEqualTo(200);
        assertThat(objectMapper.readTree(getResp.body()).get("fullName").asString()).isEqualTo("Profesor Nuevo");

        // 4. Actualizar usuario
        HttpResponse<String> updateResp = ownerClient.put(
                "/api/v1/users/" + createdId,
                ownerClient.currentCsrfToken(),
                Map.of("fullName", "Profesor Actualizado", "role", "TRAINER")
        );
        assertThat(updateResp.statusCode()).isEqualTo(200);
        assertThat(objectMapper.readTree(updateResp.body()).get("fullName").asString()).isEqualTo("Profesor Actualizado");

        // 5. Restablecer contraseña y verificar login con nueva contraseña
        HttpResponse<String> resetResp = ownerClient.patch(
                "/api/v1/users/" + createdId + "/password",
                ownerClient.currentCsrfToken(),
                Map.of("newPassword", "NewSecretPass123!")
        );
        assertThat(resetResp.statusCode()).isEqualTo(204);

        TestSessionClient staffClient = newClient();
        String staffCsrf = staffClient.fetchCsrfToken();
        HttpResponse<String> staffLogin = staffClient.post(
                "/api/v1/auth/login",
                staffCsrf,
                Map.of("username", newUsername, "password", "NewSecretPass123!")
        );
        assertThat(staffLogin.statusCode()).isEqualTo(200);
        assertThat(staffClient.get("/api/v1/auth/me").statusCode()).isEqualTo(200);

        // 6. Desactivar usuario y verificar que su sesión activa se revoca de inmediato
        HttpResponse<String> deactivateResp = ownerClient.patch(
                "/api/v1/users/" + createdId + "/status",
                ownerClient.currentCsrfToken(),
                Map.of("active", false)
        );
        assertThat(deactivateResp.statusCode()).isEqualTo(200);
        assertThat(objectMapper.readTree(deactivateResp.body()).get("active").asBoolean()).isFalse();

        HttpResponse<String> staffAfterDeactivation = staffClient.get("/api/v1/auth/me");
        assertThat(staffAfterDeactivation.statusCode()).isEqualTo(401);

        // 7. OWNER no puede desactivarse a sí mismo (400)
        HttpResponse<String> selfDeactivate = ownerClient.patch(
                "/api/v1/users/" + ownerUser.getId() + "/status",
                ownerClient.currentCsrfToken(),
                Map.of("active", false)
        );
        assertThat(selfDeactivate.statusCode()).isEqualTo(400);

        // 8. Verificar registros de auditoría generados
        List<AuditAction> actions = auditLogRepository
                .findByEntityNameAndEntityIdOrderByCreatedAtDesc("USER", createdId, Pageable.unpaged())
                .getContent()
                .stream()
                .map(AuditLog::getAction)
                .toList();
        assertThat(actions).contains(
                AuditAction.USER_CREATED,
                AuditAction.USER_UPDATED,
                AuditAction.USER_STATUS_CHANGED
        );
    }

    private User createDbUser(String username, String fullName, String rawPassword, UserRole role, boolean active) {
        User user = new User();
        user.setUsername(username);
        user.setFullName(fullName);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setRole(role);
        user.setActive(active);
        User saved = userRepository.save(user);
        createdUserIds.add(saved.getId());
        return saved;
    }

    private TestSessionClient newClient() {
        return new TestSessionClient("http://localhost:" + port, objectMapper);
    }

    private static final class TestSessionClient {
        private final String baseUrl;
        private final ObjectMapper objectMapper;
        private final CookieManager cookieManager;
        private final HttpClient httpClient;

        private TestSessionClient(String baseUrl, ObjectMapper objectMapper) {
            this.baseUrl = baseUrl;
            this.objectMapper = objectMapper;
            this.cookieManager = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
            this.httpClient = HttpClient.newBuilder()
                    .cookieHandler(cookieManager)
                    .build();
        }

        private String fetchCsrfToken() throws Exception {
            HttpResponse<String> response = get("/api/v1/auth/csrf");
            assertThat(response.statusCode()).isEqualTo(200);
            return objectMapper.readTree(response.body()).get("token").asString();
        }

        private String currentCsrfToken() {
            return cookieValue("XSRF-TOKEN");
        }

        private String cookieValue(String name) {
            return cookieManager.getCookieStore().getCookies().stream()
                    .filter(c -> c.getName().equals(name))
                    .map(HttpCookie::getValue)
                    .findFirst()
                    .orElse(null);
        }

        private HttpResponse<String> get(String path) throws Exception {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + path))
                    .GET()
                    .build();
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        }

        private HttpResponse<String> postWithoutCsrf(String path, Object body) throws Exception {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + path))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                    .build();
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        }

        private HttpResponse<String> post(String path, String csrfToken, Object body) throws Exception {
            return sendWithBody("POST", path, csrfToken, body);
        }

        private HttpResponse<String> put(String path, String csrfToken, Object body) throws Exception {
            return sendWithBody("PUT", path, csrfToken, body);
        }

        private HttpResponse<String> patch(String path, String csrfToken, Object body) throws Exception {
            return sendWithBody("PATCH", path, csrfToken, body);
        }

        private HttpResponse<String> sendWithBody(String method, String path, String csrfToken, Object body) throws Exception {
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + path));
            if (csrfToken != null) {
                builder.header("X-XSRF-TOKEN", csrfToken);
            }
            if (body != null) {
                builder.header("Content-Type", "application/json");
                builder.method(method, HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)));
            } else {
                builder.method(method, HttpRequest.BodyPublishers.noBody());
            }
            return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        }
    }
}
