package com.example.unimate.dto;

import com.example.unimate.model.mongodb.Course;
import com.example.unimate.model.mongodb.Skill;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

// Separate catalogue creation, partial changes and public responses.
public class Catalogue {
    // Identify courses by code and year and skills by their source ID.
    public record NewCourse(@NotBlank String code, @NotBlank String academicYear,
                            @NotBlank String name, String description) {}
    public record NewSkill(@NotBlank String sourceId, @NotBlank String name,
                           String description, String classification) {}

    // Edits leave catalogue identifiers unchanged and reject blank replacement names.
    public record CourseEdit(@Pattern(regexp = ".*\\S.*") String name, String description) {}
    public record SkillEdit(@Pattern(regexp = ".*\\S.*") String name, String description, String classification) {}

    // Keep the source link so a student can check the original course listing.
    public record CourseView(String id, String code, String academicYear, String name, String description, String sourceUrl) {
        // Return course details without internal version and audit fields.
        public static CourseView from(Course course) {
            return new CourseView(course.getId(), course.getCode(), course.getAcademicYear(),
                    course.getName(), course.getDescription(), course.getSourceUrl());
        }
    }

    // Return one language per skill instead of the full translation dictionary.
    public record SkillView(String id, String sourceId, String name, String description, String classification) {
        // Use English when the caller provides no language.
        public static SkillView from(Skill skill) {
            return from(skill, "en");
        }

        // Fall back to the original name and description independently if a translation is incomplete.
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
