package com.example.unimate.dto;

import java.time.Instant;
import java.util.List;

import com.example.unimate.model.enums.InvitationStatus;
import com.example.unimate.model.enums.InvitationType;
import com.example.unimate.dto.Invitations.Direction;

public class Analytics {
    public record StudentCounts(long registered, long active, long suspended) {}
    public record GroupCounts(long open, long closed, long openSeats) {}
    public record Supply(String skillId, String name, long students) {}
    public record Demand(String skillId, String name, long groups, long openSeats) {}
    public record Overview(StudentCounts students, GroupCounts groups,
                           List<Supply> skillSupply, List<Demand> skillDemand) {}

    public record InvitationFilter(InvitationType type, InvitationStatus status,
                                   Instant from, Instant to) {}
    public record Outcomes(InvitationType type, Direction direction, long total,
                           long pending, long accepted, long rejected, long cancelled,
                           Double acceptanceRate) {}
    public record Platform(Overview overview, List<Outcomes> invitations) {}
    public record CourseStats(String courseId, String name, Overview overview) {}
    public record Opportunity(String courseId, String name, String groupId, long openSeats) {}
    public record Personal(List<Opportunity> courses, long memberships, List<Outcomes> invitations) {}
    public record GroupStats(String groupId, int members, int capacity, int openSeats,
                             List<Outcomes> invitations) {}
}
