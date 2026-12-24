// Run with mongosh through tools/benchmark.ps1. Never modify application collections.
// Generate an isolated database name and refuse to reuse a nonempty database.
const name = "unipimate_benchmark_" + new ObjectId().toHexString();
const bench = db.getSiblingDB(name);
if (!/^unipimate_benchmark_[a-f0-9]{24}$/.test(bench.getName()) || bench.getCollectionNames().length) {
    throw Error("Benchmark requires a fresh database");
}

// Generate repeatable profiles with a mix of courses, skills and account states.
function student(i) {
    return {
        _id: "student-" + i, email: "student-" + i + "@example.invalid",
        role: "STUDENT", status: i % 23 === 0 ? "SUSPENDED" : "ACTIVE",
        courseIds: ["course-" + (i % 500)], skillIds: ["skill-" + (i % 20)],
        languages: ["it"]
    };
}

// Spread historical invitations across senders, recipients, teams and creation times.
function invitation(i) {
    return {
        _id: "invitation-" + i, senderId: "student-" + (i % 3000),
        recipientId: "student-" + (i % 7001), groupId: "group-" + (i % 2200),
        candidateId: "student-" + (i % 7001), status: "REJECTED",
        type: "INVITATION", createdAt: new Date(1700000000000 + i * 1000)
    };
}

// Insert 1,000 records per batch and wait for majority acknowledgement.
function insert(collection, generate, start, count) {
    for (let i = start; i < start + count; i += 1000) {
        const batch = Array.from({length: 1000}, (_, n) => generate(i + n));
        collection.insertMany(batch, {writeConcern: {w: "majority"}});
    }
}

// Use the middle timing so one slow sample has less influence.
function median(samples) {
    return samples.sort((a, b) => a - b)[Math.floor(samples.length / 2)];
}

// Collect the execution plan separately from the repeated timing samples.
function reads(query) {
    const plan = query().explain("executionStats").executionStats;
    const samples = [];
    // Warm up once, then average five reads per trial across nine trials.
    query().toArray();
    for (let trial = 0; trial < 9; trial++) {
        const start = Date.now();
        for (let i = 0; i < 5; i++) query().toArray();
        samples.push((Date.now() - start) / 5);
    }
    return {
        returned: plan.nReturned, documents: plan.totalDocsExamined, keys: plan.totalKeysExamined,
        medianMs: median(samples), plan: plan.executionStages
    };
}

// Compare the same queries and dataset before and after adding search indexes.
function experiment(collection, generate, count, indexes, queries) {
    insert(collection, generate, 0, count);
    const result = {};
    for (const stage of ["before", "after"]) {
        if (stage === "after") for (const index of indexes) collection.createIndex(index);
        const metrics = {};
        for (const key of Object.keys(queries)) metrics[key] = reads(queries[key]);
        // Measure five insertion batches to capture the extra cost of maintaining indexes.
        const timings = [];
        for (let i = 0; i < 5; i++) {
            const start = Date.now();
            insert(collection, generate, count + i * 1000, 1000);
            timings.push(Date.now() - start);
        }
        metrics.writeMedianMsPer1000 = median(timings);
        metrics.indexBytes = bench.runCommand({collStats: collection.getName()}).totalIndexSize;
        result[stage] = metrics;
        // Restore the original document count before measuring the next configuration.
        collection.deleteMany({_id: {$in: Array.from({length: 5000}, (_, n) => generate(count + n)._id)}});
    }
    return result;
}

try {
    const users = bench.users;
    const items = bench.invitations;
    // Keep the business uniqueness constraints in both configurations.
    users.createIndex({email: 1}, {unique: true});
    items.createIndex({groupId: 1, candidateId: 1}, {unique: true, partialFilterExpression: {status: "PENDING"}});
    const result = {synthetic: true, mongodb: db.version(), date: new Date(), students: 30000, invitations: 60000};
    // Measure the first page of eligible classmates in a shared course.
    result.profiles = experiment(users, student, result.students, [{courseIds: 1, status: 1}], {
        discovery: () => users.find({_id: {$ne: "student-9"}, courseIds: {$in: ["course-9"]}, status: "ACTIVE", role: "STUDENT",
            "languages.0": {$exists: true}, "skillIds.0": {$exists: true}}).sort({_id: 1}).limit(20)
    });
    // Measure personal invitation history and a single team's interactions separately.
    result.history = experiment(items, invitation, result.invitations, [
        {senderId: 1, createdAt: -1, _id: 1}, {recipientId: 1, createdAt: -1, _id: 1}, {groupId: 1, status: 1}
    ], {
        personal: () => items.find({$or: [{senderId: "student-88"}, {recipientId: "student-88"}]})
            .sort({createdAt: -1, _id: 1}).limit(20),
        group: () => items.find({groupId: "group-62"})
    });
    print(JSON.stringify(result));
} finally {
    // Remove only the two generated collections. MongoDB releases the empty database.
    bench.users.drop();
    bench.invitations.drop();
}
// Suppress the value of the last mongosh command in the JSON report.
void 0;
