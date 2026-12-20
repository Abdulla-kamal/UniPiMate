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

@Component
@Transactional(transactionManager = "mongoTransactionManager", propagation = Propagation.MANDATORY)
public class SyncEvents {
    private final SyncEventRepository events;

    public SyncEvents(SyncEventRepository events) {
        this.events = events;
    }

    public void changed(AggregateType type, BaseDocument saved) {
        events.insert(new SyncEvent(type, saved.getId(), saved.getVersion(), SyncOperation.UPSERT));
    }

    public void deleted(AggregateType type, BaseDocument document) {
        events.insert(new SyncEvent(type, document.getId(), document.getVersion() + 1, SyncOperation.DELETE));
    }

    public void archived(ProjectGroup group) {
        events.insert(new SyncEvent(AggregateType.PROJECT_GROUP, group.getId(), group.getVersion(), SyncOperation.DELETE));
    }
}
