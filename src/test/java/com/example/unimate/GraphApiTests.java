package com.example.unimate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.example.unimate.config.GraphConstraints;
import com.example.unimate.model.enums.SyncStatus;
import com.example.unimate.model.mongodb.SyncEvent;
import com.example.unimate.repository.neo4j.ProjectGroupNodeRepository;
import com.example.unimate.service.CatalogueImporter;
import com.example.unimate.synchronization.GraphProjector;
import com.example.unimate.synchronization.SyncWorker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.neo4j.driver.AuthTokens;
import org.neo4j.driver.GraphDatabase;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.neo4j.core.Neo4jClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

// Verify that graph updates and recommendations agree with the MongoDB source.
class GraphApiTests extends ApiTestSupport {
    @Autowired SyncWorker worker;
    @Autowired GraphProjector projector;
    @Autowired Neo4jClient graph;
    @Autowired GraphConstraints constraints;
    @Autowired ProjectGroupNodeRepository groups;
    @Autowired CatalogueImporter importer;

    // Remove only nodes identified by this test database's events.
    @AfterEach
    void cleanGraph() {
        assertThat(mongo.getDb().getName()).isEqualTo(DATABASE);
        var ids = mongo.findDistinct(new Query(), "aggregateId", SyncEvent.class, String.class);
        graph.query("""
                MATCH (n) WHERE (n:Student AND n.studentId IN $ids) OR (n:Course AND n.courseId IN $ids)
                    OR (n:Skill AND n.skillId IN $ids) OR (n:ProjectGroup AND n.groupId IN $ids)
                DETACH DELETE n
                """).bind(ids).to("ids").run();
        mongo.remove(new Query(), SyncEvent.class);
    }

    // Run one batch and check that no events are waiting, claimed or failed.
    private void sync() {
        worker.runBatch();
        assertThat(worker.status().pending()).isZero();
        assertThat(worker.status().processing()).isZero();
        assertThat(worker.status().failed()).isZero();
    }

    // Count nodes or relationships for a specific test ID using Cypher.
    private long count(String cypher, String id) {
        return graph.query(cypher).bind(id).to("id").fetchAs(Long.class).one().orElseThrow();
    }

    // Import a small multilingual catalogue twice to check that existing rows are skipped.
    @Test
    void importOnceAndFindByTranslation(@TempDir Path directory) throws Exception {
        Files.writeString(directory.resolve("courses.jsonl"), """
                {"code":"TEST-123","academicYear":"2026/2027","name":"Archaeology","sourceUrl":"https://example.org/course"}
                """);
        Files.writeString(directory.resolve("skills.jsonl"), """
                {"sourceId":"excavation","name":"Excavation","description":"Dig carefully","classification":"skill",
                 "translations":{"it":{"name":"Scavo","description":"Scavare con cura","aliases":["sterramento"]}}}
                """.replace("\n", ""));

        // Check the second import adds nothing and both initial events completed.
        assertThat(importer.load(directory)).isEqualTo(2);
        assertThat(importer.load(directory)).isZero();
        assertThat(worker.status().pending()).isZero();
        assertThat(worker.status().completed()).isEqualTo(2);
        var course = call(200, "GET", "/courses?name=Archaeology", admin, null).get(0);
        assertThat(course.get("sourceUrl").asString()).isEqualTo("https://example.org/course");
        assertThat(count("MATCH (c:Course {courseId: $id, sourceVersion: 0}) RETURN count(c)",
                course.get("id").asString())).isOne();

        // Search by an Italian alias and description and check language fallback.
        var skill = call(200, "GET", "/skills?language=it&name=STERRAMENTO", admin, null).get(0);
        assertThat(skill.get("name").asString()).isEqualTo("Scavo");
        String id = skill.get("id").asString();
        assertThat(count("MATCH (s:Skill {skillId: $id, sourceVersion: 0}) RETURN count(s)", id)).isOne();
        assertThat(call(200, "GET", "/skills?language=it&name=cura", admin, null)
                .at("/0/description").asString()).isEqualTo("Scavare con cura");
        assertThat(call(200, "GET", "/skills/" + id + "?language=fr", admin, null)
                .get("name").asString()).isEqualTo("Excavation");
        call(400, "GET", "/skills?language=it.name", admin, null);
    }

