package com.example.unimate.repository.mongodb;

import com.example.unimate.model.mongodb.ProjectGroup;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface ProjectGroupRepository extends MongoRepository<ProjectGroup, String> {
}
