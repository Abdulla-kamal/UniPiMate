package com.example.unimate.model.neo4j;

import java.util.Set;

import com.example.unimate.model.enums.GroupStatus;
import org.springframework.data.neo4j.core.schema.Relationship;
import org.springframework.data.annotation.Version;
import org.springframework.data.neo4j.core.schema.Id;
import org.springframework.data.neo4j.core.schema.Node;

// Link the team to its course and required skills without cascading edits to the catalogue.
@Node("ProjectGroup")
public record ProjectGroupNode(
        @Id String groupId, String name, int maxMembers, GroupStatus status,
        @Relationship(type = "FOR_COURSE", cascadeUpdates = false) CourseNode course,
        @Relationship(type = "NEEDS_SKILL", cascadeUpdates = false) Set<SkillNode> requiredSkills,
        @Version Long graphVersion) {
}
