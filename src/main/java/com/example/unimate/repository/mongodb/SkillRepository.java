package com.example.unimate.repository.mongodb;

import com.example.unimate.model.mongodb.Skill;
import org.springframework.data.mongodb.repository.MongoRepository;

// Access skill documents together with their embedded translations.
public interface SkillRepository extends MongoRepository<Skill, String> {
}
