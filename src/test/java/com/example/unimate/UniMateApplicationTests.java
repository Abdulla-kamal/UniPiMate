package com.example.unimate;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.example.unimate.model.enums.*;
import com.example.unimate.model.mongodb.*;
import com.example.unimate.model.neo4j.*;
import com.example.unimate.repository.mongodb.*;
import com.example.unimate.repository.neo4j.*;
import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.neo4j.core.Neo4jClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@DirtiesContext
class UniMateApplicationTests {
    private static final String DATABASE = "unipimate_test_" + UUID.randomUUID().toString().replace("-", "");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.mongodb.database", () -> DATABASE);
        registry.add("UNIPIMATE_ADMIN_EMAIL", () -> "");
        registry.add("UNIPIMATE_ADMIN_PASSWORD", () -> "");
    }

    @LocalServerPort int port;
    @Autowired MongoTemplate mongo;
    @Autowired MongoTransactionManager transactions;
    @Autowired UserRepository users;
    @Autowired CourseRepository courses;
    @Autowired SkillRepository skills;
    @Autowired ProjectGroupRepository groups;
    @Autowired InvitationRepository invitations;
    @Autowired SyncEventRepository events;
    @Autowired Neo4jClient graph;
    @Autowired CourseNodeRepository courseNodes;
    @Autowired SkillNodeRepository skillNodes;
    @Autowired ProjectGroupNodeRepository groupNodes;
    @Autowired StudentNodeRepository studentNodes;
    @Autowired ObjectMapper mapper;

    @BeforeEach
    void verifyIsolation() {
        assertThat(mongo.getDb().getName()).isEqualTo(DATABASE);
    }

    @AfterAll
    void cleanup() {
        verifyIsolation();
        mongo.getDb().drop();
    }

    @Test
    void healthAndSwaggerWorkOverHttp() throws Exception {
        var client = HttpClient.newHttpClient();
        var health = mapper.readTree(get(client, "/api/health"));
        assertThat(health.path("status").asString()).isEqualTo("UP");
        assertThat(health.path("mongoAvailable").asBoolean()).isTrue();
        assertThat(health.path("graphAvailable").asBoolean()).isTrue();
        assertThat(get(client, "/swagger-ui/index.html")).contains("Swagger UI");
        String spec = get(client, "/v3/api-docs");
        var docs = mapper.readTree(spec);
        assertThat(docs.at("/info/title").asString()).isEqualTo("UniPiMate API");
        assertThat(docs.at("/components/securitySchemes/bearer/scheme").asString()).isEqualTo("bearer");
        var paths = docs.get("paths");
        assertThat(paths.has("/api/health")).isTrue();
        assertThat(paths.has("/api/auth/login")).isTrue();
        var parameters = paths.get("/api/skills").get("get").get("parameters");
        assertThat(parameters.toString()).doesNotContain("\"sort\"").contains("\"maximum\":100");
        assertThat(paths.get("/api/invitations/{id}/accept").get("post")
                .get("security").get(0).has("bearer")).isTrue();
        Files.writeString(Path.of("target/openapi.json"), spec.replace("127.0.0.1:" + port, "localhost:8080"));
        Files.writeString(Path.of("target/health.routes"), "GET /api/health\n");
    }

    private String get(HttpClient client, String path) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(path).isEqualTo(200);
        return response.body();
    }

    @Test
    void sharedUserCollectionSupportsIncompleteProfilesAndUniqueNormalizedEmails() {
        var student = users.save(new Student("Ada", " Ada@Example.org ", "test-hash"));
        assertThat(student.isProfileComplete()).isFalse();
        assertThat(student.getCreatedAt()).isNotNull();
        assertThat(student.getUpdatedAt()).isNotNull();
        student.updateProfile(Set.of("course"), Set.of("skill"), Set.of("it"), Set.of());
        users.save(student);
        var loaded = (Student) users.findByEmail("ada@example.org").orElseThrow();
        assertThat(loaded.isProfileComplete()).isTrue();
        assertThat(loaded.getRole()).isEqualTo(Role.STUDENT);
        assertThat(mapper.writeValueAsString(loaded)).doesNotContain("passwordHash", "test-hash");
        var admin = users.save(new Administrator("Admin", "admin@example.org", "test-hash"));
        assertThat(users.findById(admin.getId()).orElseThrow()).isInstanceOf(Administrator.class);
        assertThatThrownBy(() -> users.save(new Administrator("Admin", "ADA@example.org", "test-hash")))
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void catalogueCrudUniqueKeysAndOptimisticLocking() {
        var course = courses.save(new Course("DB", "2026/27", "Databases", null));
        var stale = courses.findById(course.getId()).orElseThrow();
        course.setDescription("Distributed databases");
        courses.save(course);
        assertThat(courses.findById(course.getId()).orElseThrow().getDescription()).isEqualTo("Distributed databases");
        assertThatThrownBy(() -> courses.save(stale)).isInstanceOf(OptimisticLockingFailureException.class);
        assertThatThrownBy(() -> courses.save(new Course("DB", "2026/27", "Duplicate", null)))
                .isInstanceOf(DuplicateKeyException.class);
        courses.save(new Course("DB", "2025/26", "Databases", null));
        courses.delete(course);
        assertThat(courses.findById(course.getId())).isEmpty();
        var skill = skills.save(new Skill("skill-1", "Java", null, "technical"));
        assertThat(skills.findById(skill.getId())).isPresent();
        assertThatThrownBy(() -> skills.save(new Skill("skill-1", "Other", null, null)))
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void membershipUniquenessAppliesAcrossGroupsUntilArchived() {
        var group = new ProjectGroup("Team", null, "db", "owner", 2, Set.of("java"));
        assertThat(group.getMemberIds()).containsExactly("owner");
        group.addMember("member");
        assertThat(group.isFull()).isTrue();
        assertThatThrownBy(() -> group.addMember("third")).isInstanceOf(IllegalStateException.class);
        groups.save(group);
        var other = new ProjectGroup("Team 2", null, "db", "other", 2, Set.of("java"));
        other.addMember("member");
        assertThatThrownBy(() -> groups.insert(other)).isInstanceOf(DuplicateKeyException.class);
        group.close();
        groups.save(group);
        assertThatThrownBy(() -> groups.insert(other)).isInstanceOf(DuplicateKeyException.class);
        groups.save(new ProjectGroup("Cloud", null, "cloud", "member", 2, Set.of("docker")));
        group.archive();
        groups.save(group);
        var replacement = new ProjectGroup("Next", null, "db", "member", 2, Set.of("java"));
        groups.save(replacement);
        assertThat(groups.findById(group.getId()).orElseThrow().getStatus()).isEqualTo(GroupStatus.ARCHIVED);
    }

    @Test
    void invalidGroupsCannotBePersisted() {
        assertThatThrownBy(() -> groups.save(new ProjectGroup("Team", null, "db", "a", 0, Set.of("java"))))
                .isInstanceOf(ConstraintViolationException.class);
        assertThatThrownBy(() -> groups.save(new ProjectGroup("Team", null, "db", "a", 2, Set.of())))
                .isInstanceOf(ConstraintViolationException.class);
    }

    @Test
    void pendingUniquenessCoversBothDirectionsAndPreservesHistory() {
        var sent = invitations.save(new Invitation(InvitationType.INVITATION, "owner", "candidate", "team"));
        assertThatThrownBy(() -> invitations.save(
                new Invitation(InvitationType.JOIN_REQUEST, "candidate", "owner", "team")))
                .isInstanceOf(DuplicateKeyException.class);
        sent.resolve(InvitationStatus.REJECTED, Instant.now());
        invitations.save(sent);
        invitations.save(new Invitation(InvitationType.JOIN_REQUEST, "candidate", "owner", "team"));
        var history = invitations.findById(sent.getId()).orElseThrow();
        assertThat(history.getRespondedAt()).isNotNull();
        assertThat(history.getStatus()).isEqualTo(InvitationStatus.REJECTED);
        assertThatThrownBy(() -> history.resolve(InvitationStatus.ACCEPTED, Instant.now()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void businessWriteAndEventCommitOrRollBackTogether() {
        var tx = new TransactionTemplate(transactions);
        for (boolean rollback : List.of(true, false)) {
            var skill = new Skill("event-" + rollback, "Java", null, null);
            SyncEvent event = tx.execute(status -> {
                skills.save(skill);
                var saved = events.save(new SyncEvent(AggregateType.SKILL, skill.getId(),
                        skill.getVersion(), SyncOperation.UPSERT));
                if (rollback) status.setRollbackOnly();
                return saved;
            });
            long committed = System.nanoTime();
            assertThat(skills.existsById(skill.getId())).isEqualTo(!rollback);
            assertThat(events.existsById(event.getId())).isEqualTo(!rollback);
            if (!rollback) {
                try {
                    await().atMost(Duration.ofSeconds(25)).until(() ->
                            events.findById(event.getId()).orElseThrow().getStatus() == SyncStatus.COMPLETED);
                    assertThat(skillNodes.existsById(skill.getId())).isTrue();
                    System.out.println("Scheduled projection observed after " +
                            Duration.ofNanos(System.nanoTime() - committed).toMillis() + " ms");
                } finally {
                    skillNodes.deleteById(skill.getId());
                }
            }
        }
    }

    @Test
    void graphCrudAndAllFiveDirectedRelationships() {
        String id = UUID.randomUUID().toString();
        String courseId = UUID.randomUUID().toString();
        String skillId = UUID.randomUUID().toString();
        String groupId = UUID.randomUUID().toString();
        try {
            var course = courseNodes.save(new CourseNode(courseId, "Databases", "2026/27", null));
            var skill = skillNodes.save(new SkillNode(skillId, "Java", null));
            groupNodes.save(new ProjectGroupNode(groupId, "Team", 2, GroupStatus.OPEN, course, Set.of(skill), null));
            studentNodes.save(new StudentNode(id, "Ada", AccountStatus.ACTIVE, Set.of("it"), Set.of(),
                    Set.of(course), Set.of(skill), Set.of(), null));
            assertThat(groupNodes.replaceMembers(groupId, Set.of(id))).isTrue();
            assertThat(groupNodes.replaceMembers(groupId, Set.of(id))).isTrue();
            assertThat(groupNodes.replaceMembers(groupId, Set.of(UUID.randomUUID().toString()))).isFalse();
            var student = studentNodes.findById(id).orElseThrow();
            assertThat(student.groups()).hasSize(1);
            assertThat(graph.query("""
                    MATCH (s:Student {studentId: $id})-[:ENROLLED_IN]->(c:Course),
                          (s)-[:HAS_SKILL]->(k:Skill),
                          (s)-[:MEMBER_OF]->(g:ProjectGroup)-[:FOR_COURSE]->(c),
                          (g)-[:NEEDS_SKILL]->(k)
                    RETURN count(*) AS matches
                    """).bind(id).to("id").fetchAs(Long.class).one()).contains(1L);
            studentNodes.save(new StudentNode(id, "Ada", AccountStatus.SUSPENDED, Set.of("it"), Set.of(),
                    student.courses(), Set.of(), Set.of(), student.graphVersion()));
            var updated = studentNodes.findById(id).orElseThrow();
            assertThat(updated.status()).isEqualTo(AccountStatus.SUSPENDED);
            assertThat(updated.skills()).isEmpty();
            assertThat(updated.groups()).singleElement().satisfies(group ->
                    assertThat(group.requiredSkills()).extracting(SkillNode::skillId).containsExactly(skillId));
            studentNodes.deleteById(id);
            assertThat(studentNodes.existsById(id)).isFalse();
        } finally {
            graph.query("""
                    MATCH (n) WHERE (n:Student AND n.studentId = $id) OR (n:Course AND n.courseId = $course)
                        OR (n:Skill AND n.skillId = $skill) OR (n:ProjectGroup AND n.groupId = $group)
                    DETACH DELETE n
                    """).bind(id).to("id").bind(courseId).to("course")
                    .bind(skillId).to("skill").bind(groupId).to("group").run();
        }
    }

    @Test
    void externalIdConstraintsExist() {
        var keys = graph.query("""
                SHOW CONSTRAINTS YIELD type, labelsOrTypes, properties
                WHERE type = 'UNIQUENESS'
                RETURN labelsOrTypes[0] + '.' + properties[0] AS key
                """).fetchAs(String.class).all();
        assertThat(keys).contains("Student.studentId", "Course.courseId", "Skill.skillId", "ProjectGroup.groupId");
    }
}
