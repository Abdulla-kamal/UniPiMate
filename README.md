# UniPiMate
A multi-structured NoSQL application that helps University of Pisa students find compatible project partners, form academic teams, and manage project groups through course- and skill-based recommendations using MongoDB and Neo4j.

## Five project phases

The team defined these five phases in section 4 of the original project brief. Section 8 of `UniPiMate_Implementation_Plan.md` lists the detailed steps. The LSMSDB project PDF defines the course requirements and grading criteria. The initial repository audit was step 0.

| Phase | Detailed steps | What the team demonstrates |
| --- | --- | --- |
| 1. Foundation | 1–2 | MongoDB documents, Neo4j nodes, relationships, repositories and constraints |
| 2. Core features | 4–8 and the event-writing part of 3 | Login, roles, profiles, catalogues, groups, invitations and join requests |
| 3. Recommendations and consistency | Remaining work in 3 and 9 | Graph updates, recovery, partner matching and missing skills |
| 4. Analytics and data | 10–11 and index experiments from 12 | Aggregations, real data import and index measurements |
| 5. Testing and demonstration | 12–13 | Failover, performance, Virtual Lab deployment, documentation and live demo |

## How to read the code

Start with [the invitation controller](src/main/java/com/example/unimate/controller/InvitationController.java). Follow `accept()` into [the invitation service](src/main/java/com/example/unimate/service/InvitationService.java). Its `decide()` method checks who can respond, then `addMember()` checks eligibility and updates the team. MongoDB commits the team, invitation and synchronization event together. [The API tests](src/test/java/com/example/unimate/CoreApiTests.java) exercise this path over HTTP.

- `controller` maps HTTP requests to service calls.
- `dto` defines the fields callers can send or receive.
- `service` enforces business rules. `model` defines the stored data and `repository` reads and writes it.
- `security` handles tokens, roles and administrator setup. `synchronization` transfers changes from MongoDB to Neo4j.

## Run locally

Use Java 21 and the Maven wrapper from the project root. The existing setup runs Spring Boot on Windows and both databases in Docker. Keep the existing volumes and replica set. The host must resolve `mongo1`, `mongo2` and `mongo3` to the published loopback ports. Check running services with `docker compose ps`.

Keep the existing local `.env`. On a fresh checkout, copy `.env.example` to `.env` and configure the password for the existing Neo4j database locally. Changing the file alone does not rotate a password in an initialized database. Never commit that file or include it in a demo archive.

Run `UniMateApplication` in IntelliJ with the repository root as the working directory, or use these PowerShell commands.

```powershell
.\mvnw.cmd verify
.\mvnw.cmd spring-boot:run
```

