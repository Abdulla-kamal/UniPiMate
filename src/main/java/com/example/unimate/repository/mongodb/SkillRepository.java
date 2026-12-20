package com.example.unimate.repository.mongodb;

import com.example.unimate.model.mongodb.Skill;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface SkillRepository extends MongoRepository<Skill, String> {
}
