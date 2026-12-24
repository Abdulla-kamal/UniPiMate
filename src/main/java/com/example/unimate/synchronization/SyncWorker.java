package com.example.unimate.synchronization;

import java.time.Instant;

import com.example.unimate.config.GraphConstraints;
import com.example.unimate.model.enums.SyncStatus;
import com.example.unimate.model.mongodb.SyncEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import static com.example.unimate.model.enums.SyncStatus.*;
import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

// Deliver MongoDB events to Neo4j and track retries in MongoDB.
@Component
public class SyncWorker {
    private static final Logger log = LoggerFactory.getLogger(SyncWorker.class);
    private final MongoTemplate mongo;
    private final GraphProjector projector;
    private final GraphConstraints constraints;

    // Track work in MongoDB and delegate each graph transaction to the projector.
    public SyncWorker(MongoTemplate mongo, GraphProjector projector, GraphConstraints constraints) {
        this.mongo = mongo;
        this.projector = projector;
        this.constraints = constraints;
    }

    // One writer for this deployment. A small batch leaves time for other scheduled jobs.
    @Scheduled(cron = "${unipimate.sync.cron:*/2 * * * * *}")
    public synchronized void runBatch() {
        if (!constraints.isInitialized()) return;
        // Use one cutoff time so a failed event cannot reenter the same batch immediately.
        Instant batchStart = Instant.now();
        for (int i = 0; i < 50; i++) {
            SyncEvent event = claim(batchStart);
            if (event == null) return;
            try {
                projector.project(event);
            } catch (RuntimeException failure) {
                retryLater(event, failure);
                // A later event may create a missing node. Stop the batch for other errors.
                if (failure instanceof GraphProjector.MissingDependency) continue;
                break;
            }
            // project() has committed in Neo4j. A crash before this write results in a safe replay.
            finish(event, COMPLETED, null, Instant.now());
        }
    }

    // Claim the oldest due event in a single MongoDB operation.
    private SyncEvent claim(Instant batchStart) {
        Instant now = Instant.now();
        // An expired PROCESSING lease means the previous run never acknowledged its event.
        var due = where("status").in(PENDING, FAILED, PROCESSING).and("nextAttemptAt").lte(batchStart);
        var oldest = query(due).with(Sort.by("nextAttemptAt", "createdAt", "_id"));
        // Give the worker 60 seconds before another attempt can take over.
        var claim = new Update().set("status", PROCESSING).inc("attempts", 1)
                .set("nextAttemptAt", now.plusSeconds(60)).set("updatedAt", now);
        return mongo.findAndModify(oldest, claim, FindAndModifyOptions.options().returnNew(true), SyncEvent.class);
    }

    // Double the wait after each failure, up to one minute.
    private void retryLater(SyncEvent event, RuntimeException failure) {
        long seconds = (long) Math.min(60, Math.pow(2, event.getAttempts() - 1));
        String reason = failure.getClass().getSimpleName();
        log.warn("Graph update {} failed ({}). Retry in {} seconds.", event.getId(), reason, seconds);
        finish(event, FAILED, reason, Instant.now().plusSeconds(seconds));
    }

    // Match the claim's version so an expired worker cannot overwrite a newer claim.
    private void finish(SyncEvent event, SyncStatus status, String error, Instant nextAttempt) {
        var claim = where("_id").is(event.getId()).and("status").is(PROCESSING)
                .and("version").is(event.getVersion());
        var result = new Update().set("status", status).set("updatedAt", Instant.now())
                .set("nextAttemptAt", nextAttempt).set("lastError", error);
        mongo.updateFirst(query(claim), result, SyncEvent.class);
    }

    // Show queue counts and the latest failure type to administrators.
    public record Status(long pending, long processing, long failed, long completed, String lastError) {}

    // Read the most recent failure and count each processing state separately.
    public Status status() {
        var recent = query(where("status").is(FAILED)).with(Sort.by(Sort.Direction.DESC, "updatedAt"));
        var failure = mongo.findOne(recent, SyncEvent.class);
        return new Status(count(PENDING), count(PROCESSING), count(FAILED), count(COMPLETED),
                failure == null ? null : failure.getLastError());
    }

    // Count events in one state without loading their documents.
    private long count(SyncStatus status) {
        return mongo.count(query(where("status").is(status)), SyncEvent.class);
    }

    // Retry queues failures only. Reconcile also replays retained completed events.
    public long requeue(boolean includeCompleted) {
        var filter = includeCompleted ? where("status").in(FAILED, COMPLETED) : where("status").is(FAILED);
        // Reset the retry timer and count the events returned to the queue.
        var reset = new Update().set("status", PENDING).set("attempts", 0).unset("lastError")
                .set("nextAttemptAt", Instant.now()).set("updatedAt", Instant.now());
        return mongo.updateMulti(query(filter), reset, SyncEvent.class).getModifiedCount();
    }
}
