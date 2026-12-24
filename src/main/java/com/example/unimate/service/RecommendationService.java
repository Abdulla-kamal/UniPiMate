package com.example.unimate.service;

import java.util.*;

import com.example.unimate.config.GraphConstraints;
import com.example.unimate.dto.Recommendations.*;
import com.example.unimate.model.enums.AccountStatus;
import com.example.unimate.model.enums.GroupStatus;
import com.example.unimate.model.mongodb.*;
import com.example.unimate.repository.neo4j.RecommendationQueries;
import com.example.unimate.repository.neo4j.RecommendationQueries.*;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;
import static org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE;

// Rank matches in Neo4j and check them against the current MongoDB records.
@Service
public class RecommendationService {
    private final GroupService groups;
    private final StudentService students;
    private final RecommendationQueries graph;
    private final MongoTemplate mongo;
    private final GraphConstraints constraints;

    // Use the graph for ranking and MongoDB for current profiles and memberships.
    public RecommendationService(GroupService groups, StudentService students, RecommendationQueries graph,
                                 MongoTemplate mongo, GraphConstraints constraints) {
        this.groups = groups;
        this.students = students;
        this.graph = graph;
        this.mongo = mongo;
        this.constraints = constraints;
    }

    // Recommend candidates to the owner only while the team can recruit.
    public List<Recommendation> students(String groupId, String ownerId, Pageable page) {
        var group = groups.ownedGroup(groupId, ownerId);
        if (!recruiting(group)) return List.of();
        requireGraph();
        return validate(graph.students(groupId, page));
    }

    // Recommend teams only after the student completes their profile.
    public List<Recommendation> groups(String studentId, Pageable page) {
        if (!students.student(studentId).isProfileComplete()) return List.of();
        requireGraph();
        return validate(graph.groups(studentId, page));
    }

    // Validate a whole page with batched MongoDB reads, preserving the Cypher ranking.
    private List<Recommendation> validate(Collection<Match> matches) {
        if (matches.isEmpty()) return List.of();
        // Collect distinct IDs first to avoid one database call per match.
        Set<String> candidateIds = new HashSet<>();
        Set<String> memberIds = new HashSet<>();
        Set<String> groupIds = new HashSet<>();
        Set<String> skillIds = new HashSet<>();
        for (Match match : matches) {
            candidateIds.add(match.studentId());
            groupIds.add(match.groupId());
            skillIds.addAll(match.missing());
            for (Member member : match.team().members()) memberIds.add(member.id());
        }
        // Fetch candidates and existing members together, then load teams and missing skills.
        memberIds.addAll(candidateIds);
        var people = load(memberIds, Student.class);
        var teams = load(groupIds, ProjectGroup.class);
        var skills = load(skillIds, Skill.class);
        var occupied = memberships(candidateIds);
        List<Recommendation> result = new ArrayList<>();
        for (Match match : matches) {
            var student = people.get(match.studentId());
            var group = teams.get(match.groupId());
            // Skip stale teams, ineligible users and students already placed in this course.
            if (!recruiting(group) || !currentTeam(group, match.team(), people)) continue;
            if (!eligible(people.get(group.getOwnerId()), group.getCourseId())) continue;
            if (!eligible(student, group.getCourseId()) || student.getVersion() != match.studentVersion()) continue;
            if (occupied.contains(new Membership(student.getId(), group.getCourseId()))) continue;
            if (!skills.keySet().containsAll(match.missing())) continue;
            // Explain the skill match or the tie-breakers when the team has no gap.
            String explanation = match.missing().isEmpty()
                    ? "All required skills are covered. Ranked by shared languages and availability."
                    : "Covers " + match.matched().size() + " of " + match.missing().size() + " missing skills.";
            result.add(new Recommendation(student.getId(), student.getName(), group.getId(), group.getName(),
                    group.getCourseId(), match.score(), describe(match.missing(), skills),
                    describe(match.matched(), skills), match.languages(), match.slots(), explanation));
        }
        return result;
    }

