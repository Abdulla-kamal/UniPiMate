package com.example.unimate;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// Exercise account, catalogue and team rules through the real HTTP endpoints.
class CoreApiTests extends ApiTestSupport {
    // Check registration, duplicate accounts and the difference between HTTP 401 and 403.
    @Test
    void registrationAndAccessControl() throws Exception {
        String email = "student@example.org";
        call(400, "POST", "/auth/register", null,
                Map.of("name", "Student", "email", email, "password", PASSWORD, "role", "ADMIN"));
        var input = Map.of("name", "Student", "email", email, "password", PASSWORD);
        var account = call(201, "POST", "/auth/register", null, input);
        assertThat(account.get("profileComplete").asBoolean()).isFalse();
        call(409, "POST", "/auth/register", null, input);
        call(401, "POST", "/auth/login", null, Map.of("email", email, "password", UUID.randomUUID().toString()));
        // Compare missing or invalid tokens with valid tokens for the wrong role.
        call(401, "GET", "/me", null, null);
        call(401, "GET", "/me", "invalid", null);
        call(403, "GET", "/me", admin, null);
        call(403, "GET", "/admin/students", login(email), null);
        assertThat(users.findByEmail(email).orElseThrow().getPasswordHash().startsWith("$2")).isTrue();
    }

    // Verify classmate privacy, protected catalogue references and account suspension.
    @Test
    void profilesDiscoveryAndModeration() throws Exception {
        String course = course();
        String skill = skill();
        Actor one = student(course, skill);
        Actor two = student(course, skill);
        var results = call(200, "GET", "/students?courseId=" + course + "&skillId=" + skill, one.token(), null);
        assertThat(results.size()).isEqualTo(1);
        assertThat(results.get(0).get("id").asString()).isEqualTo(two.id());
        assertThat(results.get(0).has("email")).isFalse();
        call(403, "GET", "/students?courseId=another", one.token(), null);
        call(404, "PATCH", "/me", one.token(), Map.of("courseIds", List.of("unknown")));
        // Neither catalogue entry can be deleted while student profiles reference it.
        call(409, "DELETE", "/admin/courses/" + course, admin, null);
        call(409, "DELETE", "/admin/skills/" + skill, admin, null);
        String status = "/admin/students/" + two.id() + "/status";
        String person = "/admin/students/" + two.id();
        assertThat(call(200, "GET", person, admin, null).get("id").asString()).isEqualTo(two.id());
        call(403, "GET", person, one.token(), null);
        // Check access with the same student account before and after reactivation.
        call(200, "PATCH", status, admin, Map.of("status", "SUSPENDED"));
        call(403, "GET", "/me", two.token(), null);
        assertThat(call(200, "GET", "/students", one.token(), null).size()).isZero();
        call(200, "PATCH", status, admin, Map.of("status", "ACTIVE"));
        call(200, "GET", "/me", two.token(), null);
        call(200, "GET", "/admin/students?size=2", admin, null);
    }

    // Edit and search unused catalogue records, then verify deletion with a second read.
    @Test
    void catalogueCrud() throws Exception {
        String course = course();
        String skill = skill();
        call(200, "PATCH", "/admin/courses/" + course, admin, Map.of("name", "Systems"));
        call(200, "PATCH", "/admin/skills/" + skill, admin, Map.of("name", "Spring"));
        call(200, "GET", "/courses?name=Systems", admin, null);
        call(200, "GET", "/skills?name=Spring", admin, null);
        call(200, "GET", "/skills/" + skill, admin, null);
        call(204, "DELETE", "/admin/courses/" + course, admin, null);
        call(204, "DELETE", "/admin/skills/" + skill, admin, null);
        call(404, "GET", "/courses/" + course, admin, null);
        call(404, "GET", "/skills/" + skill, admin, null);
    }

