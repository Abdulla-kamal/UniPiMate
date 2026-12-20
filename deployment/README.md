# Deployment and recovery

## Current state

The local system uses Java 21, Spring Boot, a three-member MongoDB replica set named `rs0` and one Neo4j instance. The [lab profile](../src/main/resources/application-lab.properties) passed the 31 tests using the local services. No UniPi lab hosts have been assigned. The local topology has one replica set. The PDF asks for at least three. Record the approved topology and repeat the tests when the lab becomes available.

## Deploy when hosts are assigned

1. Confirm the instructor's topology and the assigned private host names, TLS certificates and port rules. Use the lab's private network and authenticated database users. Keep database and application listeners off the public internet. The local Compose file is for a developer workstation only.
2. On the application host put the Java 21 executable JAR from `target/uniMate-0.0.1-SNAPSHOT.jar` in a private working directory. Copy [lab.env.example](lab.env.example) there as `.env` and restrict access to the application account. Spring reads this as a properties file in the working directory. Keep values unquoted. Supply credentials locally or through the deployment environment. Never publish this file or copy the workstation's credentials.
3. Use a MongoDB URI with the database name `unipimate` and `w=majority`. Use the actual host names from the deployed configuration. For a sharded deployment use the assigned routers, for example `mongodb://router-a:27017,router-b:27017/unipimate?w=majority&tls=true`. For a single approved replica set include the actual replica set name and its seed list. Use the authentication mechanism and trust store supplied by the lab. Include the authentication database when appropriate. Keep the application account scoped to its data and required schema operations.
4. Configure one Neo4j instance with its assigned Bolt URI, username and password. Use a certificate-trusted endpoint such as `bolt+s://graph-host:7687` where available. The application creates four uniqueness constraints. Give its provisioning account the required privileges. Configure a private Base64 signing key of at least 32 random bytes for tokens that must survive a restart. Bootstrap the admin once as described in the [README](../README.md).
5. For a new empty deployment, prepare the catalogues locally. Transfer only the authorized JSON Lines data to `data/local` under the application working directory through the lab's approved channel. Run the import once with other backend instances stopped. Then start a single backend to keep one graph writer.

```text
java -Xmx768m -jar uniMate-0.0.1-SNAPSHOT.jar --spring.profiles.active=lab,catalogue-import
java -jar uniMate-0.0.1-SNAPSHOT.jar --spring.profiles.active=lab
```

6. Access the loopback API via an approved private tunnel. Confirm `GET /api/health` reports both stores up, check the two catalogue counts against the imported manifest, then inspect `GET /api/admin/sync`. Inspect the actual primary and secondary states per set, run the REST walkthrough, and collect new timings on the lab infrastructure. Avoid running developer test cleanup or Docker pause commands against a shared cluster.

## Partitioning decision

The measured dataset fits on the local replica set. Sharding adds router, balancing and distributed transaction costs. If the requirement for three sets is literal, a candidate deployment uses three data-bearing shard replica sets, an additional configuration server replica set and private `mongos` routers. Spread voting members across independent failure domains where the lab permits. A single Neo4j instance is allowed on the lab cluster. See [cluster components](https://www.mongodb.com/docs/v8.0/core/sharded-cluster-components/).

Candidate range keys are `courseId` for project groups and `groupId` for invitations. They support localized group searches and the prefixes of existing partial uniqueness constraints. This design needs separate non-partial shard-key indexes and validation against the actual cluster. A large course can become a hot partition. Membership and invitation updates can still span shards. Keep users and catalogues unsharded initially to preserve email and catalogue uniqueness. Global analytics and personal invitation history may involve several shards. Test query routing, unique indexes, transactions and event processing before adoption. See [unique indexes on sharded collections](https://www.mongodb.com/docs/v8.0/tutorial/shard-collection-with-unique-index/). These are design proposals. No sharding commands were applied.

## Local backup and restore drill

With catalogue writes idle, run `python -B tools/catalogue_backup.py` at the repository root. This uses the existing MongoDB container tools and writes timestamped compressed archives under ignored `data/local/backups/`. It restores both collections under an unused random database name, compares full ordered Extended JSON records and index names, then removes only the two temporary collections.

The verified run matched all 4,212 courses and 13,934 skills. Archive sizes were 236,535 and 45,020,179 bytes respectively. The archives exclude people, password hashes, teams, invitations and synchronization events. They are catalogue snapshots, not a complete backup of user activity. Do not publish a dump without reviewing its contents and source permissions.

For a new demonstration database use the application importer to create MongoDB documents, events and graph nodes together. A direct restore of only the two catalogues lacks events. Reconciliation alone cannot rebuild those nodes. A complete operational recovery requires a consistent private backup of all six MongoDB collections, including retained events, from a common restore point. Restore into an empty isolated environment with writers stopped. Start a single worker, use an empty graph and queue reconciliation. Verify IDs, versions, edge counts and outstanding events before cutover. This full operational restore has not been tested.

## Submission

The project repository is [Abdulla-kamal/UniPiMate](https://github.com/Abdulla-kamal/UniPiMate). Changes are local until the team approves publication. Review repository history for previously tracked secrets and rotate any exposed credentials before distributing artifacts. Keep real credentials, private backups, student data and runtime logs outside Git. Only the designated team member submits the final report through Classroom. Record the actual lab results in the report before submission.
