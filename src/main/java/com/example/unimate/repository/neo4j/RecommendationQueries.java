package com.example.unimate.repository.neo4j;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.neo4j.driver.Record;
import org.neo4j.driver.Value;
import org.springframework.data.domain.Pageable;
import org.springframework.data.neo4j.core.Neo4jClient;
import org.springframework.stereotype.Repository;

// Use course, membership and skill relationships to rank matches and measure coverage.
@Repository
public class RecommendationQueries {
    private final Neo4jClient graph;

    // Use Neo4jClient to bind query parameters and read ranked rows.
    public RecommendationQueries(Neo4jClient graph) {
        this.graph = graph;
    }

    // Q1 starts at a group. Q2 starts at the student. The rest of the ranking is identical.
    private static final String STUDENTS = """
            MATCH (g:ProjectGroup {groupId: $id})-[:FOR_COURSE]->(c:Course)<-[:ENROLLED_IN]-(s:Student)
            """;

    // Start from the student's enrollments to find teams in the same courses.
    private static final String GROUPS = """
            MATCH (s:Student {studentId: $id})-[:ENROLLED_IN]->(c:Course)<-[:FOR_COURSE]-(g:ProjectGroup)
            """;

    // Exclude full teams and students already placed in this course.
    // Missing = requirements no member covers. Matched = missing skills the candidate has.
    // When skills are missing, the candidate must cover at least one of them.
    private static final String RANK = """
            WHERE g.status = 'OPEN' AND s.status = 'ACTIVE' AND s.profileComplete
              AND NOT EXISTS { MATCH (s)-[:MEMBER_OF]->(:ProjectGroup)-[:FOR_COURSE]->(c) }
            MATCH (m:Student)-[:MEMBER_OF]->(g)
            WITH s, g, collect(DISTINCT m) AS members
            WHERE size(members) < g.maxMembers
            MATCH (g)-[:NEEDS_SKILL]->(k:Skill)
            WITH s, g, members, collect(DISTINCT k) AS required
            WITH s, g, members, [k IN required WHERE NOT EXISTS {
                MATCH (g)<-[:MEMBER_OF]-(:Student)-[:HAS_SKILL]->(k)
            }] AS missing
            WITH s, g, members, missing, [k IN missing WHERE EXISTS {
                MATCH (s)-[:HAS_SKILL]->(k)
            }] AS matched
            WHERE size(missing) = 0 OR size(matched) > 0
            RETURN s.studentId AS studentId, s.sourceVersion AS studentVersion,
                   g.groupId AS groupId, g.sourceVersion AS groupVersion,
                   [m IN members | [m.studentId, m.sourceVersion]] AS members,
                   [k IN missing | k.skillId] AS missing, [k IN matched | k.skillId] AS matched,
                   CASE WHEN size(missing) > 0 THEN 100.0 * size(matched) / size(missing) END AS score,
                   size([l IN s.languages WHERE any(m IN members WHERE l IN m.languages)]) AS languages,
                   size([t IN s.availability WHERE any(m IN members WHERE t IN m.availability)]) AS slots
            ORDER BY coalesce(score, -1) DESC, languages DESC, slots DESC, studentId, groupId
            SKIP $offset LIMIT $limit
            """;

    // Q3. A required skill is covered if any current member has it.
    private static final String SKILL_GAPS = """
            MATCH (m:Student)-[:MEMBER_OF]->(g:ProjectGroup {groupId: $id})
            WITH g, collect(DISTINCT m) AS members
            MATCH (g)-[:NEEDS_SKILL]->(k:Skill)
            WITH DISTINCT g, members, k
            ORDER BY k.skillId
            RETURN g.sourceVersion AS groupVersion,
                   [m IN members | [m.studentId, m.sourceVersion]] AS members,
                   collect({id: k.skillId, covered: EXISTS {
                       MATCH (g)<-[:MEMBER_OF]-(:Student)-[:HAS_SKILL]->(k)
                   }}) AS skills
            """;

    // Keep each member's source version so MongoDB can detect stale matches.
    public record Member(String id, long version) {}

    // Capture the team version and roster used in the calculation.
    public record Team(long version, List<Member> members) {}

    // Missing skills belong to the team's gap. Matched skills are the part this student covers.
    public record Match(String studentId, long studentVersion, String groupId, Team team,
                        List<String> missing, List<String> matched, Double score, int languages, int slots) {}

    // Report one yes or no answer per required skill.
    public record Coverage(String id, boolean covered) {}

    // Pair coverage results with the team that produced them.
    public record Gap(Team team, List<Coverage> skills) {}

    // Q1. Find students for one team using its course as the connection.
    public Collection<Match> students(String groupId, Pageable page) {
        return rank(STUDENTS, groupId, page);
    }

    // Q2. Find teams for one student using their enrolled courses.
    public Collection<Match> groups(String studentId, Pageable page) {
        return rank(GROUPS, studentId, page);
    }

    // Score the percentage of missing skills the student covers. With no gap, the score is null.
    private Collection<Match> rank(String start, String id, Pageable page) {
        // Shared languages and time slots break ties. IDs keep the page order stable.
        return graph.query(start + RANK).bind(id).to("id").bind(page.getOffset()).to("offset")
                .bind(page.getPageSize()).to("limit").fetchAs(Match.class)
                .mappedBy((types, row) -> new Match(
                        row.get("studentId").asString(), row.get("studentVersion").asLong(-1),
                        row.get("groupId").asString(), team(row),
                        row.get("missing").asList(Value::asString), row.get("matched").asList(Value::asString),
                        row.get("score").isNull() ? null : row.get("score").asDouble(),
                        row.get("languages").asInt(), row.get("slots").asInt())).all();
    }

    // Read each required skill once and return an empty result if no team data matches.
    public Optional<Gap> skillGaps(String groupId) {
        return graph.query(SKILL_GAPS).bind(groupId).to("id").fetchAs(Gap.class)
                .mappedBy((types, row) -> new Gap(team(row), row.get("skills").asList(skill ->
                        new Coverage(skill.get("id").asString(), skill.get("covered").asBoolean())))).one();
    }

    // Use -1 for a missing source version so it cannot pass a current-version check.
    private Team team(Record row) {
        return new Team(row.get("groupVersion").asLong(-1), row.get("members").asList(member ->
                new Member(member.get(0).asString(), member.get(1).asLong(-1))));
    }
}