    // Test rollback, retry and replay when events arrive in the wrong order.
    @Test
    void missingDependenciesRollBackThenRecoverAndReplay() throws Exception {
        String course = course();
        String skill = skill();
        Actor owner = student(course, skill);
        String group = group(owner, course, skill);
        String countGroup = "MATCH (g:ProjectGroup {groupId: $id}) RETURN count(g)";
        // Force the group event to run before any of its dependencies.
        var filter = query(where("aggregateId").is(group));
        mongo.updateFirst(filter, new Update().set("nextAttemptAt", Instant.EPOCH), SyncEvent.class);
        worker.runBatch();
        assertThat(worker.status().failed()).isOne();
        assertThat(worker.status().lastError()).isEqualTo("MissingDependency");
        assertThat(count(countGroup, group)).isZero();
        call(403, "GET", "/admin/sync", owner.token(), null);
        // Retry once the missing nodes exist and verify there is exactly one team node.
        call(200, "GET", "/admin/sync", admin, null);
        call(202, "POST", "/admin/sync/retry", admin, null);
        sync();
        assertThat(count(countGroup, group)).isOne();

        // Simulate a crash after the graph commit and before acknowledgement.
        mongo.updateFirst(filter, new Update().set("status", SyncStatus.PROCESSING)
                .set("nextAttemptAt", Instant.EPOCH), SyncEvent.class);
        sync();
        assertThat(count("MATCH (:Student)-[r:MEMBER_OF]->(:ProjectGroup {groupId: $id}) RETURN count(r)", group)).isOne();

        // Replaying a pre-archive event must respect the current archived state.
        var old = mongo.findOne(filter, SyncEvent.class);
        call(204, "DELETE", "/groups/" + group, owner.token(), null);
        sync();
        projector.project(old);
        assertThat(count(countGroup, group)).isZero();
    }

    // Test a graph outage and then repair a missing node by replaying completed events.
    @Test
    void unavailableGraphRetainsEventsAndReconciliationRestoresMissingNodes() throws Exception {
        String id = course();
        String countCourse = "MATCH (c:Course {courseId: $id}) RETURN count(c)";
        // Point only this worker at an unreachable address. The real graph stays online.
        try (var offline = GraphDatabase.driver("bolt://127.0.0.1:1", AuthTokens.none())) {
            var unavailable = new GraphProjector(mongo, Neo4jClient.create(offline), groups);
            new SyncWorker(mongo, unavailable, constraints).runBatch();
        }
        assertThat(worker.status().failed()).isOne();
        assertThat(count(countCourse, id)).isZero();
        call(200, "GET", "/courses/" + id, admin, null);
        // Measure recovery from the admin retry request until the node is visible.
        long start = System.nanoTime();
        call(202, "POST", "/admin/sync/retry", admin, null);
        sync();
        assertThat(count(countCourse, id)).isOne();
        System.out.println("Retry to verified graph recovery " + (System.nanoTime() - start) / 1_000_000 + " ms");
        call(200, "PATCH", "/admin/courses/" + id, admin, Map.of("name", "Updated course"));
        sync();
        assertThat(count("MATCH (c:Course {courseId: $id, name:'Updated course'}) RETURN count(c)", id)).isOne();
        // Remove the graph copy only, then verify reconciliation rebuilds it from MongoDB.
        graph.query("MATCH (c:Course {courseId: $id}) DELETE c").bind(id).to("id").run();
        call(202, "POST", "/admin/sync/reconcile", admin, null);
        sync();
        assertThat(count(countCourse, id)).isOne();
        // Deleting the source should remove the node on the next batch.
        call(204, "DELETE", "/admin/courses/" + id, admin, null);
        sync();
        assertThat(count(countCourse, id)).isZero();
    }

    // Check that students cannot run admin operations and anonymous callers cannot get matches.
    @Test
    void studentCannotReplaySyncOrChangeCatalogues() throws Exception {
        Actor actor = register();
        call(403, "POST", "/admin/sync/retry", actor.token(), null);
        call(403, "POST", "/admin/sync/reconcile", actor.token(), null);
        call(403, "POST", "/admin/skills", actor.token(), Map.of("name", "Art", "sourceId", "art"));
        call(401, "GET", "/admin/sync", null, null);
        call(401, "GET", "/recommendations/groups", null, null);
    }

