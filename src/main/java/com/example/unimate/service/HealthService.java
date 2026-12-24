package com.example.unimate.service;

import com.example.unimate.config.GraphConstraints;
import com.example.unimate.dto.HealthResponse;
import org.neo4j.driver.Driver;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Service;

// Report the availability of the primary database and graph separately.
@Service
public class HealthService {
    private final MongoTemplate mongo;
    private final Driver graph;
    private final GraphConstraints constraints;

    // Check both connections and whether the graph constraints are ready.
    public HealthService(MongoTemplate mongo, Driver graph, GraphConstraints constraints) {
        this.mongo = mongo;
        this.graph = graph;
        this.constraints = constraints;
    }

    // Losing MongoDB takes the API down. Losing only Neo4j degrades graph features.
    public HealthResponse check() {
        boolean mongoAvailable = mongoAvailable();
        boolean graphAvailable = graphAvailable();
        String status = !mongoAvailable ? "DOWN" : graphAvailable ? "UP" : "DEGRADED";
        return new HealthResponse(status, mongoAvailable, graphAvailable);
    }

    // Ping MongoDB without reading or changing application data.
    private boolean mongoAvailable() {
        try {
            mongo.executeCommand("{\"ping\": 1}");
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    // Graph queries need both a working connection and initialized constraints.
    private boolean graphAvailable() {
        try {
            graph.verifyConnectivity();
            return constraints.isInitialized();
        } catch (RuntimeException unavailable) {
            return false;
        }
    }
}
