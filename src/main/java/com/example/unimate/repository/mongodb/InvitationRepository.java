package com.example.unimate.repository.mongodb;

import com.example.unimate.model.mongodb.Invitation;
import org.springframework.data.mongodb.repository.MongoRepository;

// Store invitations and join requests together so resolved decisions remain available.
public interface InvitationRepository extends MongoRepository<Invitation, String> {
}
