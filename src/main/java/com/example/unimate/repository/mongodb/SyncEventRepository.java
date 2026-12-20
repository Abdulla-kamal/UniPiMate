package com.example.unimate.repository.mongodb;

import com.example.unimate.model.mongodb.SyncEvent;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface SyncEventRepository extends MongoRepository<SyncEvent, String> {
}
