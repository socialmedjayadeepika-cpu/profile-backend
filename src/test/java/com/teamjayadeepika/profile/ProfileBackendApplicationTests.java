package com.teamjayadeepika.profile;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import static org.junit.jupiter.api.Assertions.*;

// Requires a dedicated, disposable PostgreSQL test database. Never use production credentials.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=${TEST_JDBC_DATABASE_URL}",
        "spring.datasource.username=${TEST_DB_USERNAME}",
        "spring.datasource.password=${TEST_DB_PASSWORD}",
        "app.secure-cookie=false",
        "app.allowed-origins=http://localhost:3000",
        "app.bootstrap-admin.email=owner@example.test",
        "app.bootstrap-admin.password=TestOnly-Owner-Password-93"
})
class ProfileBackendApplicationTests {
    @LocalServerPort int port;
    private static final String ROOT = "/api/v1";

    private HttpClient browser() {
        return HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
    }

    private HttpResponse<String> request(HttpClient client, String method, String path, String body,
                                         String contentType, String csrf, String origin) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (contentType != null) request.header("Content-Type", contentType);
        if (csrf != null) request.header("X-CSRF-TOKEN", csrf);
        if (origin != null) request.header("Origin", origin);
        request.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(HttpClient client, String path) throws Exception {
        return request(client, "GET", path, null, null, null, null);
    }

    private String field(String body, String field) {
        var match = Pattern.compile("\"" + field + "\"\\s*:\\s*\"([^\"]+)\"").matcher(body);
        assertTrue(match.find(), "Expected response field " + field);
        return match.group(1);
    }

    private String csrf(HttpClient client) throws Exception {
        var response = get(client, ROOT + "/auth/csrf");
        assertEquals(200, response.statusCode());
        return field(response.body(), "token");
    }

    private HttpResponse<String> post(HttpClient client, String path, String body) throws Exception {
        return request(client, "POST", ROOT + path, body, "application/json", csrf(client), null);
    }

    private HttpResponse<String> login(HttpClient client, String email, String password) throws Exception {
        String form = "username=" + URLEncoder.encode(email, StandardCharsets.UTF_8)
                + "&password=" + URLEncoder.encode(password, StandardCharsets.UTF_8);
        return request(client, "POST", ROOT + "/auth/login", form,
                "application/x-www-form-urlencoded", csrf(client), null);
    }

    @Test
    void publicHealthAndProtectedRoutes() throws Exception {
        HttpClient anonymous = browser();
        assertEquals(200, get(anonymous, ROOT + "/status").statusCode());
        assertEquals(200, get(anonymous, "/actuator/health").statusCode());
        assertEquals(401, get(anonymous, ROOT + "/auth/me").statusCode());
        assertEquals(401, get(anonymous, ROOT + "/admin/overview").statusCode());
        assertEquals(403, request(anonymous, "POST", ROOT + "/auth/login",
                "username=owner@example.test&password=anything", "application/x-www-form-urlencoded", null, null).statusCode());
        assertEquals(403, request(anonymous, "GET", ROOT + "/auth/csrf", null, null, null, "https://untrusted.example").statusCode());
        var trusted = request(anonymous, "GET", ROOT + "/auth/csrf", null, null, null, "http://localhost:3000");
        assertEquals("http://localhost:3000", trusted.headers().firstValue("Access-Control-Allow-Origin").orElse(""));
    }

    @Test
    void invitationActivationRolesAndLogout() throws Exception {
        HttpClient admin = browser();
        assertEquals(401, login(admin, "owner@example.test", "wrong-password").statusCode());
        assertEquals(204, login(admin, "owner@example.test", "TestOnly-Owner-Password-93").statusCode());
        assertTrue(get(admin, ROOT + "/auth/me").body().contains("ADMIN"));
        assertEquals(200, get(admin, ROOT + "/admin/overview").statusCode());
        assertEquals(403, get(admin, ROOT + "/client/profile").statusCode());

        String email = "client-" + UUID.randomUUID() + "@example.test";
        String details = "{\"email\":\"" + email + "\",\"displayName\":\"Test Client\"}";
        var invite = post(admin, "/admin/clients", details);
        assertEquals(201, invite.statusCode());
        String id = field(invite.body(), "clientId");
        String token = field(invite.body(), "token");
        assertEquals(409, post(admin, "/admin/clients", details).statusCode());
        var list = get(admin, ROOT + "/admin/clients?page=0");
        assertEquals(200, list.statusCode());
        assertFalse(list.body().contains(token));
        assertFalse(list.body().contains("passwordHash"));

        var replacement = post(admin, "/admin/clients/" + id + "/invite", "{}");
        assertEquals(200, replacement.statusCode());
        String fresh = field(replacement.body(), "token");
        assertNotEquals(token, fresh);
        HttpClient client = browser();
        String password = "TestOnly-Client-Password-93";
        assertEquals(401, login(client, email, password).statusCode());
        assertEquals(400, post(client, "/auth/activate", "{\"token\":\"" + token + "\",\"password\":\"" + password + "\"}").statusCode());
        String activation = "{\"token\":\"" + fresh + "\",\"password\":\"" + password + "\"}";
        assertEquals(204, post(client, "/auth/activate", activation).statusCode());
        assertEquals(400, post(client, "/auth/activate", activation).statusCode());
        assertEquals(204, login(client, email, password).statusCode());
        assertTrue(get(client, ROOT + "/client/profile").body().contains(email));
        assertEquals(403, get(client, ROOT + "/admin/overview").statusCode());
        assertEquals(403, post(client, "/admin/clients", details).statusCode());
        assertEquals(204, post(client, "/auth/logout", "{}").statusCode());
        assertEquals(401, get(client, ROOT + "/auth/me").statusCode());
        assertEquals(204, post(admin, "/auth/logout", "{}").statusCode());
        assertEquals(401, get(admin, ROOT + "/admin/overview").statusCode());
    }
}
