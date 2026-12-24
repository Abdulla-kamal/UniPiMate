package com.example.unimate.repository.mongodb;

import com.example.unimate.model.mongodb.ProjectGroup;
import org.springframework.data.mongodb.repository.MongoRepository;

// Save and load the team document that determines current membership.
public interface ProjectGroupRepository extends MongoRepository<ProjectGroup, String> {
}
