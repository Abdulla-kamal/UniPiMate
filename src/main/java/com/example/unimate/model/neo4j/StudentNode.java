package com.example.unimate.model.neo4j;

import java.util.Set;

import com.example.unimate.model.enums.AccountStatus;
import org.springframework.data.annotation.ReadOnlyProperty;
import org.springframework.data.annotation.Version;
import org.springframework.data.neo4j.core.schema.Id;
import org.springframework.data.neo4j.core.schema.Node;
import org.springframework.data.neo4j.core.schema.Relationship;

// Keep matching attributes and links in Neo4j while login details stay in MongoDB.
@Node("Student")
public record StudentNode(
        @Id String studentId, String name, AccountStatus status,
        Set<String> languages, Set<String> availability,
        @Relationship(type = "ENROLLED_IN", cascadeUpdates = false) Set<CourseNode> courses,
        @Relationship(type = "HAS_SKILL", cascadeUpdates = false) Set<SkillNode> skills,
        // Only group updates own membership. Saving a profile must never modify a group.
        @ReadOnlyProperty @Relationship("MEMBER_OF") Set<ProjectGroupNode> groups,
        @Version Long graphVersion) {
}
