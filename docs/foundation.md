# UniPiMate database design

## MongoDB

The application generates a UUID string for each document. References use the same string in both stores. Creation and modification use UTC instants. Spring Data checks a version on updates to detect stale writes. Validation runs before repository saves. Any direct update queries added later must enforce the same invariants.

| Collection | Decision and reason |
| --- | --- |
| `users` | Students and administrators share a unique, normalized email index. Student profiles embed sets of course and skill IDs, languages and availability. Completion requires courses, skills and a language. Catalogue existence checks belong to the profile service. |
| `courses` | The combination of source code and academic year identifies an offering. Each group holds a `courseId` reference. This avoids an unbounded array of group IDs and extra writes to the course whenever a team changes. |
| `skills` | A unique source identifier keeps catalogue imports repeatable. Student and group records reference shared skills by internal ID. |
| `projectGroups` | The owner starts as the first member. A bounded set of members supports capacity checks. A partial unique multikey index on course and member prevents concurrent memberships across open and closed groups. Archival frees the course while preserving history. A course and status index supports group discovery. |
| `invitations` | Both directions share a collection. The candidate is the recipient of an invitation or the sender of a join request. A partial unique index on group and candidate covers pending items only. Terminal decisions remain available for history. |
| `syncEvents` | Each event references an aggregate ID and version. An index on status and next attempt time supports retry scheduling. MongoDB commits each relevant document and its event together. The [worker](phase-3.md) processes the event after that transaction succeeds. |

The membership index prevents duplicates across documents. Sets also prevent duplicate entries inside a document. Services check permissions, catalogue references, account status, course enrollment and remaining capacity before accepting a new member.

## Neo4j

Each node has a uniqueness constraint on the corresponding MongoDB identifier. Neo4j's local optimistic version is separate from the MongoDB source version. Only profile fields needed for matching enter the graph. Invitations, administrator accounts and ownership stay in MongoDB.

```text
(Student)-[:ENROLLED_IN]->(Course)
(Student)-[:HAS_SKILL]->(Skill)
(Student)-[:MEMBER_OF]->(ProjectGroup)
(ProjectGroup)-[:FOR_COURSE]->(Course)
(ProjectGroup)-[:NEEDS_SKILL]->(Skill)
```

Profile writes manage enrollment and skills. Only a group update may replace its incoming membership edges. Replacement requires the referenced students to exist and is safe to repeat. When a group is archived, its graph node and edges will be removed by the projection worker. Never use a graph result as authorization for a write.

MongoDB and Neo4j have separate transaction managers. Use `mongoTransactionManager` for business writes and the outbox, then `neo4jTransactionManager` for projection work. A rollback in one store cannot undo a committed write in the other. MongoDB indexes are required at startup. The graph initializer retries every 30 seconds if Neo4j is unavailable.

## Real data and indexes

Phase 4 measured 110,058,450 cleaned UTF-8 bytes from 13,934 ESCO concepts and 4,212 UniPi course offerings. See the [analytics and data guide](phase-4.md) for source attribution, the import procedure, measured storage and the classmate and invitation index experiments.

## Deployment and demonstration

The current local setup has one three-member replica set, `rs0`, with majority write acknowledgement. The course PDF asks for at least three replica sets. Keep the existing set for development. For a literal implementation, plan three data-bearing shard replica sets with separate configuration servers and a router. Confirm lab resources and instructor expectations before changing infrastructure. A sharded design must revisit unique index and shard-key compatibility, especially membership and pending interactions. One Neo4j instance is sufficient in the Virtual Lab.

For the discussion, collect local and Virtual Lab results for failover, read and write settings, CAP tradeoffs, recovery after graph interruption and timing with and without query indexes. Preserve integrity constraints during benchmarking. Demonstrate both stores' CRUD through the application, at least three MongoDB pipelines, domain-specific and graph-centric Cypher queries, and API success and failure cases. Keep query code in native form and Java alongside measured results.
