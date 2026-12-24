package com.example.unimate.service;

import java.util.Set;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;
import static org.springframework.http.HttpStatus.NOT_FOUND;

// Protect referenced documents during MongoDB transactions.
@Component
class ReferenceChecks {
    private final MongoTemplate mongo;

    // Use MongoTemplate to check all IDs in one update.
    ReferenceChecks(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    // A read alone cannot prevent concurrent deletion or suspension in a snapshot transaction.
    // Touch the referenced documents so competing writes conflict at commit.
    void require(Class<?> type, Set<String> ids) {
        if (ids.isEmpty()) return;
        var result = mongo.updateMulti(query(where("_id").in(ids)), new Update().inc("_guard", 1),
                mongo.getCollectionName(type));
        // A missing ID makes the whole reference check fail.
        if (result.getMatchedCount() != ids.size()) {
            throw new ResponseStatusException(NOT_FOUND, type.getSimpleName() + " reference not found");
        }
    }
}