    // Check who can manage a team and when its members can join another one.
    @Test
    void groupOwnershipAndMembershipRules() throws Exception {
        String course = course();
        String skill = skill();
        Actor owner = student(course, skill);
        Actor other = student(course, skill);
        String id = group(owner, course, skill);
        String path = "/groups/" + id;
        var create = Map.of("name", "Other", "courseId", course, "maxMembers", 2,
                "requiredSkillIds", List.of(skill));
        // Reject duplicate membership, an incomplete founder and an empty skill list.
        call(409, "POST", "/groups", owner.token(), create);
        call(409, "POST", "/groups", register().token(), create);
        call(400, "POST", "/groups", other.token(), Map.of("name", "Other", "courseId", course,
                "maxMembers", 2, "requiredSkillIds", List.of()));
        // Compare owner permissions with those of another student in the same course.
        call(403, "PATCH", path, other.token(), Map.of("name", "Changed"));
        call(200, "PATCH", path, owner.token(), Map.of("name", "Changed"));
        call(409, "DELETE", path + "/members/" + owner.id(), owner.token(), null);
        call(409, "PATCH", "/me", owner.token(), Map.of("courseIds", List.of()));
        call(200, "GET", "/groups?courseId=" + course, other.token(), null);
        call(200, "GET", "/me/groups", owner.token(), null);
        // Admin closure keeps the membership. Owner archival releases it.
        call(200, "GET", "/admin/groups", admin, null);
        call(200, "POST", "/admin" + path + "/close", admin, null);
        call(409, "POST", "/groups", owner.token(), create);
        call(403, "DELETE", path, other.token(), null);
        call(204, "DELETE", path, owner.token(), null);
        call(404, "GET", path, owner.token(), null);
        call(201, "POST", "/groups", owner.token(), create);
    }

    // Test both directions of an invitation and keep history private after archiving.
    @Test
    void decisionsMembershipAndPrivateHistory() throws Exception {
        String course = course();
        String skill = skill();
        Actor owner = student(course, skill);
        Actor other = student(course, skill);
        Actor candidate = student(course, skill);
        String group = group(owner, course, skill);
        String path = "/groups/" + group;
        // Reject unauthorized actions and a second pending interaction for the same pair.
        call(403, "POST", path + "/invitations", other.token(), Map.of("studentId", candidate.id()));
        String invitation = invite(group, owner, candidate);
        call(409, "POST", path + "/join-requests", candidate.token(), null);
        call(403, "POST", invitation + "/accept", owner.token(), null);
        call(403, "POST", invitation + "/cancel", candidate.token(), null);
        call(403, "POST", invitation + "/reject", other.token(), null);
        call(200, "POST", invitation + "/reject", candidate.token(), null);
        call(409, "POST", invitation + "/accept", candidate.token(), null);
        // A withdrawal allows a new request. Only the owner can accept that new request.
        String cancelled = request(group, candidate);
        call(200, "POST", cancelled + "/cancel", candidate.token(), null);
        String join = request(group, candidate);
        call(403, "POST", join + "/accept", candidate.token(), null);
        // Repeat acceptance to check that the student occupies just one place.
        call(200, "POST", join + "/accept", owner.token(), null);
        call(200, "POST", join + "/accept", owner.token(), null);
        assertThat(call(200, "GET", path, owner.token(), null).get("memberIds").size()).isEqualTo(2);
        call(409, "PATCH", path, owner.token(), Map.of("maxMembers", 1));
        call(409, "POST", path + "/join-requests", other.token(), null);
        // Remove the member and archive with a new invitation still pending.
        call(200, "DELETE", path + "/members/" + candidate.id(), owner.token(), null);
        invite(group, owner, candidate);
        call(204, "DELETE", path, owner.token(), null);
        // Check that cancellation is visible to the participant but hidden from outsiders.
        var history = call(200, "GET", "/invitations/history", candidate.token(), null);
        assertThat(history.size()).isEqualTo(4);
        var filtered = call(200, "GET", "/invitations?direction=RECEIVED&type=INVITATION&status=CANCELLED",
                candidate.token(), null);
        assertThat(filtered.size()).isEqualTo(1);
        assertThat(call(200, "GET", "/invitations/history", other.token(), null).size()).isZero();
        call(403, "GET", "/invitations/history", admin, null);
    }

