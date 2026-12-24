package com.example.unimate.dto;

import java.util.List;

// Describe what the team needs and how a candidate could help.
public class Recommendations {
    // Pair each skill ID with its display name.
    public record SkillInfo(String id, String name) {}

    // Score the candidate against missing skills, with shared languages and time as tie-breakers.
    public record Recommendation(String studentId, String studentName, String groupId, String groupName,
                                 String courseId, Double score, List<SkillInfo> missingSkills,
                                 List<SkillInfo> matchedSkills, int sharedLanguages, int sharedTimeSlots,
                                 String explanation) {}

    // A skill is covered when at least one team member has it.
    public record RequiredSkill(String id, String name, boolean covered) {}

    // Team coverage uses all required skills as its denominator.
    public record SkillGap(String groupId, List<RequiredSkill> skills, int coveredCount,
                           int missingCount, double coveragePercentage) {}
}
