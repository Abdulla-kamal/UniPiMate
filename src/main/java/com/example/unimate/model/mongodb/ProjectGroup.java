package com.example.unimate.model.mongodb;

import java.util.HashSet;
import java.util.Set;

import com.example.unimate.model.enums.GroupStatus;
import jakarta.validation.constraints.*;
import org.springframework.data.mongodb.core.mapping.Document;

// Store the authoritative team roster and refer to its course by ID.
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
    // Sets keep each member and required skill unique within this team.
    @NotEmpty
    private Set<@NotBlank String> memberIds;
    @NotEmpty
    private Set<@NotBlank String> requiredSkillIds;

    // Let Spring Data restore an existing team without adding a new owner.
    private ProjectGroup() {}

    // Start a new team with the owner already occupying one seat.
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

    // Validate the owner and capacity rules before persistence.
    @AssertTrue(message = "The owner must be a member and capacity cannot be exceeded")
    public boolean isMembershipValid() {
        return memberIds != null && memberIds.contains(ownerId) && memberIds.size() <= maxMembers;
    }

    // Derive fullness from the roster so it never needs a separate stored flag.
    public boolean isFull() { return memberIds.size() >= maxMembers; }

    // Add only after the open and capacity checks pass. Set.add rejects duplicates.
    public void addMember(String studentId) {
        if (status != GroupStatus.OPEN || isFull() || !memberIds.add(studentId)) {
            throw new IllegalStateException("Cannot add member to this group");
        }
    }

    // Stop recruitment without removing members or reviving an archived team.
    public void close() {
        if (status == GroupStatus.ARCHIVED) {
            throw new IllegalStateException("Archived groups cannot be reopened");
        }
        status = GroupStatus.CLOSED;
    }

    // Keep the document for history while releasing its active memberships.
    public void archive() { status = GroupStatus.ARCHIVED; }

    // Apply only the supplied edits and keep the original owner and course.
    public void edit(String name, String description, Integer capacity, Set<String> skills) {
        if (name != null) this.name = name.strip();
        if (description != null) this.description = description;
        if (capacity != null) this.maxMembers = capacity;
        if (skills != null) this.requiredSkillIds = Set.copyOf(skills);
    }

    // Protect the owner and return whether another member was actually removed.
    public boolean removeMember(String studentId) {
        return !ownerId.equals(studentId) && memberIds.remove(studentId);
    }

    // Expose team details and copy the sets so callers cannot bypass membership rules.
    public String getName() { return name; }
    public String getDescription() { return description; }
    public String getCourseId() { return courseId; }
    public String getOwnerId() { return ownerId; }
    public int getMaxMembers() { return maxMembers; }
    public GroupStatus getStatus() { return status; }
    public Set<String> getMemberIds() { return Set.copyOf(memberIds); }
    public Set<String> getRequiredSkillIds() { return Set.copyOf(requiredSkillIds); }
}
