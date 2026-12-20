package com.example.unimate.model.mongodb;

import java.util.HashSet;
import java.util.Set;

import com.example.unimate.model.enums.GroupStatus;
import jakarta.validation.constraints.*;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("projectGroups")
public class ProjectGroup extends BaseDocument {
    @NotBlank
    private String name;
    private String description;
    @NotBlank
    private String courseId;
    @NotBlank
    private String ownerId;
    @Positive
    private int maxMembers;
    @NotNull
    private GroupStatus status = GroupStatus.OPEN;
    @NotEmpty
    private Set<@NotBlank String> memberIds;
    @NotEmpty
    private Set<@NotBlank String> requiredSkillIds;

    private ProjectGroup() {}

    public ProjectGroup(String name, String description, String courseId, String ownerId,
                        int maxMembers, Set<String> requiredSkillIds) {
        this.name = name;
        this.description = description;
        this.courseId = courseId;
        this.ownerId = ownerId;
        this.maxMembers = maxMembers;
        this.memberIds = new HashSet<>();
        memberIds.add(ownerId);
        this.requiredSkillIds = Set.copyOf(requiredSkillIds);
    }

    @AssertTrue(message = "The owner must be a member and capacity cannot be exceeded")
    public boolean isMembershipValid() {
        return memberIds != null && memberIds.contains(ownerId) && memberIds.size() <= maxMembers;
    }

    public boolean isFull() { return memberIds.size() >= maxMembers; }

    public void addMember(String studentId) {
        if (status != GroupStatus.OPEN || isFull() || !memberIds.add(studentId)) {
            throw new IllegalStateException("Cannot add member to this group");
        }
    }

    public void close() {
        if (status == GroupStatus.ARCHIVED) {
            throw new IllegalStateException("Archived groups cannot be reopened");
        }
        status = GroupStatus.CLOSED;
    }

    public void archive() { status = GroupStatus.ARCHIVED; }

    public void edit(String name, String description, Integer capacity, Set<String> skills) {
        if (name != null) this.name = name.strip();
        if (description != null) this.description = description;
        if (capacity != null) this.maxMembers = capacity;
        if (skills != null) this.requiredSkillIds = Set.copyOf(skills);
    }

    public boolean removeMember(String studentId) {
        return !ownerId.equals(studentId) && memberIds.remove(studentId);
    }

    public String getName() { return name; }
    public String getDescription() { return description; }
    public String getCourseId() { return courseId; }
    public String getOwnerId() { return ownerId; }
    public int getMaxMembers() { return maxMembers; }
    public GroupStatus getStatus() { return status; }
    public Set<String> getMemberIds() { return Set.copyOf(memberIds); }
    public Set<String> getRequiredSkillIds() { return Set.copyOf(requiredSkillIds); }
}
