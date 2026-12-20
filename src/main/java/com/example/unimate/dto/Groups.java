package com.example.unimate.dto;

import java.util.Set;

import com.example.unimate.model.enums.GroupStatus;
import com.example.unimate.model.mongodb.ProjectGroup;
import jakarta.validation.constraints.*;

public class Groups {
    public record NewGroup(@NotBlank String name, String description, @NotBlank String courseId,
                           @Positive int maxMembers, @NotEmpty Set<@NotBlank String> requiredSkillIds) {}

    public record GroupEdit(@Pattern(regexp = ".*\\S.*") String name, String description,
                            @Positive Integer maxMembers, @Size(min = 1) Set<@NotBlank String> requiredSkillIds) {}

    public record GroupView(String id, String name, String description, String courseId, String ownerId,
                            int maxMembers, Set<String> memberIds, Set<String> requiredSkillIds,
                            GroupStatus status, boolean full) {
        public static GroupView from(ProjectGroup group) {
            return new GroupView(group.getId(), group.getName(), group.getDescription(), group.getCourseId(),
                    group.getOwnerId(), group.getMaxMembers(), group.getMemberIds(), group.getRequiredSkillIds(),
                    group.getStatus(), group.isFull());
        }
    }
}
