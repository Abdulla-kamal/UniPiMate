package com.example.unimate.repository.mongodb;

import com.example.unimate.model.mongodb.Course;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface CourseRepository extends MongoRepository<Course, String> {
}
