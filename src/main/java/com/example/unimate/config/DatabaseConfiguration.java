package com.example.unimate.config;

import com.example.unimate.repository.mongodb.UserRepository;
import com.example.unimate.repository.neo4j.StudentNodeRepository;
import jakarta.validation.Validator;
import org.neo4j.driver.Driver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.data.mongodb.MongoDatabaseFactory;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.config.EnableMongoAuditing;
import org.springframework.data.mongodb.core.mapping.event.ValidatingEntityCallback;
import org.springframework.data.mongodb.repository.config.EnableMongoRepositories;
import org.springframework.data.neo4j.core.DatabaseSelectionProvider;
import org.springframework.data.neo4j.core.transaction.Neo4jTransactionManager;
import org.springframework.data.neo4j.repository.config.EnableNeo4jRepositories;
import org.springframework.scheduling.annotation.EnableScheduling;

// Connect each repository package to its database and enable background jobs.
@Configuration(proxyBeanMethods = false)
@EnableMongoAuditing
@EnableMongoRepositories(basePackageClasses = UserRepository.class)
@EnableNeo4jRepositories(basePackageClasses = StudentNodeRepository.class,
        transactionManagerRef = "neo4jTransactionManager")
@EnableScheduling
public class DatabaseConfiguration {
    // Use MongoDB by default for transactions that change application data.
    @Bean
    @Primary
    MongoTransactionManager mongoTransactionManager(MongoDatabaseFactory factory) {
        return new MongoTransactionManager(factory);
    }

    // Commit Neo4j updates separately when the worker rebuilds the graph.
    @Bean
    Neo4jTransactionManager neo4jTransactionManager(Driver driver, DatabaseSelectionProvider provider) {
        return new Neo4jTransactionManager(driver, provider);
    }

    // Check document validation rules before Spring Data saves a MongoDB entity.
    @Bean
    ValidatingEntityCallback validateMongoDocuments(Validator validator) {
        return new ValidatingEntityCallback(validator);
    }
}
