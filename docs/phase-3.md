# Recommendations and synchronization

## Where to look

1. [RecommendationController](../src/main/java/com/example/unimate/controller/RecommendationController.java) maps the three student routes to Java methods.
2. [RecommendationQueries](../src/main/java/com/example/unimate/repository/neo4j/RecommendationQueries.java) contains the parameterized Cypher. Q1 starts with a group, Q2 with a student. Both use the same ranking query. Q3 traverses required skills and current members.
3. [RecommendationService](../src/main/java/com/example/unimate/service/RecommendationService.java) checks permissions and verifies the graph results against MongoDB before returning them.

## Scoring

A skill is missing when the group requires it and no current member has it. Count distinct skills, even when several members share the same one.

```text
score = 100 × missing skills the candidate has / total missing skills
```

| Group needs Java, Spring Boot, MongoDB and Neo4j | Missing skills the candidate covers | Result |
| --- | --- | --- |
| The owner already has Java and Spring Boot | MongoDB and Neo4j | 100% |
| Same team | Neo4j | 50% |
| Same team | None | Excluded |
| All four skills are already covered | None needed | Score is null |

For equal scores, compare the number of distinct working languages shared with at least one member, then distinct shared availability slots, then ascending ID. Values are trimmed and lowercased for comparison. Each language or slot counts once. When no skills are missing, the team is still eligible. In mixed lists these groups follow scored groups, ordered by languages, availability and ID.

Students need an active, complete profile and enrollment in the course. Closed and full groups are excluded. Existing membership in an open or closed group blocks other groups for that course. The owner must also be active and eligible to recruit. Only owners can request candidate lists or skill-gap reports for their own groups.

Neo4j applies `page` and `size` to the ranked list. MongoDB then checks current profiles, group capacity, memberships, and student and group versions in batches. This can temporarily filter out matches. Membership acceptance repeats its checks in a MongoDB transaction. A skill-gap report returns HTTP 503 when it cannot verify the graph snapshot.

## How writes reach Neo4j

1. The business service and [SyncEvents](../src/main/java/com/example/unimate/synchronization/SyncEvents.java) commit the document and its event together in MongoDB. Invitations stay in MongoDB. Accepting one changes the group and emits a group event.
2. [SyncWorker](../src/main/java/com/example/unimate/synchronization/SyncWorker.java) checks every two seconds and claims up to 50 due events per run. A claim changes one event atomically to PROCESSING for 60 seconds. A failed or interrupted claim becomes eligible again.
3. [GraphProjector](../src/main/java/com/example/unimate/synchronization/GraphProjector.java) reloads the latest document and applies its current state in one Neo4j transaction. It merges nodes by UUID, replaces the relationships owned by the document and stores the MongoDB version. A missing dependency rolls back that transaction. Removed catalogue entries and archived groups cause graph deletion.
4. Only after the graph commits does the worker mark the claim COMPLETED. The claim version prevents an expired worker from acknowledging a newer attempt. A failed event records the exception type and retries after 1, 2, 4, 8, 16, 32 and then 60 seconds until successful.

Run one worker instance. Serial execution and reloading current MongoDB state make replays safe when events arrive out of order. An old update for a deleted object finds no current document and repeats the deletion. Running concurrent projectors on multiple servers would also require ordering writes for each object.

## Recovery

- Inspect `GET /api/admin/sync` with an administrator token. A failed count includes jobs waiting for a retry.
- Use `POST /api/admin/sync/retry` to make failed events eligible immediately.
- Use `POST /api/admin/sync/reconcile` after losing graph data. This queues failed and completed events again and returns the number queued. The worker replays retained history. Keep that history for recovery. Documents imported outside the application need events of their own.
- Neither operation gives an administrator permission to write arbitrary Cypher.

## Reproduce the checks

Run `.\mvnw.cmd verify` from the repository root with both databases available. [GraphApiTests](../src/test/java/com/example/unimate/GraphApiTests.java) exercises the API with isolated fixtures and controls the timing of the worker to test lag. It points a separate test driver at an unreachable local address to simulate failure. The [application integration test](../src/test/java/com/example/unimate/UniMateApplicationTests.java) also checks the scheduled worker without invoking it manually.
