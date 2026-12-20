package com.example.unimate.repository.neo4j;

import com.example.unimate.model.neo4j.StudentNode;
import org.springframework.data.neo4j.repository.Neo4jRepository;

public interface StudentNodeRepository extends Neo4jRepository<StudentNode, String> {
}
