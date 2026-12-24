package com.example.unimate.dto;

import java.time.Instant;
import java.util.List;

import com.example.unimate.model.enums.InvitationStatus;
import com.example.unimate.model.enums.InvitationType;
import com.example.unimate.dto.Invitations.Direction;

// Define the inputs and results of the MongoDB reports.
public class Analytics {
    // Count student accounts by status and teams by recruitment state.
    public record StudentCounts(long registered, long active, long suspended) {}
    public record GroupCounts(long open, long closed, long openSeats) {}

    // Supply counts students who have a skill. Demand counts teams that require it.
    public record Supply(String skillId, String name, long students) {}
    public record Demand(String skillId, String name, long groups, long openSeats) {}

    // Reuse the same totals and skill rankings for one course or the entire platform.
    public record Overview(StudentCounts students, GroupCounts groups,
                           List<Supply> skillSupply, List<Demand> skillDemand) {}

    // Filter by creation time, including the start and excluding the end.
    public record InvitationFilter(InvitationType type, InvitationStatus status,
                                   Instant from, Instant to) {}

    // The acceptance rate is absent when nobody has accepted or rejected yet.
    public record Outcomes(InvitationType type, Direction direction, long total,
                           long pending, long accepted, long rejected, long cancelled,
                           Double acceptanceRate) {}

    // Administrators see overall outcomes. Course reports reuse the same overview.
    public record Platform(Overview overview, List<Outcomes> invitations) {}
    public record CourseStats(String courseId, String name, Overview overview) {}

    // Each course shows the student's team or the number of seats available to them.
    public record Opportunity(String courseId, String name, String groupId, long openSeats) {}
    public record Personal(List<Opportunity> courses, long memberships, List<Outcomes> invitations) {}

    // The owner sees team capacity alongside invitation outcomes.
    public record GroupStats(String groupId, int members, int capacity, int openSeats,
                             List<Outcomes> invitations) {}
}
