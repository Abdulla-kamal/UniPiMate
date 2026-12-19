package com.example.unimate;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.neo4j.driver.Driver;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.data.mongodb.core.MongoTemplate;

@SpringBootApplication
public class UniMateApplication {

	public static void main(String[] args) {
		SpringApplication.run(UniMateApplication.class, args);
	}

	@Bean
	CommandLineRunner testConnections(MongoTemplate mongoTemplate,
									  Driver neo4jDriver) {
		return args -> {
			mongoTemplate.executeCommand("{\"ping\": 1}");
			System.out.println("MongoDB connected successfully");

			neo4jDriver.verifyConnectivity();
			System.out.println("Neo4j connected successfully");
		};
	}
}