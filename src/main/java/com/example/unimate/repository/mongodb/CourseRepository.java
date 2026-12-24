package com.example.unimate.repository.mongodb;

import com.example.unimate.model.mongodb.Course;
import org.springframework.data.mongodb.repository.MongoRepository;

// Read and save course documents by their MongoDB ID.
public interface CourseRepository extends MongoRepository<Course, String> {
}
