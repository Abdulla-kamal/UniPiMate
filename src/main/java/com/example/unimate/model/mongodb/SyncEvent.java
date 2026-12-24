package com.example.unimate.model.mongodb;

import java.time.Instant;

import com.example.unimate.model.enums.AggregateType;
import com.example.unimate.model.enums.SyncOperation;
import com.example.unimate.model.enums.SyncStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.data.mongodb.core.mapping.Document;

/** References the authoritative document. The event never contains a user profile or password. */
@Document("syncEvents")
public class SyncEvent extends BaseDocument {
    @NotNull
    private AggregateType aggregateType;
    @NotBlank
    private String aggregateId;
    // Track the source document's version separately from this event's own version.
    @PositiveOrZero
    private long aggregateVersion;
    @NotNull
    private SyncOperation operation;
    // New events are ready immediately. The worker updates attempts and the next eligible time.
    @NotNull
    private SyncStatus status = SyncStatus.PENDING;
    @PositiveOrZero
    private int attempts;
    @NotNull
    private Instant nextAttemptAt = Instant.now();
    private String lastError;

    // Store the affected document's identity and intended graph change for later delivery.
    public SyncEvent(AggregateType aggregateType, String aggregateId, long aggregateVersion,
                     SyncOperation operation) {
        this.aggregateType = aggregateType;
        this.aggregateId = aggregateId;
        this.aggregateVersion = aggregateVersion;
        this.operation = operation;
    }

    // Expose the source reference and retry state used by the worker.
    public AggregateType getAggregateType() { return aggregateType; }
    public String getAggregateId() { return aggregateId; }
    public long getAggregateVersion() { return aggregateVersion; }
    public SyncOperation getOperation() { return operation; }
    public SyncStatus getStatus() { return status; }
    public int getAttempts() { return attempts; }
    public Instant getNextAttemptAt() { return nextAttemptAt; }
    public String getLastError() { return lastError; }
}