    // Only an open team with a spare seat can recruit.
    private boolean recruiting(ProjectGroup group) {
        return group != null && group.getStatus() == GroupStatus.OPEN && !group.isFull();
    }

    // Check the latest account, profile and enrollment before returning a match.
    private boolean eligible(Student student, String courseId) {
        return student != null && student.getStatus() == AccountStatus.ACTIVE
                && student.isProfileComplete() && student.getCourseIds().contains(courseId);
    }

    // A membership blocks a second team only within the same course.
    private record Membership(String studentId, String courseId) {}

    // Collect occupied student-course pairs, including teams that are closed.
    private Set<Membership> memberships(Set<String> ids) {
        var filter = where("memberIds").in(ids).and("status").ne(GroupStatus.ARCHIVED);
        Set<Membership> occupied = new HashSet<>();
        for (var group : mongo.find(query(filter), ProjectGroup.class)) {
            for (String id : group.getMemberIds()) {
                if (ids.contains(id)) occupied.add(new Membership(id, group.getCourseId()));
            }
        }
        return occupied;
    }

    // Compare the team version, member count and every member's ID and version.
    private boolean currentTeam(ProjectGroup group, Team team, Map<String, Student> people) {
        if (group.getVersion() != team.version() || group.getMemberIds().size() != team.members().size()) {
            return false;
        }
        for (Member member : team.members()) {
            Student student = people.get(member.id());
            if (!group.getMemberIds().contains(member.id()) || student == null
                    || student.getVersion() != member.version()) return false;
        }
        return true;
    }

    // Replace skill IDs with names and use IDs to break alphabetical ties.
    private List<SkillInfo> describe(List<String> ids, Map<String, Skill> skills) {
        return ids.stream().map(skills::get).sorted(Comparator.comparing(Skill::getName).thenComparing(Skill::getId))
                .map(skill -> new SkillInfo(skill.getId(), skill.getName())).toList();
    }

    // Measure how many required skills at least one current member has.
    public SkillGap skillGaps(String id, String ownerId) {
        groups.ownedGroup(id, ownerId);
        requireGraph();
        Gap gap = graph.skillGaps(id).orElseThrow(this::syncPending);
        // Check ownership again and reject stale graph results before reporting coverage.
        var group = groups.ownedGroup(id, ownerId);
        var members = load(group.getMemberIds(), Student.class);
        var skills = load(group.getRequiredSkillIds(), Skill.class);
        if (!currentTeam(group, gap.team(), members) || gap.skills().size() != group.getRequiredSkillIds().size()) {
            throw syncPending();
        }
        List<RequiredSkill> required = new ArrayList<>();
        int covered = 0;
        // Count each required skill once, even if several members have it.
        for (Coverage item : gap.skills()) {
            Skill skill = skills.get(item.id());
            if (skill == null) throw syncPending();
            required.add(new RequiredSkill(skill.getId(), skill.getName(), item.covered()));
            if (item.covered()) covered++;
        }
        required.sort(Comparator.comparing(RequiredSkill::name));
        return new SkillGap(id, required, covered, required.size() - covered, 100.0 * covered / required.size());
    }

    // Fetch a set of documents in one query and index them by ID for quick lookup.
    private <T extends BaseDocument> Map<String, T> load(Set<String> ids, Class<T> type) {
        Map<String, T> documents = new HashMap<>();
        if (ids.isEmpty()) return documents;
        var documentsById = query(where("_id").in(ids));
        // Only the ID and name are needed to display each skill.
        if (type == Skill.class) documentsById.fields().include("name");
        for (T document : mongo.find(documentsById, type)) {
            documents.put(document.getId(), document);
        }
        return documents;
    }

    // Wait for the graph constraints before running matching queries.
    private void requireGraph() {
        if (!constraints.isInitialized()) throw new ResponseStatusException(SERVICE_UNAVAILABLE, "Graph unavailable");
    }

    // Signal a temporary mismatch so the client can retry the read later.
    private ResponseStatusException syncPending() {
        return new ResponseStatusException(SERVICE_UNAVAILABLE, "Group data is still synchronizing. Try again shortly.");
    }
}
