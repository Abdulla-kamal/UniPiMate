package com.example.unimate.config;

import java.math.BigDecimal;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ApiDocumentation {
    @Bean
    OpenApiCustomizer pagingParameters() {
        return document -> document.getPaths().values().forEach(path ->
                path.readOperations().forEach(operation -> {
                    var parameters = operation.getParameters();
                    if (parameters == null) return;
                    // Catalogue, history and ranking queries each supply their own stable order.
                    parameters.removeIf(parameter -> "sort".equals(parameter.getName()));
                    for (var parameter : parameters) {
                        if ("size".equals(parameter.getName())) {
                            parameter.getSchema().setMaximum(BigDecimal.valueOf(100));
                        }
                    }
                }));
    }
}
