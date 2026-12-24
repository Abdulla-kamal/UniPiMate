package com.example.unimate.synchronization;

import com.example.unimate.model.enums.AggregateType;
import com.example.unimate.model.enums.SyncOperation;
import com.example.unimate.model.mongodb.BaseDocument;
import com.example.unimate.model.mongodb.ProjectGroup;
import com.example.unimate.model.mongodb.SyncEvent;
import com.example.unimate.repository.mongodb.SyncEventRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// Require an existing MongoDB transaction so the change and its event commit together.
@Component
@Transactional(transactionManager = "mongoTransactionManager", propagation = Propagation.MANDATORY)
public class SyncEvents {
    private final SyncEventRepository events;

    // Use the event repository attached to the current MongoDB transaction.
    public SyncEvents(SyncEventRepository events) {
        this.events = events;
    }

    // Queue a graph refresh for the version just saved.
    public void changed(AggregateType type, BaseDocument saved) {
        events.insert(new SyncEvent(type, saved.getId(), saved.getVersion(), SyncOperation.UPSERT));
    }

    // A physical deletion has no saved document, so use the next version.
    public void deleted(AggregateType type, BaseDocument document) {
        events.insert(new SyncEvent(type, document.getId(), document.getVersion() + 1, SyncOperation.DELETE));
    }

    // Archiving already saved a new version. Only its graph node needs deletion.
    public void archived(ProjectGroup group) {
        events.insert(new SyncEvent(AggregateType.PROJECT_GROUP, group.getId(), group.getVersion(), SyncOperation.DELETE));
    }
}
