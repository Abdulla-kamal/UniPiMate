# Phase 4 – Analytics and data

## Reading the API results

Sign in with a student or administrator account in Swagger. The [controller](../src/main/java/com/example/unimate/controller/AnalyticsController.java) passes the authenticated identity to the [service](../src/main/java/com/example/unimate/service/AnalyticsService.java). The [MongoDB queries](../src/main/java/com/example/unimate/repository/mongodb/AnalyticsQueries.java) calculate every result from the operational collections.

| GET endpoint | Who can use it | Result |
| --- | --- | --- |
| `/api/analytics/me` | Student | Enrolled courses, current teams, seats the caller can pursue and invitation outcomes |
| `/api/analytics/me/invitations` | Student | Own outcomes split by type and sent or received direction |
| `/api/analytics/courses/{id}` | Enrolled student | Enrollment, groups, seats, supply and demand for the course |
| `/api/analytics/groups/{id}` | Group owner | Members, capacity, open seats and recruitment outcomes |
| `/api/admin/analytics` | Administrator | Student and team counts, seats, skill rankings and overall outcomes |
| `/api/admin/analytics/invitations` | Administrator | Platform outcomes by type |

Course and platform overviews take `top` from 1 to 100, default 10. Both invitation reports accept `type`, `status`, `from` and `to`. For example, `?type=JOIN_REQUEST&from=2026-01-01T00:00:00Z&to=2027-01-01T00:00:00Z` selects requests created during 2026 UTC. The start is inclusive and the end exclusive. The response describes their current status, so a later decision can change an earlier period's rate.

| Query | MongoDB operations and meaning |
| --- | --- |
| A1 | Match students and teams separately, then group to count active and suspended students, open and closed groups and seats. Only open groups contribute seats. Archived groups are excluded. |
| A2 | Match active students with complete profiles. Unwind their sets of skill IDs, rank by count and look up names. Each student counts once per skill. |
| A3 | Unwind the required skills of open and closed teams. Count teams and sum available seats per skill. One seat may count under multiple skills. The graph skill-gap endpoint checks which requirements members already cover. |
| A4 | Filter invitations by the authorized scope, type, status and creation time. Group by type and, for personal reports, direction. Divide accepted by accepted plus rejected after filtering. Pending and cancelled items have separate counts. No decisions gives a null rate. No matching items gives an empty list. |
| A5 | Join the caller's courses to teams, keeping courses without teams. Show zero opportunities for incomplete profiles and for courses where the student already belongs to an open or closed group. |

The [HTTP test](../src/test/java/com/example/unimate/AnalyticsApiTests.java) uses four enrolled students, including one suspended student. Two active students supply the requested skill. One rejection and one acceptance give the owner a 0.5 invitation acceptance rate. A cancelled join request stays in its own row. The test also checks access denial, full groups, archived groups and empty results.

## Real catalogues

Local snapshot on 19 December 2026. Data files and cached downloads stay in the ignored `data/local/` directory. Only the two cleaned UTF-8 JSON Lines files contribute to the real dataset measurement.

| Source | Input bytes | Retained records | Retained bytes |
| --- | ---: | ---: | ---: |
| ESCO v1.2.0 RDF | 1,351,176,542 uncompressed, 161,236,825 ZIP | 13,934 | 108,976,330 |
| UniPi master's programmes | 491,654 index and 15,228,073 for 76 pages | 4,212 | 1,082,120 |
| Total cleaned | | 18,146 | 110,058,450 |

