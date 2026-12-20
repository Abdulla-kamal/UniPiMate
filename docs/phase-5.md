# Testing and live demonstration

The [project report](../output/pdf/UniPiMate.pdf) covers the design, measurements, query examples and API reference. The [deployment guide](../deployment/README.md) separates local results from the remaining Virtual Lab work.

## Demonstrate the application

Use the repository root, Java 21 and the existing Docker services. Use one demonstration at a time. The Postman exercise runs on loopback with a temporary MongoDB database and unique graph IDs. It uses three real catalogue entries from the [Phase 4 files](phase-4.md). The accounts, team and interaction in the exercise are synthetic.

1. Run `.\mvnw.cmd -o "-Dtest=DemoSession" test` in PowerShell. Wait for `Postman baseUrl`. The same URL is in `target/demo-url.txt`.
2. Import [the demonstration collection](UniPiMate.postman_collection.json) into Postman. Set its `baseUrl` variable to that complete URL, including `/api`. Run the entire collection once in order, as one iteration. Keep run data private. Passwords and tokens are created at run time and used as local variables.
3. The first ten requests check health, register Ada and Luca, select LSMSDB and find database management systems in Italian and data mining in English. Ada and Luca each declare one skill.
4. Requests 11–15 create a two-seat team. Show the 50% skill coverage, the 100% match for the remaining skill, the recommendation in the other direction and the 403 for administrator analytics. A stale graph can return 503 or a shorter list. The collection waits briefly for the graph where needed.
5. Requests 16–23 send a join request, accept it twice, verify a single added member, show full coverage, read the team and personal statistics, archive the team and verify retained history.
6. In a second PowerShell window at the repository root, run `New-Item -ItemType File -Path target/demo.stop` to end the session. Otherwise it ends after 15 minutes. Let Maven complete cleanup. Force-closing the JVM can leave test data behind. For a second run, start a fresh session.

[DemoSession](../src/test/java/com/example/unimate/DemoSession.java) runs the worker once per second for this exercise. Normal startup polls every two seconds. A local Node test harness executed the collection requests and scripts against the actual API, with 36 assertions passing. The Postman desktop UI has not been exercised. The final coverage check transiently returned 503 before the current group reached Neo4j.

For administrator features, use the normal IntelliJ application and the [Swagger walkthrough](../README.md) with a locally provisioned administrator. The demonstration server has its own accounts and random port. Use `GET /api/admin/analytics` and `GET /api/admin/sync`. An idle catalogue has zero student activity. Use the [analytics tests](../src/test/java/com/example/unimate/AnalyticsApiTests.java) to show a populated platform report. Avoid replaying all 18,146 events during a short demo.

## Reproduce the checks

```powershell
.\mvnw.cmd -o -B -ntp verify
python -B tools/api_contract.py
python -B tools/replication.py
```

The first command requires a populated Maven cache. Both databases must be reachable. Use a full successful build before exporting the [OpenAPI document](openapi.json). The export compares successful HTTP method and path combinations with Swagger. This checks route coverage, without claiming every possible input was tested.

| Suite | Tests | Main scenarios |
| --- | ---: | --- |
| UniMateApplicationTests | 9 | Health, Swagger, CRUD, constraints, validation, transaction rollback, scheduled projection and five edge types |
| CoreApiTests | 9 | Roles, suspension, catalogue, groups, history, capacity races, competing memberships and catalogue deletion |
| GraphApiTests | 8 | Recovery, permission checks, repeated imports, translation, scoring, tie ordering and stale graph results |
| AnalyticsApiTests | 1 | Counts, rates, visibility, time windows and archive behavior |
| HealthServiceTests and ApiExceptionHandlerTests | 4 | Partial availability, errors without sensitive details and validation |
| Total | 31 | Zero failures, errors or skips. All 48 documented operations had successful HTTP calls. |

The default profile and the lab profile both passed locally. In the last default-profile run a committed event was observed as completed and visible in Neo4j after 1,056 ms. An unreachable test driver simulated a graph outage. A retry through the admin endpoint plus an immediate worker run and graph verification took 68 ms. Each is one observation, including test overhead. The second excludes normal scheduler waiting. No live graph service was stopped.

## Replica set experiment

The default `python -B tools/replication.py` performs a read-only health check. The explicit command below interrupts writes. Use only in a quiet local Docker Desktop session with the project Compose file, all three members healthy and other writers stopped. Never run this local fault script in the lab.

```powershell
python -B tools/replication.py --pause-local-rs0
```

The script generates a fresh probe database, pauses the primary, waits for an election, verifies a previously acknowledged marker, writes a second marker with majority acknowledgement, then pauses the other secondary. It waits for the remaining member to step down and attempts another write. The finally block resumes both services. If the process is forcibly terminated, inspect `docker compose ps -a`, run `docker compose unpause` with the names of any members paused by the test and repeat the health check. No containers or volumes need recreation.

[Recorded output](replication.json) uses MongoDB 8.0.40 on one Docker Desktop host.

| Observation | Result |
| --- | --- |
| Initial → replacement primary | mongo3 → mongo1 |
| Time inside the election polling loop | 19.796 s |
| Pause completion to confirmed majority write | 22.743 s, including observer startup and checks |
| Minority observation | 9.791 s to complete the probe. Lone node became SECONDARY and rejected the write with code 10107. |
| Last resume to observed healthy topology | 11.236 s, including the health check |
| Convergence | All three members returned markers 1 and 2 only. The temporary collection was removed. |

The application uses primary reads, the measured server default read concern `local` and `w=majority` for writes. The minority loses write availability when quorum is lost. During elections, client operations may wait or fail. A majority write acknowledgement alone does not guarantee linearizable reads. MongoDB remains authoritative while graph projections converge asynchronously. This test simulates process unavailability on one machine. It does not measure a network partition between independent machines. See [MongoDB elections](https://www.mongodb.com/docs/v8.0/core/replica-set-elections/) and [local read concern](https://www.mongodb.com/docs/v8.0/reference/read-concern-local/).

## Evidence for discussion

- [Index experiment and write costs](phase-4.md) and [raw query plans](index-results.json)
- [Native MongoDB pipelines](analytics.mongosh.js) and [Java version](../src/main/java/com/example/unimate/repository/mongodb/AnalyticsQueries.java)
- [Native Cypher queries](recommendations.cypher) and [Java version](../src/main/java/com/example/unimate/repository/neo4j/RecommendationQueries.java)
- [MongoDB and graph design](foundation.md), [ranking and recovery](phase-3.md) and [backup procedure](../deployment/README.md)

The native MongoDB examples returned empty lists on the catalogue-only database. The HTTP tests validate the application pipelines on known nonempty fixtures. The graph queries use parameters. Use the MongoDB UUID of the corresponding team or student as `id`, with `offset=0` and `limit=20` for recommendations.
