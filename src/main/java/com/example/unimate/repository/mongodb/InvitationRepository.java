package com.example.unimate.repository.mongodb;

import com.example.unimate.model.mongodb.Invitation;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface InvitationRepository extends MongoRepository<Invitation, String> {
}