- The European Commission's [ESCO v1.2 release](https://esco.ec.europa.eu/uk/node/502) was announced on 13 May 2024. The [download](https://esco.ec.europa.eu/en/use-esco/download) is pinned to v1.2.0. EU-owned content uses [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) unless otherwise indicated. See the [ESCO attribution and third-party notices](https://esco.ec.europa.eu/en/copyright-notice-esco-skills-competences). The parser retains 10,715 skills and 3,219 knowledge concepts, drops 317 inactive entries, skips occupations, normalizes whitespace and removes duplicate aliases. Each source URI identifies one concept. Translations are embedded in that document.
- [Università di Pisa master's programmes](https://www.unipi.it/en/education/courses/master-degree/) supply course names, credits, scheduling details and links. University-owned content follows [UniPi's CC BY-NC notice](https://www.unipi.it/note-legali/) subject to individual exceptions. Use attribution for this noncommercial teaching project. The parser reads UniPi pages and retains the outbound teaching-unit URL. It excludes 305 non-course entries such as internships and final exams, then merges 4,135 repeat listings from study plans. The local key combines `UNIPI-` plus the last numeric teaching-unit component of the CINECA identifier with the teaching year. Review this mapping if CINECA changes its URLs. The 2026 cohort includes 2,207 offerings for 2026/2027 and 2,005 planned for 2027/2028. LSMSDB has the local code `UNIPI-76084`.
- Search with `GET /api/skills?language=it&name=archeologia`. The API searches English names and descriptions plus the chosen language's names, aliases and descriptions. It returns localized text with English fallback. Try the same ID in `GET /api/skills/{id}?language=en`. Search terms are literal, case-insensitive substrings. Scanning descriptions can be expensive. The index measurements below cover different queries.
- The snapshot has labels in up to 28 languages. Codes are `ar bg cs da de el en es et fi fr ga hr hu is it lt lv mt nl no pl pt ro sk sl sv uk`. English is the default. Six languages lack a label on one record each.

### Reproduce the import

Run these PowerShell commands at the repository root with Java 21, Python 3 and the existing Docker services. Use one backend at a time during import. The normal IntelliJ run uses the default profile.

```powershell
python -B tools/prepare_catalogue.py
.\mvnw.cmd verify
java -Xmx768m -jar target/uniMate-0.0.1-SNAPSHOT.jar --spring.profiles.active=catalogue-import
```

[Preparation](../tools/prepare_catalogue.py) reuses the downloads in `data/local/raw`. The generated `data/local/sources.json` records the source URLs, counts, exclusions, sizes and preparation time. Reprocessing cached sources took 42.25 s. A fresh download can differ as the UniPi catalogue changes.

The [importer](../src/main/java/com/example/unimate/service/CatalogueImporter.java) uses a temporary loopback HTTP port and disables the scheduled sync worker during this run. It commits batches of up to 200 documents with their sync events in MongoDB. A parameterized Cypher `UNWIND` projects each batch into Neo4j. Only after the graph write succeeds does the importer mark events completed. A stopped import can be repeated. Existing course keys and skill URIs are skipped, preserving local edits. Starting the normal backend processes any remaining pending events. To repair previously completed events after graph data loss, see [Phase 3 recovery](phase-3.md).

The first run inserted 18,146 records in 34.195 s with no reported errors. A second run skipped all 18,146 and inserted zero in 2.567 s. Times exclude Spring startup. All 18,146 events were completed. A separate read-only comparison matched each MongoDB catalogue ID and version to a Neo4j node with the same label, external ID and source version. There were zero mismatches.

| Collection | MongoDB count | Neo4j count | MongoDB logical bytes | Storage bytes | Index bytes |
| --- | ---: | ---: | ---: | ---: | ---: |
| courses | 4,212 | 4,212 | 1,764,462 | 491,520 | 565,248 |
| skills | 13,934 | 13,934 | 113,864,248 | 77,033,472 | 2,240,512 |

These are single-member MongoDB `collStats` snapshots after insertion. Storage reflects compression and allocation. Indexes, replicas, synchronization events, graph projections and test data are excluded from the cleaned dataset total.

## Local index experiment

Run `& .\tools\benchmark.ps1` from the repository root with the existing replica set healthy. The [workload](../tools/index-benchmark.js) creates two synthetic collections in a new randomly named database, keeps integrity indexes in both configurations and removes only those collections at the end. See [the recorded execution plans](index-results.json). A repeat run writes `target/index-results.json`.

MongoDB 8.0.40 on local Docker, 30,000 synthetic profiles and 60,000 synthetic invitations. Each read latency is the median of nine warm trials of five queries, divided by five. The shell reads the full result each time. Document and key counts come from `explain("executionStats")`. The same number of rows was returned in both configurations.

| Query | Returned | Documents before → after | Keys before → after | Median ms before → after |
| --- | ---: | ---: | ---: | ---: |
| Active classmates in one course | 20 | 10,014 → 57 | 10,014 → 57 | 17.4 → 2.6 |
| Newest personal interactions | 20 | 60,000 → 20 | 0 → 21 | 36.2 → 2.2 |
| Group interaction history | 28 | 60,000 → 28 | 0 → 28 | 25.8 → 1.8 |

[MongoIndexes](../src/main/java/com/example/unimate/config/MongoIndexes.java) uses `{courseIds:1,status:1}` to narrow the classmate set before sorting. The baseline walked the ID index. Personal history merges two sorted scans on `{senderId:1,createdAt:-1,_id:1}` and the recipient equivalent. The ID breaks timestamp ties. Group history uses the prefix of `{groupId:1,status:1}`. Both invitation baselines scanned the collection.

| Collection | Median ms per 1,000 writes before → after | Index bytes before → after |
| --- | ---: | ---: |
| users | 54 → 80 | 1,105,920 → 1,302,528 |
| invitations | 61 → 62 | 1,105,920 → 6,254,592 |

Each write result is the median of five 1,000-document inserts with majority acknowledgement, including fixture construction. Index sizes come from `collStats` after the insert trials. The script removes trial rows before the next configuration. These local snapshots depend on cache state and storage allocation. The invitation indexes cost about 5.15 MB in this run. A 1 ms difference in write time is too small to draw a reliable conclusion. The experiment measures the selected queries on simplified fixtures. Virtual Lab timings, failover and replication tests belong to Phase 5.
