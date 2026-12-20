package com.example.unimate;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;

import com.example.unimate.repository.mongodb.UserRepository;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@DirtiesContext
abstract class ApiTestSupport {
    static final String DATABASE = "unipimate_test_" + UUID.randomUUID().toString().replace("-", "");
    static final String ADMIN = "admin@example.org";
    static final String PASSWORD = UUID.randomUUID().toString();
    private final HttpClient client = HttpClient.newHttpClient();
    private final TreeSet<String> successfulRoutes = new TreeSet<>();

    @Autowired MongoTemplate mongo;
    @Autowired ObjectMapper mapper;
    @Autowired UserRepository users;
    @LocalServerPort int port;
    String admin;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.mongodb.database", () -> DATABASE);
        registry.add("unipimate.sync.cron", () -> "-");
        registry.add("UNIPIMATE_ADMIN_EMAIL", () -> ADMIN);
        registry.add("UNIPIMATE_ADMIN_PASSWORD", () -> PASSWORD);
    }

    @BeforeAll
    void start() throws Exception {
        assertThat(mongo.getDb().getName()).isEqualTo(DATABASE);
        admin = login(ADMIN);
    }

    @AfterAll
    void cleanup() throws Exception {
        assertThat(mongo.getDb().getName()).isEqualTo(DATABASE);
        mongo.getDb().drop();
        Files.write(Path.of("target", getClass().getSimpleName() + ".routes"), successfulRoutes);
    }

    HttpResponse<String> send(String method, String path, String token, Object body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api" + path));
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (body != null) request.header("Content-Type", "application/json");
        var data = body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body));
        return client.send(request.method(method, data).build(), HttpResponse.BodyHandlers.ofString());
    }

    JsonNode call(int expected, String method, String path, String token, Object body) throws Exception {
        var response = send(method, path, token, body);
        assertThat(response.statusCode()).as("%s %s", method, path).isEqualTo(expected);
        assertThat(response.body().contains("passwordHash") || response.body().contains(PASSWORD)).isFalse();
        if (expected >= 200 && expected < 300) {
            String route = path.split("\\?")[0].replaceAll("[0-9a-f-]{36}", "{id}");
            successfulRoutes.add(method + " /api" + route);
        }
        return mapper.readTree(response.body().isBlank() ? "null" : response.body());
    }

    String login(String email) throws Exception {
        return call(200, "POST", "/auth/login", null, Map.of("email", email, "password", PASSWORD))
                .get("accessToken").asString();
    }

    record Actor(String id, String token) {}

    Actor register() throws Exception {
        String email = UUID.randomUUID() + "@example.org";
        var profile = call(201, "POST", "/auth/register", null,
                Map.of("name", "Student", "email", email, "password", PASSWORD));
        return new Actor(profile.get("id").asString(), login(email));
    }

    String course() throws Exception {
        return call(201, "POST", "/admin/courses", admin,
                Map.of("code", UUID.randomUUID().toString(), "academicYear", "2026/27", "name", "DB"))
                .get("id").asString();
    }

    String skill() throws Exception {
        return call(201, "POST", "/admin/skills", admin,
                Map.of("sourceId", UUID.randomUUID().toString(), "name", "Java")).get("id").asString();
    }

    Actor student(String course, String skill) throws Exception {
        Actor student = register();
        var profile = call(200, "PATCH", "/me", student.token(), Map.of(
                "courseIds", List.of(course), "skillIds", List.of(skill),
                "languages", List.of("English")));
        assertThat(profile.get("profileComplete").asBoolean()).isTrue();
        return student;
    }

    String group(Actor owner, String course, String skill) throws Exception {
        var input = Map.of("name", "Project", "courseId", course, "maxMembers", 2,
                "requiredSkillIds", List.of(skill));
        var result = call(201, "POST", "/groups", owner.token(), input);
        assertThat(result.get("memberIds").get(0).asString()).isEqualTo(owner.id());
        return result.get("id").asString();
    }

    String invite(String group, Actor owner, Actor candidate) throws Exception {
        var item = call(201, "POST", "/groups/" + group + "/invitations", owner.token(),
                Map.of("studentId", candidate.id()));
        return "/invitations/" + item.get("id").asString();
    }

    String request(String group, Actor candidate) throws Exception {
        var item = call(201, "POST", "/groups/" + group + "/join-requests", candidate.token(), null);
        return "/invitations/" + item.get("id").asString();
    }
}
