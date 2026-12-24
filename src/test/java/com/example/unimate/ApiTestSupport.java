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

// Run HTTP tests on a random port with a separate MongoDB database.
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

    // Route data to the test database and let tests control when synchronization runs.
    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.mongodb.database", () -> DATABASE);
        registry.add("unipimate.sync.cron", () -> "-");
        registry.add("UNIPIMATE_ADMIN_EMAIL", () -> ADMIN);
        registry.add("UNIPIMATE_ADMIN_PASSWORD", () -> PASSWORD);
    }

    // Verify the database before logging in as the test administrator.
    @BeforeAll
    void start() throws Exception {
        assertThat(mongo.getDb().getName()).isEqualTo(DATABASE);
        admin = login(ADMIN);
    }

    // Check the name again before dropping test data and saving successful routes.
    @AfterAll
    void cleanup() throws Exception {
        assertThat(mongo.getDb().getName()).isEqualTo(DATABASE);
        mongo.getDb().drop();
        Files.write(Path.of("target", getClass().getSimpleName() + ".routes"), successfulRoutes);
    }

    // Build a real HTTP request with an optional bearer token and JSON body.
    HttpResponse<String> send(String method, String path, String token, Object body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api" + path));
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (body != null) request.header("Content-Type", "application/json");
        var data = body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body));
        return client.send(request.method(method, data).build(), HttpResponse.BodyHandlers.ofString());
    }

    // Check the expected status and decode the response, including empty responses.
    JsonNode call(int expected, String method, String path, String token, Object body) throws Exception {
        var response = send(method, path, token, body);
        assertThat(response.statusCode()).as("%s %s", method, path).isEqualTo(expected);
        assertThat(response.body().contains("passwordHash") || response.body().contains(PASSWORD)).isFalse();
        // Replace actual IDs with a placeholder so each successful route counts once.
        if (expected >= 200 && expected < 300) {
            String route = path.split("\\?")[0].replaceAll("[0-9a-f-]{36}", "{id}");
            successfulRoutes.add(method + " /api" + route);
        }
        return mapper.readTree(response.body().isBlank() ? "null" : response.body());
    }

    // Log in through the public endpoint and extract the bearer token.
    String login(String email) throws Exception {
        return call(200, "POST", "/auth/login", null, Map.of("email", email, "password", PASSWORD))
                .get("accessToken").asString();
    }

    // Keep a test user's database identity and HTTP credentials together.
    record Actor(String id, String token) {}

    // Register a unique student and log in separately, just like a real client.
    Actor register() throws Exception {
        String email = UUID.randomUUID() + "@example.org";
        var profile = call(201, "POST", "/auth/register", null,
                Map.of("name", "Student", "email", email, "password", PASSWORD));
        return new Actor(profile.get("id").asString(), login(email));
    }

    // Add a course with a unique code and return its internal ID.
    String course() throws Exception {
        return call(201, "POST", "/admin/courses", admin,
                Map.of("code", UUID.randomUUID().toString(), "academicYear", "2026/27", "name", "DB"))
                .get("id").asString();
    }

    // Create a skill with a new source ID to avoid conflicts between tests.
    String skill() throws Exception {
        return call(201, "POST", "/admin/skills", admin,
                Map.of("sourceId", UUID.randomUUID().toString(), "name", "Java")).get("id").asString();
    }

    // Complete the minimum profile needed to join a team.
    Actor student(String course, String skill) throws Exception {
        Actor student = register();
        var profile = call(200, "PATCH", "/me", student.token(), Map.of(
                "courseIds", List.of(course), "skillIds", List.of(skill),
                "languages", List.of("English")));
        assertThat(profile.get("profileComplete").asBoolean()).isTrue();
        return student;
    }

    // Create a two-person team and check that its owner already occupies one place.
    String group(Actor owner, String course, String skill) throws Exception {
        var input = Map.of("name", "Project", "courseId", course, "maxMembers", 2,
                "requiredSkillIds", List.of(skill));
        var result = call(201, "POST", "/groups", owner.token(), input);
        assertThat(result.get("memberIds").get(0).asString()).isEqualTo(owner.id());
        return result.get("id").asString();
    }

    // Invite a student and return the URL used to accept, reject or cancel.
    String invite(String group, Actor owner, Actor candidate) throws Exception {
        var item = call(201, "POST", "/groups/" + group + "/invitations", owner.token(),
                Map.of("studentId", candidate.id()));
        return "/invitations/" + item.get("id").asString();
    }

    // Send a join request and return its decision URL.
    String request(String group, Actor candidate) throws Exception {
        var item = call(201, "POST", "/groups/" + group + "/join-requests", candidate.token(), null);
        return "/invitations/" + item.get("id").asString();
    }
}
