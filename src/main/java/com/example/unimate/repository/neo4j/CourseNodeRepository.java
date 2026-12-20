package com.example.unimate.repository.neo4j;

import com.example.unimate.model.neo4j.CourseNode;
import org.springframework.data.neo4j.repository.Neo4jRepository;

public interface CourseNodeRepository extends Neo4jRepository<CourseNode, String> {
}
