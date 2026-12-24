package com.example.unimate.synchronization;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.example.unimate.model.enums.GroupStatus;
import com.example.unimate.model.mongodb.*;
import com.example.unimate.repository.neo4j.ProjectGroupNodeRepository;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.neo4j.core.Neo4jClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

// Rebuild Neo4j nodes and relationships from the current MongoDB documents.
@Component
public class GraphProjector {
    private final MongoTemplate mongo;
    private final Neo4jClient graph;
    private final ProjectGroupNodeRepository groups;

    // Read MongoDB with the template and write graph nodes and memberships through Neo4j.
    public GraphProjector(MongoTemplate mongo, Neo4jClient graph, ProjectGroupNodeRepository groups) {
        this.mongo = mongo;
        this.graph = graph;
        this.groups = groups;
    }

    // Events contain IDs, not snapshots. Even an old event reads the current MongoDB state.
    @Transactional("neo4jTransactionManager")
    public void project(SyncEvent event) {
        String id = event.getAggregateId();
        switch (event.getAggregateType()) {
            case COURSE -> course(id);
            case SKILL -> skill(id);
            case STUDENT -> student(id);
            case PROJECT_GROUP -> group(id);
        }
    }

    // Remove a deleted course or refresh its name, year and source version.
    private void course(String id) {
        Course course = mongo.findById(id, Course.class);
        if (course == null) {
            graph.query("MATCH (c:Course {courseId: $id}) DETACH DELETE c").bind(id).to("id").run();
            return;
        }
        graph.query("""
                MERGE (c:Course {courseId: $id})
                SET c.name = $name, c.academicYear = $year, c.sourceVersion = $version
                """).bindAll(Map.of("id", id, "name", course.getName(),
                "year", course.getAcademicYear(), "version", course.getVersion())).run();
    }

    // Keep the skill ID, name and version in Neo4j. Translations stay in MongoDB.
    private void skill(String id) {
        Skill skill = mongo.findById(id, Skill.class);
        if (skill == null) {
            graph.query("MATCH (k:Skill {skillId: $id}) DETACH DELETE k").bind(id).to("id").run();
            return;
        }
        graph.query("""
                MERGE (k:Skill {skillId: $id})
                SET k.name = $name, k.sourceVersion = $version
                """).bindAll(Map.of("id", id, "name", skill.getName(), "version", skill.getVersion())).run();
    }

    // Only student accounts have profile nodes in the graph.
    private void student(String id) {
        User user = mongo.findById(id, User.class);
        if (!(user instanceof Student student)) {
            graph.query("MATCH (s:Student {studentId: $id}) DETACH DELETE s").bind(id).to("id").run();
            return;
        }
        // Keep MEMBER_OF intact. Only a group event owns that relationship.
        graph.query("""
                MERGE (s:Student {studentId: $id})
                SET s.name = $name, s.status = $status, s.profileComplete = $complete,
                    s.languages = $languages, s.availability = $availability, s.sourceVersion = $version
                WITH s
                OPTIONAL MATCH (s)-[r:ENROLLED_IN|HAS_SKILL]->()
                DELETE r
                """).bindAll(Map.of("id", id, "name", student.getName(), "status", student.getStatus().name(),
                "complete", student.isProfileComplete(), "languages", normalize(student.getLanguages()),
                "availability", normalize(student.getAvailability()), "version", student.getVersion())).run();

        // Rebuild enrollment from the student's current course IDs.
        link(id, student.getCourseIds(), """
                MATCH (s:Student {studentId: $id})
                UNWIND $ids AS courseId
                MATCH (c:Course {courseId: courseId})
                MERGE (s)-[:ENROLLED_IN]->(c)
                RETURN count(c)
                """);
        // Rebuild skill links from the student's current skill IDs.
        link(id, student.getSkillIds(), """
                MATCH (s:Student {studentId: $id})
                UNWIND $ids AS skillId
                MATCH (k:Skill {skillId: skillId})
                MERGE (s)-[:HAS_SKILL]->(k)
                RETURN count(k)
                """);
    }

    // Remove missing or archived teams from the graph, including their relationships.
    private void group(String id) {
        ProjectGroup group = mongo.findById(id, ProjectGroup.class);
        if (group == null || group.getStatus() == GroupStatus.ARCHIVED) {
            graph.query("MATCH (g:ProjectGroup {groupId: $id}) DETACH DELETE g").bind(id).to("id").run();
            return;
        }
        // Refresh team properties and clear old course and skill links before rebuilding.
        graph.query("""
                MERGE (g:ProjectGroup {groupId: $id})
                SET g.name = $name, g.maxMembers = $capacity, g.status = $status, g.sourceVersion = $version
                WITH g
                OPTIONAL MATCH (g)-[r:FOR_COURSE|NEEDS_SKILL]->()
                DELETE r
                """).bindAll(Map.of("id", id, "name", group.getName(), "capacity", group.getMaxMembers(),
                "status", group.getStatus().name(), "version", group.getVersion())).run();

        // Link the team to the one course identified by courseId.
        link(id, Set.of(group.getCourseId()), """
                MATCH (g:ProjectGroup {groupId: $id})
                UNWIND $ids AS courseId
                MATCH (c:Course {courseId: courseId})
                MERGE (g)-[:FOR_COURSE]->(c)
                RETURN count(c)
                """);
        // Link each required skill so the graph can calculate what is missing.
        link(id, group.getRequiredSkillIds(), """
                MATCH (g:ProjectGroup {groupId: $id})
                UNWIND $ids AS skillId
                MATCH (k:Skill {skillId: skillId})
                MERGE (g)-[:NEEDS_SKILL]->(k)
                RETURN count(k)
                """);
        // Replace the roster and roll back if any student node is missing.
        if (!groups.replaceMembers(id, group.getMemberIds())) throw new MissingDependency();
    }

    // Compare the number of links created or matched with the requested IDs.
    private void link(String id, Set<String> ids, String cypher) {
        if (ids.isEmpty()) return;
        long linked = graph.query(cypher).bind(id).to("id").bind(List.copyOf(ids)).to("ids")
                .fetchAs(Long.class).one().orElseThrow();
        // Throwing rolls the entire graph transaction back, including any removed edges.
        if (linked != ids.size()) throw new MissingDependency();
    }

    // Normalize case and spaces so language and time comparisons are consistent.
    private List<String> normalize(Set<String> values) {
        return values.stream().map(value -> value.strip().toLowerCase(Locale.ROOT)).distinct().sorted().toList();
    }

    // Tell the worker to retry after the missing graph nodes are available.
    static class MissingDependency extends RuntimeException {}
}
