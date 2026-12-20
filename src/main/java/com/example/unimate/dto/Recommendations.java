package com.example.unimate.dto;

import java.util.List;

public class Recommendations {
    public record SkillInfo(String id, String name) {}

    public record Recommendation(String studentId, String studentName, String groupId, String groupName,
                                 String courseId, Double score, List<SkillInfo> missingSkills,
                                 List<SkillInfo> matchedSkills, int sharedLanguages, int sharedTimeSlots,
                                 String explanation) {}

    public record RequiredSkill(String id, String name, boolean covered) {}

    public record SkillGap(String groupId, List<RequiredSkill> skills, int coveredCount,
                           int missingCount, double coveragePercentage) {}
}
