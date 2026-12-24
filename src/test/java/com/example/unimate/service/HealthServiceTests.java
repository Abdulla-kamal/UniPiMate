package com.example.unimate.service;

import com.example.unimate.config.GraphConstraints;
import com.example.unimate.controller.HealthController;
import org.junit.jupiter.api.Test;
import org.neo4j.driver.Driver;
import org.neo4j.driver.exceptions.ServiceUnavailableException;
import org.springframework.data.mongodb.core.MongoTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

// Simulate database failures with mocks so the local services stay online.
class HealthServiceTests {
    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final Driver driver = mock(Driver.class);
    private final GraphConstraints constraints = mock(GraphConstraints.class);
    private final HealthController controller = new HealthController(new HealthService(mongo, driver, constraints));

    // A graph outage should leave the main API available with a degraded status.
    @Test
    void graphOutageDegradesOnlyGraphFeatures() {
        doThrow(new ServiceUnavailableException("internal detail")).when(driver).verifyConnectivity();
        var result = controller.check();
        assertThat(result.getStatusCode().value()).isEqualTo(200);
        assertThat(result.getBody().status()).isEqualTo("DEGRADED");
        assertThat(result.getBody().graphAvailable()).isFalse();
    }

    // A failed MongoDB ping should return HTTP 503 even if the graph is ready.
    @Test
    void mongoOutageMakesServiceUnavailable() {
        when(mongo.executeCommand(anyString())).thenThrow(new IllegalStateException("internal detail"));
        when(constraints.isInitialized()).thenReturn(true);
        var result = controller.check();
        assertThat(result.getStatusCode().value()).isEqualTo(503);
        assertThat(result.getBody().status()).isEqualTo("DOWN");
        assertThat(result.getBody().mongoAvailable()).isFalse();
    }
}
