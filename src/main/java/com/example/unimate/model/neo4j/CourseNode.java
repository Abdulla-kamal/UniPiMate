package com.example.unimate.model.neo4j;

import org.springframework.data.annotation.Version;
import org.springframework.data.neo4j.core.schema.Id;
import org.springframework.data.neo4j.core.schema.Node;

// Connect enrolled students and project teams through the same course node.
@Node("Course")
public record CourseNode(
        @Id String courseId, String name, String academicYear,
        @Version Long graphVersion) {
}
