package com.example.unimate.controller;

import java.security.Principal;
import java.util.List;

import com.example.unimate.dto.Analytics.*;
import com.example.unimate.service.AnalyticsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.*;

// Route student and administrator reports to the same analytics service.
@RestController
@RequestMapping("/api")
@SecurityRequirement(name = "bearer")
public class AnalyticsController {
    private final AnalyticsService analytics;

    // Spring injects the service that checks report access and combines the results.
    public AnalyticsController(AnalyticsService analytics) {
        this.analytics = analytics;
    }

    // Use the signed-in student's ID to find memberships and open seats.
    @GetMapping("/analytics/me")
    @Operation(summary = "My course opportunities, memberships and invitation outcomes")
    public Personal personal(Principal user) {
        return analytics.personal(user.getName());
    }

    // Split this student's outcomes into sent and received interactions.
    @GetMapping("/analytics/me/invitations")
    @Operation(summary = "My sent and received outcomes by type, filtered by creation time [from, to)")
    public List<Outcomes> personalInvitations(Principal user, @ParameterObject InvitationFilter filter) {
        return analytics.invitations(user.getName(), filter);
    }

    // Check the caller's enrollment before ranking skills in the course.
    @GetMapping("/analytics/courses/{id}")
    @Operation(summary = "Enrollment, seats and top skills in a course I attend")
    public CourseStats course(Principal user, @PathVariable String id, @RequestParam(defaultValue = "10") int top) {
        return analytics.course(user.getName(), id, top);
    }

    // Limit recruiting results to the team owner.
    @GetMapping("/analytics/groups/{id}")
    @Operation(summary = "Membership and recruiting outcomes for a group I own")
    public GroupStats group(Principal user, @PathVariable String id) {
        return analytics.group(user.getName(), id);
    }

    // Combine counts for all courses in the administrator dashboard.
    @GetMapping("/admin/analytics")
    @Operation(summary = "Platform totals, skill supply, demand and invitation outcomes")
    public Platform platform(@RequestParam(defaultValue = "10") int top) {
        return analytics.platform(top);
    }

    // A null student ID includes everyone in the filtered report.
    @GetMapping("/admin/analytics/invitations")
    @Operation(summary = "Platform outcomes by type, filtered by creation time [from, to)")
    public List<Outcomes> invitations(@ParameterObject InvitationFilter filter) {
        return analytics.invitations(null, filter);
    }
}
