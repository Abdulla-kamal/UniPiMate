package com.example.unimate.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;

import com.example.unimate.config.GraphConstraints;
import com.example.unimate.model.enums.AggregateType;
import com.example.unimate.model.enums.SyncOperation;
import com.example.unimate.model.enums.SyncStatus;
import com.example.unimate.model.mongodb.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.neo4j.core.Neo4jClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

// Load the prepared catalogue in small batches that can be retried after a restart.
@Service
public class CatalogueImporter {
    private static final Logger log = LoggerFactory.getLogger(CatalogueImporter.class);
    private static final int BATCH = 200;
    private final MongoTemplate mongo;
    private final TransactionTemplate transaction;
    private final Neo4jClient graph;
    private final GraphConstraints constraints;
    private final ObjectMapper json;

    // Use the MongoDB transaction manager to commit each batch independently.
    public CatalogueImporter(MongoTemplate mongo, MongoTransactionManager manager,
                             Neo4jClient graph, GraphConstraints constraints, ObjectMapper json) {
        this.mongo = mongo;
        this.transaction = new TransactionTemplate(manager);
        this.graph = graph;
        this.constraints = constraints;
        this.json = json;
    }

    // Match each line of the skill file, including its language variants.
    record SkillRow(String sourceId, String name, String description, String classification,
                    Map<String, Skill.Translation> translations) {}

    // A course code can appear again in a different academic year.
    record CourseRow(String code, String academicYear, String name, String description, String sourceUrl) {}

    // Require Neo4j to be ready before starting the bulk import.
    public int load(Path directory) throws IOException {
        if (!constraints.isInitialized()) throw new IllegalStateException("Start Neo4j before importing");
        long start = System.currentTimeMillis();
        int courses = importFile(directory.resolve("courses.jsonl"), AggregateType.COURSE);
        int skills = importFile(directory.resolve("skills.jsonl"), AggregateType.SKILL);
        log.info("Catalogue import completed: {} courses, {} skills inserted in {} ms",
                courses, skills, System.currentTimeMillis() - start);
        return courses + skills;
    }

    // Read one JSON record at a time and skip keys already in MongoDB or this file.
    private int importFile(Path file, AggregateType type) throws IOException {
        Set<String> seen = existingKeys(type);
        List<BaseDocument> batch = new ArrayList<>();
        int read = 0;
        int inserted = 0;
        try (var input = Files.newBufferedReader(file)) {
            String line;
            while ((line = input.readLine()) != null) {
                read++;
                // Identify an ESCO skill by its source ID across all languages.
                if (type == AggregateType.SKILL) {
                    var row = json.readValue(line, SkillRow.class);
                    if (!seen.add(row.sourceId())) continue;
                    Skill skill = new Skill(row.sourceId(), row.name(), row.description(), row.classification());
                    skill.setTranslations(row.translations());
                    batch.add(skill);
                } else {
                    // Identify a course by the combination of code and academic year.
                    var row = json.readValue(line, CourseRow.class);
                    if (!seen.add(row.code() + "/" + row.academicYear())) continue;
                    Course course = new Course(row.code(), row.academicYear(), row.name(), row.description());
                    course.setSourceUrl(row.sourceUrl());
                    batch.add(course);
                }
                // Commit a full batch and reuse the list to keep memory use bounded.
                if (batch.size() == BATCH) {
                    inserted += save(batch, type);
                    batch.clear();
                }
            }
        }
        // Save any remaining rows when the file ends between batches.
        if (!batch.isEmpty()) inserted += save(batch, type);
        log.info("{} read={}, inserted={}, skipped={}", type, read, inserted, read - inserted);
        return inserted;
    }

    // Read existing catalogue keys so a restart can skip earlier inserts.
    private Set<String> existingKeys(AggregateType type) {
        Set<String> keys = new HashSet<>();
        if (type == AggregateType.SKILL) {
            keys.addAll(mongo.getCollection("skills").distinct("sourceId", String.class).into(new ArrayList<>()));
        } else {
            for (Course course : mongo.findAll(Course.class)) keys.add(course.getCode() + "/" + course.getAcademicYear());
        }
        return keys;
    }

    private int save(List<BaseDocument> batch, AggregateType type) {
        // Each committed batch can be recovered by the normal worker after an interruption.
        List<SyncEvent> events = new ArrayList<>();
        // Commit the documents and one recovery event per document together.
        transaction.executeWithoutResult(status -> {
            mongo.insert(batch, type == AggregateType.SKILL ? "skills" : "courses");
            for (BaseDocument document : batch) {
                events.add(new SyncEvent(type, document.getId(), document.getVersion(), SyncOperation.UPSERT));
            }
            mongo.insert(events, SyncEvent.class);
        });
        // Write the graph after MongoDB commits. A failed write leaves events to retry.
        projectBatch(batch, type);
        var ids = events.stream().map(SyncEvent::getId).toList();
        // Acknowledge only this batch's events that the worker has yet to claim.
        var pending = where("_id").in(ids).and("status").is(SyncStatus.PENDING);
        mongo.updateMulti(query(pending), new Update().set("status", SyncStatus.COMPLETED)
                .inc("attempts", 1).set("updatedAt", Instant.now()), SyncEvent.class);
        return batch.size();
    }

    // Send only the fields needed for matching to Neo4j.
    private void projectBatch(List<BaseDocument> batch, AggregateType type) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (BaseDocument document : batch) {
            if (document instanceof Course course) {
                rows.add(Map.of("id", course.getId(), "name", course.getName(), "year", course.getAcademicYear()));
            } else if (document instanceof Skill skill) {
                rows.add(Map.of("id", skill.getId(), "name", skill.getName()));
            }
        }
        // Only newly inserted records reach this path. Existing records keep any admin edits.
        String cypher = type == AggregateType.SKILL ? """
                UNWIND $rows AS row
                MERGE (k:Skill {skillId: row.id})
                ON CREATE SET k.name = row.name, k.sourceVersion = 0
                RETURN count(k)
                """ : """
                UNWIND $rows AS row
                MERGE (c:Course {courseId: row.id})
                ON CREATE SET c.name = row.name, c.academicYear = row.year, c.sourceVersion = 0
                RETURN count(c)
                """;
        // Check that Cypher processed one node for each imported document.
        long written = graph.query(cypher).bind(rows).to("rows").fetchAs(Long.class).one().orElseThrow();
        if (written != batch.size()) throw new IllegalStateException("Incomplete graph import");
    }
}