    // Replacing a student's skills must preserve the separate team membership.
    @Test
    void profileChangesReplaceEdgesAndPreserveMembership() throws Exception {
        String course = course();
        String skill = skill();
        String other = skill();
        Actor owner = student(course, skill);
        group(owner, course, skill);
        sync();
        // Replay the original event after editing the profile to check that old skills stay removed.
        var original = mongo.findOne(query(where("aggregateId").is(owner.id())), SyncEvent.class);
        call(200, "PATCH", "/me", owner.token(), Map.of("skillIds", List.of(other)));
        sync();
        projector.project(original);
        assertThat(count("MATCH (s:Student {studentId: $id})-[r:HAS_SKILL]->() RETURN count(r)", owner.id())).isOne();
        assertThat(count("MATCH (:Student)-[r:HAS_SKILL]->(:Skill {skillId: $id}) RETURN count(r)", skill)).isZero();
        assertThat(count("MATCH (s:Student {studentId: $id})-[r:MEMBER_OF]->() RETURN count(r)", owner.id())).isOne();
    }

    // Change the matching attributes while keeping the student's enrollment.
    private void profile(Actor actor, List<String> skills, List<String> languages, List<String> slots) throws Exception {
        call(200, "PATCH", "/me", actor.token(), Map.of(
                "skillIds", skills, "languages", languages, "availability", slots));
    }

    // Compare student rankings, team rankings and the team's skill coverage.
    @Test
    void matchesInBothDirectionsAndReportsCoverage() throws Exception {
        String course = course();
        String java = skill();
        String spring = skill();
        String mongodb = skill();
        String neo4j = skill();
        call(200, "PATCH", "/admin/skills/" + spring, admin, Map.of("name", "Spring Boot"));
        call(200, "PATCH", "/admin/skills/" + mongodb, admin, Map.of("name", "MongoDB"));
        call(200, "PATCH", "/admin/skills/" + neo4j, admin, Map.of("name", "Neo4j"));
        // Give the candidates both missing skills, one missing skill or neither.
        Actor owner = student(course, java);
        Actor both = student(course, mongodb);
        Actor one = student(course, neo4j);
        Actor neither = student(course, java);
        student(course(), mongodb);
        profile(owner, List.of(java, spring), List.of("English"), List.of("Monday"));
        profile(both, List.of(mongodb, neo4j), List.of("ENGLISH"), List.of("monday"));
        String group = group(owner, course, java);
        String path = "/groups/" + group;
        String candidates = path + "/recommendations/students";
        String gaps = path + "/skill-gaps";
        call(200, "PATCH", path, owner.token(), Map.of("requiredSkillIds", List.of(java, spring, mongodb, neo4j)));
        call(503, "GET", gaps, owner.token(), null);
        sync();

        var ranked = call(200, "GET", candidates, owner.token(), null);
        // The candidate covering both gaps scores 100. Covering one of the two scores 50.
        assertThat(ranked.size()).isEqualTo(2);
        assertThat(ranked.get(0).get("studentId").asString()).isEqualTo(both.id());
        assertThat(ranked.get(0).get("score").asDouble()).isEqualTo(100);
        assertThat(ranked.get(0).get("matchedSkills").size()).isEqualTo(2);
        assertThat(ranked.get(0).get("sharedLanguages").asInt()).isOne();
        assertThat(ranked.get(0).get("sharedTimeSlots").asInt()).isOne();
        assertThat(ranked.get(1).get("studentId").asString()).isEqualTo(one.id());
        assertThat(ranked.get(1).get("score").asDouble()).isEqualTo(50);
        assertThat(call(200, "GET", candidates + "?size=1&page=1", owner.token(), null).get(0))
                .isEqualTo(ranked.get(1));
        var recommendations = call(200, "GET", "/recommendations/groups", both.token(), null);
        assertThat(recommendations.get(0).get("groupId").asString()).isEqualTo(group);
        assertThat(recommendations.get(0).get("score").asDouble()).isEqualTo(100);
        assertThat(call(200, "GET", "/recommendations/groups", neither.token(), null).size()).isZero();

        var coverage = call(200, "GET", gaps, owner.token(), null);
        // The team currently covers two of four requirements, regardless of candidate scores.
        assertThat(coverage.get("skills").size()).isEqualTo(4);
        assertThat(coverage.get("coveredCount").asInt()).isEqualTo(2);
        assertThat(coverage.get("missingCount").asInt()).isEqualTo(2);
        assertThat(coverage.get("coveragePercentage").asDouble()).isEqualTo(50);
        call(403, "GET", gaps, both.token(), null);
        call(403, "GET", candidates, both.token(), null);
        call(403, "GET", "/recommendations/groups", admin, null);

        // Accept the strongest candidate to fill the team and cover both gaps.
        String invitation = invite(group, owner, both);
        call(200, "POST", invitation + "/accept", both.token(), null);
        // Neo4j still shows the free seat. MongoDB must rule it out immediately.
        assertThat(call(200, "GET", "/recommendations/groups", one.token(), null).size()).isZero();
        assertThat(call(200, "GET", candidates, owner.token(), null).size()).isZero();
        call(503, "GET", gaps, owner.token(), null);
        sync();
        assertThat(call(200, "GET", gaps, owner.token(), null).get("coveragePercentage").asDouble()).isEqualTo(100);
        assertThat(call(200, "GET", "/recommendations/groups", one.token(), null).size()).isZero();
    }

