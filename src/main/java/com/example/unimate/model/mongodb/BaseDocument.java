package com.example.unimate.model.mongodb;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.MongoId;

// Share identity, version checks and audit times across MongoDB documents.
public abstract class BaseDocument {
    // Generate the ID in Java so the same value can identify the graph node.
    @MongoId
    private String id = UUID.randomUUID().toString();
    // Spring Data checks this version on save to detect competing updates.
    @Version
    private Long version;
    // Auditing records when the document was created and last changed.
    @CreatedDate
    private Instant createdAt;
    @LastModifiedDate
    private Instant updatedAt;

    // Expose persistence metadata without public setters.
    public String getId() { return id; }
    public Long getVersion() { return version; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
