package cl.sportmedics.support;

import tools.jackson.databind.ObjectMapper;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

public final class TestApiSession {

    private final String baseUrl;
    private final ObjectMapper objectMapper;
    private final CookieManager cookieManager;
    private final HttpClient httpClient;

    public TestApiSession(int port, ObjectMapper objectMapper) {
        this.baseUrl = "http://localhost:" + port;
        this.objectMapper = objectMapper;
        this.cookieManager = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        this.httpClient = HttpClient.newBuilder()
                .cookieHandler(cookieManager)
                .build();
    }

    public String fetchCsrfToken() throws Exception {
        HttpResponse<String> response = get("/api/v1/auth/csrf");
        assertThat(response.statusCode()).isEqualTo(200);
        return objectMapper.readTree(response.body()).get("token").asString();
    }

    public void login(String username, String password) throws Exception {
        String csrf = fetchCsrfToken();
        HttpResponse<String> response = post(
                "/api/v1/auth/login",
                Map.of("username", username, "password", password),
                csrf
        );
        assertThat(response.statusCode()).isEqualTo(200);
    }

    public String currentCsrfToken() {
        return cookieManager.getCookieStore().getCookies().stream()
                .filter(c -> c.getName().equals("XSRF-TOKEN"))
                .map(HttpCookie::getValue)
                .findFirst()
                .orElse(null);
    }

    public HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + path))
                .GET()
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    public HttpResponse<byte[]> getBytes(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + path))
                .GET()
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
    }

    public HttpResponse<String> post(String path, Object body) throws Exception {
        return send("POST", path, body, currentCsrfToken());
    }

    public HttpResponse<String> post(String path, Object body, String csrfToken) throws Exception {
        return send("POST", path, body, csrfToken);
    }

    public HttpResponse<String> put(String path, Object body) throws Exception {
        return send("PUT", path, body, currentCsrfToken());
    }

    public HttpResponse<String> patch(String path, Object body) throws Exception {
        return send("PATCH", path, body, currentCsrfToken());
    }

    private HttpResponse<String> send(String method, String path, Object body, String csrfToken) throws Exception {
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
