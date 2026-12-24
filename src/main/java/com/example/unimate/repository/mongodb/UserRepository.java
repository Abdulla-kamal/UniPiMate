package com.example.unimate.repository.mongodb;

import java.util.Optional;

import com.example.unimate.model.mongodb.User;
import org.springframework.data.mongodb.repository.MongoRepository;

// Access student and administrator accounts in the shared users collection.
public interface UserRepository extends MongoRepository<User, String> {
    // Spring Data derives an exact email lookup from this method name.
    Optional<User> findByEmail(String email);
}