| Local URL | Purpose |
| --- | --- |
| [Health](http://localhost:8080/api/health) | HTTP 200 with UP when both databases respond, DEGRADED when the graph is unavailable, or HTTP 503 with DOWN if MongoDB is unavailable at runtime |
| [Swagger UI](http://localhost:8080/swagger-ui/index.html) | Interactive REST API documentation |
| [OpenAPI](http://localhost:8080/v3/api-docs) | Machine-readable API contract |

## Try Phase 2 in Swagger

1. To provision a local administrator, set `UNIPIMATE_ADMIN_EMAIL` and `UNIPIMATE_ADMIN_PASSWORD` in the ignored local `.env` before startup. Use a unique password of at least 12 characters and at most 72 UTF-8 bytes. Remove those two settings after the first successful startup. Existing students cannot become administrators through this process.
2. Log in with `POST /api/auth/login`. In Swagger, click **Authorize** and paste the returned `accessToken` without the word Bearer. Tokens last one hour. By default a restart invalidates them. A private Base64-encoded random key of at least 32 bytes in `UNIPIMATE_JWT_KEY` enables reuse across restarts.
3. Pick a course and skill from `GET /api/courses` and `GET /api/skills` or create them as the administrator under `/api/admin`. Copy their IDs. Use Swagger's **Logout** before switching accounts.
4. Register two students through `POST /api/auth/register`. Each needs a name, email and password of at least eight characters and at most 72 UTF-8 bytes. Log in separately and use `PATCH /api/me` to complete each profile.

```json
{
  "courseIds": ["<course ID>"],
  "skillIds": ["<skill ID>"],
  "languages": ["English"]
}
```

5. As the first student, call `POST /api/groups` with the following body. The creator occupies the first seat.

```json
{
  "name": "Database project",
  "courseId": "<course ID>",
  "maxMembers": 2,
  "requiredSkillIds": ["<skill ID>"]
}
```

6. As the second student, use `POST /api/groups/{id}/join-requests`. As the owner, use `POST /api/invitations/{id}/accept` with the returned request ID. Check `GET /api/me/groups` and `GET /api/invitations/history`. To test the opposite direction with a free seat, the owner can send `POST /api/groups/{id}/invitations` with a `studentId` and the student responds.

Lists use zero-based `page` and `size` up to 100. Closing a group cancels pending items and retains membership. Archiving also releases course membership and preserves history. Administrators may close groups. Owner-only actions use the signed-in student's identity.

## Try Phase 3 in Swagger

Use the local configuration with one running backend. Keep the two students in the same course. Before the second student joins, give the owner Java and Spring Boot and give the candidate MongoDB and Neo4j. Select all four skills as requirements for the group and leave one seat open.

| Who | Request | What to check |
| --- | --- | --- |
| Owner | `GET /api/groups/{id}/skill-gaps` | Two of four skills covered, 50% coverage |
| Owner | `GET /api/groups/{id}/recommendations/students` | The candidate covers both missing skills and scores 100% |
| Candidate | `GET /api/recommendations/groups` | The same group and score appear in the other direction |
| Administrator | `GET /api/admin/sync` | Counts of pending, processing, failed and completed events |

Accept the candidate using the Phase 2 workflow. The full group disappears from recommendations. After synchronization, skill coverage is 100%. The owner can still inspect the skill gap of a full or closed group.

The worker checks for new events every two seconds. If the graph is behind, lists can be shorter than the requested page. A stale skill-gap report returns HTTP 503 until the group and member versions match. See [the ranking rules and recovery commands](docs/phase-3.md).

## Try Phase 4 in Swagger

The local database contains 4,212 UniPi course offerings and 13,934 ESCO concepts. See the [Phase 4 guide](docs/phase-4.md) for the import commands, source attribution, analytics definitions and index measurements.

1. Sign in and run `GET /api/courses?name=multi-structured` to find LSMSDB. Try `GET /api/skills?language=it&name=archeologia` and use the same skill ID with `GET /api/skills/{id}?language=en`.
2. With the two students from Phase 2, check `GET /api/analytics/me` and `GET /api/analytics/courses/{id}` before and after accepting a join request. An owner can also check `GET /api/analytics/groups/{id}`.
3. Compare `GET /api/analytics/me/invitations?type=JOIN_REQUEST` with the administrator's `GET /api/admin/analytics/invitations`. Use `GET /api/admin/analytics?top=5` for platform totals and popular skills. Importing catalogues alone creates no student activity.

## Phase 5 and the live demonstration

Start with the [local test results and demo instructions](docs/phase-5.md). The [project report](output/pdf/UniPiMate.pdf) covers the design, measurements and REST API. The [deployment guide](deployment/README.md) includes the lab settings and the verified catalogue backup procedure. Actual Virtual Lab deployment is pending host allocation.

Run `.\mvnw.cmd "-Dtest=DemoSession" test` with the prepared catalogue files. Import the [Postman collection](docs/UniPiMate.postman_collection.json) and use the session's printed base URL to demonstrate the application without adding students or groups to the main database. The complete [OpenAPI document](docs/openapi.json) covers all 48 REST operations.

## Tests and schema

The integration tests use a random HTTP port and a uniquely named MongoDB test database. Cleanup verifies its name before dropping it. Graph tests use unique external IDs and remove only those nodes. Both stores must be available to run the full suite. Schema initialization creates missing MongoDB indexes and Neo4j uniqueness constraints. Graph constraints remain in place after testing.

See [database design and course requirements](docs/foundation.md) for the model, test coverage, dataset plan and deployment questions.
