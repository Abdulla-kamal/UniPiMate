package com.example.unimate.repository.mongodb;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import com.example.unimate.dto.Analytics.*;
import com.example.unimate.dto.Invitations.Direction;
import com.example.unimate.model.enums.InvitationType;
import com.example.unimate.model.mongodb.Student;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Repository;

import static com.mongodb.client.model.Aggregates.*;
import static com.mongodb.client.model.Filters.*;
import static com.mongodb.client.model.Sorts.*;
import static org.bson.Document.parse;

@Repository
public class AnalyticsQueries {
    private final MongoTemplate mongo;

    public AnalyticsQueries(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    private List<Document> run(String collection, Bson... stages) {
        return mongo.getCollection(collection).aggregate(List.of(stages)).into(new ArrayList<>());
    }

    // A1. Count users and teams separately so multiple members cannot multiply seat counts.
    public StudentCounts students(String courseId) {
        Document scope = new Document("role", "STUDENT");
        if (courseId != null) scope.append("courseIds", courseId);
        var rows = run("users", match(scope), parse("""
                { $group: { _id: null, registered: { $sum: 1 },
                    active: { $sum: { $cond: [ { $eq: ["$status", "ACTIVE"] }, 1, 0 ] } },
                    suspended: { $sum: { $cond: [ { $eq: ["$status", "SUSPENDED"] }, 1, 0 ] } }
                }}
                """));
        if (rows.isEmpty()) return new StudentCounts(0, 0, 0);
        var row = rows.getFirst();
        return new StudentCounts(number(row, "registered"), number(row, "active"), number(row, "suspended"));
    }

    private static final Bson SEATS = parse("""
            { $set: { free: { $cond: [
                { $eq: ["$status", "OPEN"] },
                { $subtract: ["$maxMembers", { $size: "$memberIds" }] }, 0
            ] } } }
            """);

    public GroupCounts groups(String courseId) {
        Document scope = new Document("status", new Document("$in", List.of("OPEN", "CLOSED")));
        if (courseId != null) scope.append("courseId", courseId);
        var rows = run("projectGroups", match(scope), SEATS, parse("""
                { $group: { _id: null,
                    open: { $sum: { $cond: [ { $eq: ["$status", "OPEN"] }, 1, 0 ] } },
                    closed: { $sum: { $cond: [ { $eq: ["$status", "CLOSED"] }, 1, 0 ] } },
                    seats: { $sum: "$free" }
                }}
                """));
        if (rows.isEmpty()) return new GroupCounts(0, 0, 0);
        var row = rows.getFirst();
        return new GroupCounts(number(row, "open"), number(row, "closed"), number(row, "seats"));
    }

    // A2. Profile skillIds are sets. Unwind once per student, never once per course.
    public List<Supply> supply(String courseId, int top) {
        Document scope = new Document("role", "STUDENT").append("status", "ACTIVE")
                .append("languages.0", new Document("$exists", true));
        if (courseId == null) scope.append("courseIds.0", new Document("$exists", true));
        else scope.append("courseIds", courseId);
        return run("users", match(scope), unwind("$skillIds"), sortByCount("$skillIds"),
                sort(orderBy(descending("count"), ascending("_id"))), limit(top),
                lookup("skills", "_id", "_id", "skill"), unwind("$skill"))
                .stream().map(row -> new Supply(row.getString("_id"), skillName(row), number(row, "count"))).toList();
    }

    // A3. Each non-archived team contributes once per required skill.
    public List<Demand> demand(String courseId, int top) {
        Document scope = new Document("status", new Document("$ne", "ARCHIVED"));
        if (courseId != null) scope.append("courseId", courseId);
        return run("projectGroups", match(scope), SEATS, unwind("$requiredSkillIds"), parse("""
                { $group: { _id: "$requiredSkillIds", groups: { $sum: 1 }, seats: { $sum: "$free" } } }
                """), sort(orderBy(descending("groups"), ascending("_id"))), limit(top),
                lookup("skills", "_id", "_id", "skill"), unwind("$skill"))
                .stream().map(row -> new Demand(row.getString("_id"), skillName(row),
                        number(row, "groups"), number(row, "seats"))).toList();
    }

    // A4. Periods are based on creation time. No private student IDs are returned.
    public List<Outcomes> outcomes(String studentId, String groupId, InvitationFilter filter) {
        List<Bson> conditions = new ArrayList<>();
        if (studentId != null) conditions.add(or(eq("senderId", studentId), eq("recipientId", studentId)));
        if (groupId != null) conditions.add(eq("groupId", groupId));
        if (filter.type() != null) conditions.add(eq("type", filter.type().name()));
        if (filter.status() != null) conditions.add(eq("status", filter.status().name()));
        if (filter.from() != null) conditions.add(gte("createdAt", Date.from(filter.from())));
        if (filter.to() != null) conditions.add(lt("createdAt", Date.from(filter.to())));

        var key = new Document("type", "$type");
        if (studentId != null) {
            var sent = new Document("$eq", List.of("$senderId", studentId));
            key.append("direction", new Document("$cond", List.of(sent, "SENT", "RECEIVED")));
        }
        var counts = parse("""
                { total: { $sum: 1 },
                  accepted: { $sum: { $cond: [ { $eq: ["$status","ACCEPTED"] }, 1, 0 ] } },
                  rejected: { $sum: { $cond: [ { $eq: ["$status","REJECTED"] }, 1, 0 ] } },
                  pending: { $sum: { $cond: [ { $eq: ["$status","PENDING"] }, 1, 0 ] } },
                  cancelled: { $sum: { $cond: [ { $eq: ["$status","CANCELLED"] }, 1, 0 ] } } }
                """);
        var rows = run("invitations", match(conditions.isEmpty() ? new Document() : and(conditions)),
                new Document("$group", counts.append("_id", key)), sort(ascending("_id.type", "_id.direction")));
        return rows.stream().map(this::outcome).toList();
    }

    private Outcomes outcome(Document row) {
        Document key = row.get("_id", Document.class);
        Direction direction = key.containsKey("direction") ? Direction.valueOf(key.getString("direction")) : null;
        long accepted = number(row, "accepted");
        long rejected = number(row, "rejected");
        Double rate = accepted + rejected == 0 ? null : (double) accepted / (accepted + rejected);
        return new Outcomes(InvitationType.valueOf(key.getString("type")), direction, number(row, "total"),
                number(row, "pending"), accepted, rejected, number(row, "cancelled"), rate);
    }

    // A5. Keep courses without teams. Membership in a closed group also blocks a second team.
    public List<Opportunity> opportunities(Student student) {
        var member = new Document("$in", List.of(student.getId(), "$teams.memberIds"));
        var groupId = new Document("$cond", List.of(member, "$teams._id", ""));
        var stages = run("courses", match(in("_id", student.getCourseIds())),
                lookup("projectGroups", "_id", "courseId", "teams"),
                parse("{ $unwind: { path: '$teams', preserveNullAndEmptyArrays: true } }"),
                parse("""
                        { $set: { 'teams.memberIds': { $cond: [
                            { $in: ['$teams.status', ['OPEN','CLOSED']] }, '$teams.memberIds', []
                        ] } } }
                        """),
                new Document("$set", new Document("membership", groupId)),
                parse("""
                        { $group: { _id: '$_id', name: { $first: '$name' }, groupId: { $max: '$membership' },
                            seats: { $sum: { $cond: [ { $eq: ['$teams.status','OPEN'] },
                                { $subtract: ['$teams.maxMembers', { $size: '$teams.memberIds' }] }, 0
                            ] } }
                        }}
                        """), sort(ascending("name", "_id")));
        List<Opportunity> result = new ArrayList<>();
        for (Document row : stages) {
            String id = row.getString("groupId");
            long seats = id.isEmpty() && student.isProfileComplete() ? number(row, "seats") : 0;
            result.add(new Opportunity(row.getString("_id"), row.getString("name"), id.isEmpty() ? null : id, seats));
        }
        return result;
    }

    private String skillName(Document row) {
        return row.get("skill", Document.class).getString("name");
    }

    private long number(Document row, String field) {
        return row.get(field, Number.class).longValue();
    }
}
