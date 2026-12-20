package com.example.unimate.config;

import com.example.unimate.model.mongodb.*;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.stereotype.Component;

import static org.springframework.data.domain.Sort.Direction.ASC;
import static org.springframework.data.domain.Sort.Direction.DESC;
import static org.springframework.data.mongodb.core.index.PartialIndexFilter.of;
import static org.springframework.data.mongodb.core.query.Criteria.where;

@Component
public class MongoIndexes implements ApplicationRunner {
    private final MongoTemplate mongo;

    public MongoIndexes(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public void run(ApplicationArguments args) {
        mongo.indexOps(User.class).createIndex(new Index("email", ASC).unique());
        mongo.indexOps(User.class).createIndex(new Index("courseIds", ASC).on("status", ASC));
        mongo.indexOps(Course.class).createIndex(new Index("code", ASC).on("academicYear", ASC).unique());
        mongo.indexOps(Skill.class).createIndex(new Index("sourceId", ASC).unique());

        var groups = mongo.indexOps(ProjectGroup.class);
        groups.createIndex(new Index("courseId", ASC).on("status", ASC));
        // CLOSED groups still hold a membership. Only archival frees the course.
        groups.createIndex(new Index("courseId", ASC).on("memberIds", ASC)
                .named("one_membership_per_course").unique()
                .partial(of(where("status").in("OPEN", "CLOSED"))));

        // Both directions use the same candidate ID. Resolved history is unrestricted.
        var invitations = mongo.indexOps(Invitation.class);
        invitations.createIndex(new Index("groupId", ASC).on("candidateId", ASC)
                .named("one_pending_interaction").unique().partial(of(where("status").is("PENDING"))));
        invitations.createIndex(new Index("groupId", ASC).on("status", ASC));
        invitations.createIndex(new Index("senderId", ASC).on("createdAt", DESC).on("_id", ASC));
        invitations.createIndex(new Index("recipientId", ASC).on("createdAt", DESC).on("_id", ASC));
        mongo.indexOps(SyncEvent.class).createIndex(new Index("status", ASC).on("nextAttemptAt", ASC));
    }
}
