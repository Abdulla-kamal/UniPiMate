package com.example.unimate.service;

import com.example.unimate.config.GraphConstraints;
import com.example.unimate.dto.HealthResponse;
import org.neo4j.driver.Driver;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Service;

@Service
public class HealthService {
    private final MongoTemplate mongo;
    private final Driver graph;
    private final GraphConstraints constraints;

    public HealthService(MongoTemplate mongo, Driver graph, GraphConstraints constraints) {
        this.mongo = mongo;
        this.graph = graph;
        this.constraints = constraints;
    }

    public HealthResponse check() {
        boolean mongoAvailable = mongoAvailable();
        boolean graphAvailable = graphAvailable();
        String status = !mongoAvailable ? "DOWN" : graphAvailable ? "UP" : "DEGRADED";
        return new HealthResponse(status, mongoAvailable, graphAvailable);
    }

    private boolean mongoAvailable() {
        try {
            mongo.executeCommand("{\"ping\": 1}");
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    private boolean graphAvailable() {
        try {
            graph.verifyConnectivity();
            return constraints.isInitialized();
        } catch (RuntimeException unavailable) {
            return false;
        }
    }
}
