package com.example.unimate;

import com.example.unimate.service.CatalogueImporter;
import java.io.IOException;
import java.nio.file.Path;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;

@SpringBootApplication
@OpenAPIDefinition(info = @Info(title = "UniPiMate API", version = "v1",
        description = "University of Pisa project groups and partner recommendations"))
public class UniMateApplication {

    public static void main(String[] args) throws IOException {
        var app = SpringApplication.run(UniMateApplication.class, args);
        if (app.getEnvironment().matchesProfiles("catalogue-import")) {
            try (app) {
                app.getBean(CatalogueImporter.class).load(Path.of("data/local"));
            }
        }
    }

}