    // With every skill covered, rank by shared languages, time slots and finally stable IDs.
    @Test
    void allCoveredUsesLanguageThenTimeThenStableId() throws Exception {
        String course = course();
        String skill = skill();
        Actor owner = student(course, skill);
        Actor first = student(course, skill);
        Actor second = student(course, skill);
        Actor tied = student(course, skill);
        Actor last = student(course, skill);
        profile(owner, List.of(skill), List.of("English", "Italian"), List.of("Monday", "Friday"));
        profile(first, List.of(skill), List.of("English", "Italian"), List.of());
        profile(second, List.of(skill), List.of("English"), List.of("Monday", "Friday"));
        profile(tied, List.of(skill), List.of("Italian"), List.of("Monday", "Friday"));
        String id = group(owner, course, skill);
        sync();
        var ranked = call(200, "GET", "/groups/" + id + "/recommendations/students", owner.token(), null);
        // No gap means the score is null. A higher language count beats more shared time.
        assertThat(ranked.size()).isEqualTo(4);
        assertThat(ranked.get(0).get("score").isNull()).isTrue();
        assertThat(ranked.get(0).get("studentId").asString()).isEqualTo(first.id());
        assertThat(ranked.get(1).get("studentId").asString()).isLessThan(ranked.get(2).get("studentId").asString());
        assertThat(ranked.get(3).get("studentId").asString()).isEqualTo(last.id());
        var teams = call(200, "GET", "/recommendations/groups", first.token(), null);
        assertThat(teams.get(0).get("score").isNull()).isTrue();
        assertThat(teams.get(0).get("missingSkills").size()).isZero();
    }

    // Compare matches before and after the graph catches up with account and team changes.
    @Test
    void suspensionAndMembershipBlockResultsBeforeAndAfterSync() throws Exception {
        String course = course();
        String skill = skill();
        Actor owner = student(course, skill);
        Actor candidate = student(course, skill);
        String id = group(owner, course, skill);
        String path = "/groups/" + id + "/recommendations/students";
        String status = "/admin/students/" + candidate.id() + "/status";
        sync();
        assertThat(call(200, "GET", path, owner.token(), null).size()).isOne();
        // Suspension should hide the candidate immediately, even before synchronization.
        call(200, "PATCH", status, admin, Map.of("status", "SUSPENDED"));
        assertThat(call(200, "GET", path, owner.token(), null).size()).isZero();
        call(403, "GET", "/recommendations/groups", candidate.token(), null);
        sync();
        assertThat(call(200, "GET", path, owner.token(), null).size()).isZero();
        call(200, "PATCH", status, admin, Map.of("status", "ACTIVE"));
        sync();
        assertThat(call(200, "GET", path, owner.token(), null).size()).isOne();
        // Joining another team for the course blocks recommendations in both directions.
        String other = group(candidate, course, skill);
        assertThat(call(200, "GET", path, owner.token(), null).size()).isZero();
        assertThat(call(200, "GET", "/recommendations/groups", candidate.token(), null).size()).isZero();
        sync();
        assertThat(call(200, "GET", path, owner.token(), null).size()).isZero();
        call(204, "DELETE", "/groups/" + other, candidate.token(), null);
        call(200, "POST", "/groups/" + id + "/close", owner.token(), null);
        sync();
        assertThat(call(200, "GET", "/recommendations/groups", candidate.token(), null).size()).isZero();
    }
}
