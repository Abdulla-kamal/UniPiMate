package com.example.unimate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

import com.example.unimate.model.mongodb.SyncEvent;
import com.example.unimate.service.CatalogueImporter;
import com.example.unimate.synchronization.SyncWorker;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.neo4j.core.Neo4jClient;

import static org.assertj.core.api.Assertions.assertThat;

/** Opt in with -Dtest=DemoSession. A normal Maven build never waits for a demo. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "server.address=127.0.0.1")
class DemoSession extends ApiTestSupport {
    @Autowired CatalogueImporter importer;
    @Autowired SyncWorker worker;
    @Autowired Neo4jClient graph;

    // Start a temporary HTTP demo with one real course and two matching skills.
    @Test
    void servePostmanDemo(@TempDir Path sample) throws Exception {
        Path ready = Path.of("target/demo-url.txt");
        Path stop = Path.of("target/demo.stop");
        Files.deleteIfExists(stop);
        try {
            copyMatches("courses.jsonl", "\"code\":\"UNIPI-76084\"", sample);
            copyMatches("skills.jsonl", "\"name\":\"(data mining|database management systems)\"", sample);
            assertThat(importer.load(sample)).isEqualTo(3);
            // Publish the random local port only after the sample has loaded.
            String url = "http://127.0.0.1:" + port + "/api";
            Files.writeString(ready, url);
            System.out.println("Postman baseUrl = " + url);
            // Process graph updates until the stop signal arrives or 15 minutes pass.
            Instant end = Instant.now().plusSeconds(900);
            while (!Files.exists(stop) && Instant.now().isBefore(end)) {
                worker.runBatch();
                Thread.sleep(1000);
            }
        } finally {
            Files.deleteIfExists(ready);
            Files.deleteIfExists(stop);
            // Check database isolation before removing graph nodes created by this demo.
            assertThat(mongo.getDb().getName()).isEqualTo(DATABASE);
            var ids = mongo.findDistinct(new Query(), "aggregateId", SyncEvent.class, String.class);
            graph.query("""
                    MATCH (n) WHERE (n:Student AND n.studentId IN $ids) OR (n:Course AND n.courseId IN $ids)
                        OR (n:Skill AND n.skillId IN $ids) OR (n:ProjectGroup AND n.groupId IN $ids)
                    DETACH DELETE n
                    """).bind(ids).to("ids").run();
        }
    }

    // Copy just the matching catalogue lines into the temporary import directory.
    private void copyMatches(String file, String pattern, Path sample) throws Exception {
        try (var rows = Files.lines(Path.of("data/local", file))) {
            var match = java.util.regex.Pattern.compile(pattern);
            Files.write(sample.resolve(file), rows.filter(line -> match.matcher(line).find()).toList());
        }
    }
}