    // Change eligibility after sending to prove that acceptance checks current data.
    @Test
    void acceptanceChecksCurrentEnrollmentAndAccountStatus() throws Exception {
        String course = course();
        String skill = skill();
        Actor owner = student(course, skill);
        Actor candidate = student(course, skill);
        String group = group(owner, course, skill);
        String item = invite(group, owner, candidate);
        String status = "/admin/students/" + owner.id() + "/status";
        call(200, "PATCH", status, admin, Map.of("status", "SUSPENDED"));
        call(409, "POST", item + "/accept", candidate.token(), null);
        call(200, "PATCH", status, admin, Map.of("status", "ACTIVE"));
        call(200, "PATCH", "/me", candidate.token(), Map.of("courseIds", List.of()));
        call(409, "POST", item + "/accept", candidate.token(), null);
        call(200, "POST", "/groups/" + group + "/close", owner.token(), null);
        assertThat(call(200, "GET", "/invitations?status=CANCELLED", candidate.token(), null).size()).isEqualTo(1);
    }

    // Release two acceptance requests together to exercise concurrent writes.
    void race(String first, Actor a, String second, Actor b) throws Exception {
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var left = pool.submit(() -> {
                barrier.await();
                return send("POST", first + "/accept", a.token(), null).statusCode();
            });
            var right = pool.submit(() -> {
                barrier.await();
                return send("POST", second + "/accept", b.token(), null).statusCode();
            });
            // Exactly one request should win. The other must report a conflict.
            assertThat(List.of(left.get(), right.get())).containsExactlyInAnyOrder(200, 409);
        }
    }

    // Two students compete for the last seat in a single team.
    @Test
    void twoCandidatesCompeteForOneSeat() throws Exception {
        String course = course();
        String skill = skill();
        Actor owner = student(course, skill);
        Actor a = student(course, skill);
        Actor b = student(course, skill);
        String group = group(owner, course, skill);
        String first = invite(group, owner, a);
        String second = invite(group, owner, b);
        // Only the winner should add a member and create a graph event.
        long before = mongo.getCollection("syncEvents").countDocuments();
        race(first, a, second, b);
        var result = call(200, "GET", "/groups/" + group, owner.token(), null);
        assertThat(result.get("memberIds").size()).isEqualTo(2);
        assertThat(call(200, "GET", "/invitations?status=ACCEPTED", owner.token(), null).size()).isOne();
        assertThat(mongo.getCollection("syncEvents").countDocuments()).isEqualTo(before + 1);
    }

    // Two teams race to accept the same student for one course.
    @Test
    void twoTeamsCannotAcceptTheSameStudentForOneCourse() throws Exception {
        String course = course();
        String skill = skill();
        Actor a = student(course, skill);
        Actor b = student(course, skill);
        Actor candidate = student(course, skill);
        String first = request(group(a, course, skill), candidate);
        String second = request(group(b, course, skill), candidate);
        race(first, a, second, b);
        assertThat(call(200, "GET", "/me/groups", candidate.token(), null).size()).isOne();
        assertThat(call(200, "GET", "/invitations?status=ACCEPTED", candidate.token(), null).size()).isOne();
    }

    // Race course deletion against enrollment to check that no broken reference remains.
    @Test
    void concurrentCatalogueDeletionCannotLeaveADanglingCourse() throws Exception {
        Actor student = register();
        String id = course();
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var enroll = pool.submit(() -> {
                barrier.await();
                var input = Map.of("courseIds", List.of(id));
                return send("PATCH", "/me", student.token(), input).statusCode();
            });
            var delete = pool.submit(() -> {
                barrier.await();
                return send("DELETE", "/admin/courses/" + id, admin, null).statusCode();
            });
            int enrollmentResult = enroll.get();
            int deletionResult = delete.get();
            var profile = call(200, "GET", "/me", student.token(), null);
            // If enrollment wins, the course must exist. If deletion wins, the profile must stay empty.
            if (enrollmentResult == 200) {
                assertThat(deletionResult).isEqualTo(409);
                call(200, "GET", "/courses/" + id, admin, null);
                assertThat(profile.get("courseIds").get(0).asString()).isEqualTo(id);
            } else {
                assertThat(enrollmentResult).isIn(404, 409);
                assertThat(deletionResult).isEqualTo(204);
                assertThat(profile.get("courseIds").size()).isZero();
            }
        }
    }
}
