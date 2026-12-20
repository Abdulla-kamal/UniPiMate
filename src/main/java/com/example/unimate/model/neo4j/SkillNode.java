package com.example.unimate.model.neo4j;

import org.springframework.data.annotation.Version;
import org.springframework.data.neo4j.core.schema.Id;
import org.springframework.data.neo4j.core.schema.Node;

@Node("Skill")
public record SkillNode(
        @Id String skillId, String name,
        @Version Long graphVersion) {
}
