package com.example.unimate;

import com.example.unimate.service.CatalogueImporter;
import java.io.IOException;
import java.nio.file.Path;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;

// Start UniPiMate and publish its API description for Swagger.
@SpringBootApplication
@OpenAPIDefinition(info = @Info(title = "UniPiMate API", version = "v1",
        description = "University of Pisa project groups and partner recommendations"))
public class UniMateApplication {

    // Start Spring and let the active profile choose between serving requests and importing data.
    public static void main(String[] args) throws IOException {
        var app = SpringApplication.run(UniMateApplication.class, args);
        // Import mode loads the local catalogue once, then closes the application.
        if (app.getEnvironment().matchesProfiles("catalogue-import")) {
            try (app) {
                app.getBean(CatalogueImporter.class).load(Path.of("data/local"));
            }
        }
    }

}
