package com.example.unimate.repository.mongodb;

import com.example.unimate.model.mongodb.SyncEvent;
import org.springframework.data.mongodb.repository.MongoRepository;

// Persist graph update requests in the same MongoDB transaction as the business change.
public interface SyncEventRepository extends MongoRepository<SyncEvent, String> {
}
