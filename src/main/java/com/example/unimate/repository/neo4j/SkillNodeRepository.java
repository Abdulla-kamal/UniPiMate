package com.example.unimate.repository.neo4j;

import com.example.unimate.model.neo4j.SkillNode;
import org.springframework.data.neo4j.repository.Neo4jRepository;

// Access the skill nodes shared by students and project teams.
public interface SkillNodeRepository extends Neo4jRepository<SkillNode, String> {
}
