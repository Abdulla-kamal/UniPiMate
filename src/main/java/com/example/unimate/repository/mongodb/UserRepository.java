package com.example.unimate.repository.mongodb;

import java.util.Optional;

import com.example.unimate.model.mongodb.User;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface UserRepository extends MongoRepository<User, String> {
    Optional<User> findByEmail(String email);
}
