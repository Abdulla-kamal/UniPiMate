package com.example.unimate.dto;

import com.example.unimate.model.mongodb.Course;
import com.example.unimate.model.mongodb.Skill;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public class Catalogue {
    public record NewCourse(@NotBlank String code, @NotBlank String academicYear,
                            @NotBlank String name, String description) {}
    public record NewSkill(@NotBlank String sourceId, @NotBlank String name,
                           String description, String classification) {}
    public record CourseEdit(@Pattern(regexp = ".*\\S.*") String name, String description) {}
    public record SkillEdit(@Pattern(regexp = ".*\\S.*") String name, String description, String classification) {}

    public record CourseView(String id, String code, String academicYear, String name, String description, String sourceUrl) {
        public static CourseView from(Course course) {
            return new CourseView(course.getId(), course.getCode(), course.getAcademicYear(),
                    course.getName(), course.getDescription(), course.getSourceUrl());
        }
    }

    public record SkillView(String id, String sourceId, String name, String description, String classification) {
        public static SkillView from(Skill skill) {
            return from(skill, "en");
        }

        public static SkillView from(Skill skill, String language) {
            var translation = skill.translation(language);
            String name = skill.getName();
            String description = skill.getDescription();
            if (translation != null) {
                if (translation.name() != null) name = translation.name();
                if (translation.description() != null) description = translation.description();
            }
            return new SkillView(skill.getId(), skill.getSourceId(), name, description, skill.getClassification());
        }
    }
}
