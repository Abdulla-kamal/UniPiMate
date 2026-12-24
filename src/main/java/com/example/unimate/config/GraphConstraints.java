package com.example.unimate.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.neo4j.core.Neo4jClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// Ensure each MongoDB ID identifies at most one node of its type in Neo4j.
@Component
public class GraphConstraints implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(GraphConstraints.class);
    private final Neo4jClient graph;
    private volatile boolean initialized;

    // Spring supplies the client that runs the constraint statements.
    public GraphConstraints(Neo4jClient graph) {
        this.graph = graph;
    }

    // Try to install the constraints as soon as the application starts.
    @Override
    public void run(ApplicationArguments args) {
        initialize();
    }

    // MongoDB remains usable if Neo4j is unavailable during startup.
    @Scheduled(initialDelay = 30000, fixedDelay = 30000)
    public synchronized void initialize() {
        if (initialized) return;
        try {
            // Each command is safe to repeat after a partially successful attempt.
            graph.query("CREATE CONSTRAINT student_id IF NOT EXISTS FOR (s:Student) REQUIRE s.studentId IS UNIQUE").run();
            graph.query("CREATE CONSTRAINT course_id IF NOT EXISTS FOR (c:Course) REQUIRE c.courseId IS UNIQUE").run();
            graph.query("CREATE CONSTRAINT skill_id IF NOT EXISTS FOR (s:Skill) REQUIRE s.skillId IS UNIQUE").run();
            graph.query("CREATE CONSTRAINT group_id IF NOT EXISTS FOR (g:ProjectGroup) REQUIRE g.groupId IS UNIQUE").run();
            // Mark the graph ready only after all four constraints succeed.
            initialized = true;
        } catch (RuntimeException ex) {
            log.warn("Neo4j constraints unavailable ({}). Retrying in 30 seconds.", ex.getClass().getSimpleName());
        }
    }

    // Let health checks, imports and matching see whether initialization completed.
    public boolean isInitialized() { return initialized; }
}
