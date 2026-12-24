package com.example.unimate.dto;

import java.util.Set;

import com.example.unimate.model.enums.GroupStatus;
import com.example.unimate.model.mongodb.ProjectGroup;
import jakarta.validation.constraints.*;

// Define team creation, partial edits and the public roster.
public class Groups {
    // The client chooses a course, positive capacity and at least one required skill.
    public record NewGroup(@NotBlank String name, String description, @NotBlank String courseId,
                           @Positive int maxMembers, @NotEmpty Set<@NotBlank String> requiredSkillIds) {}

    // Edits can change requirements but cannot transfer ownership or change the course.
    public record GroupEdit(@Pattern(regexp = ".*\\S.*") String name, String description,
                            @Positive Integer maxMembers, @Size(min = 1) Set<@NotBlank String> requiredSkillIds) {}

    // Return the team, its members and whether any space remains.
    public record GroupView(String id, String name, String description, String courseId, String ownerId,
                            int maxMembers, Set<String> memberIds, Set<String> requiredSkillIds,
                            GroupStatus status, boolean full) {
        // Calculate fullness from the current roster when building the response.
        public static GroupView from(ProjectGroup group) {
            return new GroupView(group.getId(), group.getName(), group.getDescription(), group.getCourseId(),
                    group.getOwnerId(), group.getMaxMembers(), group.getMemberIds(), group.getRequiredSkillIds(),
                    group.getStatus(), group.isFull());
        }
    }
}
