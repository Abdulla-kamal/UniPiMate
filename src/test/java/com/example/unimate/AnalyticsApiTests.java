package com.example.unimate;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// Compare HTTP analytics with a small dataset whose totals we can calculate by hand.
class AnalyticsApiTests extends ApiTestSupport {
    // Exercise personal, course, owner and administrator reports with the same students.
    @Test
    void aggregationResultsAndAccessRules() throws Exception {
        String course = course();
        String emptyCourse = course();
        String skill = skill();
        String otherSkill = skill();
        Actor owner = student(course, skill);
        Actor member = student(course, skill);
        Actor candidate = student(course, otherSkill);
        Actor suspended = student(course, skill);
        call(200, "PATCH", "/admin/students/" + suspended.id() + "/status", admin, Map.of("status", "SUSPENDED"));
        call(200, "PATCH", "/me", owner.token(), Map.of("courseIds", List.of(course, emptyCourse)));

        // The suspended student counts as registered but contributes no skill supply.
        String team = group(owner, course, skill);
        String groupStats = "/analytics/groups/" + team;
        String courseStats = "/analytics/courses/" + course;
        var overview = call(200, "GET", courseStats, candidate.token(), null).get("overview");
        assertThat(overview.at("/students/registered").asInt()).isEqualTo(4);
        assertThat(overview.at("/students/active").asInt()).isEqualTo(3);
        assertThat(overview.at("/groups/openSeats").asInt()).isOne();
        assertThat(overview.at("/skillSupply/0/students").asInt()).isEqualTo(2);
        assertThat(overview.at("/skillDemand/0/groups").asInt()).isOne();
        assertThat(overview.at("/skillDemand/0/openSeats").asInt()).isOne();
        // Only the unplaced candidate should see the team's spare seat.
        assertThat(call(200, "GET", "/analytics/me", candidate.token(), null).at("/courses/0/openSeats").asInt()).isOne();
        var personal = call(200, "GET", "/analytics/me", owner.token(), null);
        assertThat(personal.get("courses").size()).isEqualTo(2);
        assertThat(personal.get("memberships").asInt()).isOne();
        for (var item : personal.get("courses")) assertThat(item.get("openSeats").asInt()).isZero();

        // Reject reports outside the caller's role, enrollment or ownership.
        call(403, "GET", "/admin/analytics", owner.token(), null);
        call(403, "GET", "/analytics/me", admin, null);
        call(403, "GET", groupStats, member.token(), null);
        call(403, "GET", "/analytics/courses/" + emptyCourse, candidate.token(), null);
        call(400, "GET", courseStats + "?top=0", owner.token(), null);
        call(400, "GET", "/analytics/me/invitations?from=2028-01-01T00:00:00Z&to=2025-01-01T00:00:00Z", owner.token(), null);

        // A pending invitation has no acceptance rate until a decision is made.
        String rejected = invite(team, owner, candidate);
        var pending = call(200, "GET", "/analytics/me/invitations", candidate.token(), null);
        assertThat(pending.at("/0/acceptanceRate").isNull()).isTrue();
        assertThat(pending.at("/0/direction").asString()).isEqualTo("RECEIVED");
        call(200, "POST", rejected + "/reject", candidate.token(), null);
        call(200, "POST", request(team, candidate) + "/cancel", candidate.token(), null);
        call(200, "POST", invite(team, owner, member) + "/accept", member.token(), null);

        // One acceptance and one rejection give a rate of 0.5. The withdrawal is separate.
        var stats = call(200, "GET", groupStats, owner.token(), null);
        assertThat(stats.get("members").asInt()).isEqualTo(2);
        assertThat(stats.get("openSeats").asInt()).isZero();
        assertThat(stats.get("invitations").size()).isEqualTo(2);
        var sent = call(200, "GET", "/analytics/me/invitations?type=INVITATION", owner.token(), null);
        assertThat(sent.at("/0/direction").asString()).isEqualTo("SENT");
        assertThat(sent.at("/0/total").asInt()).isEqualTo(2);
        assertThat(sent.at("/0/acceptanceRate").asDouble()).isEqualTo(0.5);
        var cancelled = call(200, "GET", "/admin/analytics/invitations?status=CANCELLED", admin, null);
        assertThat(cancelled.at("/0/type").asString()).isEqualTo("JOIN_REQUEST");
        assertThat(cancelled.at("/0/cancelled").asInt()).isOne();
        assertThat(call(200, "GET", "/admin/analytics/invitations?to=2000-01-01T00:00:00Z", admin, null).size()).isZero();
        // Supplying another student's ID cannot change whose report the token selects.
        assertThat(call(200, "GET", "/analytics/me/invitations?studentId=" + owner.id(), member.token(), null)
                .at("/0/direction").asString()).isEqualTo("RECEIVED");

        // Closing keeps the team in totals. Archiving removes its demand and membership.
        call(200, "POST", "/groups/" + team + "/close", owner.token(), null);
        var platform = call(200, "GET", "/admin/analytics", admin, null);
        assertThat(platform.at("/overview/students/suspended").asInt()).isOne();
        assertThat(platform.at("/overview/groups/closed").asInt()).isOne();
        assertThat(platform.at("/overview/skillSupply/0/students").asInt()).isEqualTo(2);
        call(204, "DELETE", "/groups/" + team, owner.token(), null);
        assertThat(call(200, "GET", courseStats, owner.token(), null).at("/overview/skillDemand").size()).isZero();
        assertThat(call(200, "GET", "/analytics/me", owner.token(), null).get("memberships").asInt()).isZero();
    }
}
