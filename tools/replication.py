"""Opt-in local rs0 fault test. Run from the repository root with other writers idle."""
import argparse
import json
import subprocess
import time
import uuid
from datetime import datetime, timezone
from pathlib import Path

PORTS = {"mongo1": 27017, "mongo2": 27018, "mongo3": 27019}
DATABASE = "unipimate_probe_" + uuid.uuid4().hex
REPORT = {"utc": datetime.now(timezone.utc).isoformat()}


# Run a local Compose command with a timeout and stop on command failure.
def docker(*args):
    return subprocess.run(["docker", "compose", *args], check=True, timeout=60,
                          stdout=subprocess.PIPE, text=True).stdout.strip()


# Connect directly to one member to observe its own state without automatic retries.
def mongo(service, script):
    uri = (f"mongodb://127.0.0.1:{PORTS[service]}/{DATABASE}?directConnection=true"
           "&serverSelectionTimeoutMS=4000&retryWrites=false&readPreference=secondaryPreferred")
    result = docker("exec", "-T", service, "mongosh", "--quiet", "--norc", uri, "--eval", script)
    return json.loads(result.splitlines()[-1])


# Identify the primary only after confirming all three expected voters are healthy.
def healthy_primary():
    status = mongo("mongo1", """
        const s = rs.status();
        print(JSON.stringify({name:s.set, members:s.members.map(m => [m.name,m.health,m.stateStr]),
                              votes:rs.conf().members.map(m => m.votes)}));
    """)
    expected = {f"{host}:{port}" for host, port in PORTS.items()}
    members = status["members"]
    if (status["name"] != "rs0" or status["votes"] != [1, 1, 1]
            or {m[0] for m in members if m[1] == 1} != expected
            or sorted(m[2] for m in members) != ["PRIMARY", "SECONDARY", "SECONDARY"]):
        raise RuntimeError("Expected three healthy voting members in local rs0")
    return next(m[0].split(":")[0] for m in members if m[2] == "PRIMARY")


# Measure elapsed milliseconds with a clock unaffected by wall-clock changes.
def elapsed(start):
    return round(1000 * (time.monotonic() - start))


# Pause the primary for an election, then a second voter to test quorum loss.
def experiment(first):
    secondaries = [host for host in PORTS if host != first]
    paused = []
    try:
        # Measure from completion of pause, including launch of the observing shell.
        paused.append(first)
        docker("pause", first)
        start = time.monotonic()
        result = mongo(secondaries[0], """
            const nodes = [db, new Mongo("mongodb://OTHER/?directConnection=true&retryWrites=false")
                                  .getDB(db.getName())];
            const start = Date.now();
            let leader;
            while (Date.now() - start < 35000) {
                leader = nodes.find(n => n.hello().isWritablePrimary);
                if (leader) break;
                sleep(100);
            }
            if (!leader) throw Error("No replacement primary");
            const elected = Date.now() - start;
            if (!leader.markers.findOne({_id:1})) throw Error("Lost acknowledged marker");
            const write = leader.markers.insertOne({_id:2}, {writeConcern:{w:"majority", wtimeout:5000}});
            if (!write.acknowledged) throw Error("No majority acknowledgement");
            print(JSON.stringify({primary:leader.hello().me.split(":")[0], pollMs:elected}));
        """.replace("OTHER", f"{secondaries[1]}:{PORTS[secondaries[1]]}"))
        REPORT["pauseToConfirmedWriteMs"] = elapsed(start)
        leader = result["primary"]
        # Accept a replacement only if it was one of the original secondary members.
        if leader not in secondaries:
            raise RuntimeError("Unexpected replacement primary")
        REPORT["replacementPrimary"] = leader
        REPORT["observedElectionPollMs"] = result["pollMs"]
        print("Majority write succeeded on", leader, flush=True)

        # Leave the replacement primary alone. Observe step-down before trying a write.
        other = next(host for host in secondaries if host != leader)
        paused.append(other)
        docker("pause", other)
        start = time.monotonic()
        minority = mongo(leader, """
            const start = Date.now();
            while (db.hello().isWritablePrimary && Date.now() - start < 35000) sleep(100);
            if (db.hello().isWritablePrimary) throw Error("No step-down observed");
            let code = 0;
            try {
                const r = db.runCommand({insert:"markers", documents:[{_id:3}],
                                         writeConcern:{w:"majority",wtimeout:2000}});
                code = r.code || 0;
            } catch (e) { code = e.code; }
            print(JSON.stringify({state:rs.status().myState, writeError:code}));
        """)
        REPORT["minorityProbeMs"] = elapsed(start)
        REPORT["minority"] = minority
        # Verify that the remaining member stepped down and refused the write.
        if minority["state"] != 2 or minority["writeError"] != 10107:
            raise RuntimeError(f"Unexpected minority result {minority}")
    finally:
        # Attempt both resumes even if either command fails.
        for service in reversed(paused):
            try:
                docker("unpause", service)
            except subprocess.SubprocessError:
                print("Check docker compose unpause", service, flush=True)


# Run a health check by default. Interrupt local writes only with the explicit flag.
def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pause-local-rs0", action="store_true", help="temporarily interrupt local writes")
    args = parser.parse_args()
    first = healthy_primary()
    print("Healthy local rs0 primary", first, flush=True)
    if not args.pause_local_rs0:
        return
    REPORT["initialPrimary"] = first
    # Write a majority-acknowledged marker before pausing any member.
    if not mongo(first, """
        if (db.getCollectionNames().length) throw Error("Probe database must be empty");
        print(JSON.stringify(db.markers.insertOne({_id:1},
            {writeConcern:{w:"majority",wtimeout:5000}}).acknowledged));
    """):
        raise RuntimeError("Initial write failed")
    try:
        experiment(first)
    finally:
        # Wait for all three members to recover even if part of the experiment failed.
        start = time.monotonic()
        while True:
            try:
                final = healthy_primary()
                break
            except (RuntimeError, subprocess.SubprocessError):
                if elapsed(start) > 60000:
                    raise RuntimeError("Check docker compose ps and resume paused rs0 services")
                time.sleep(1)
        REPORT["finalPrimary"] = final
        REPORT["resumeToHealthyMs"] = elapsed(start)
        # Read each member directly to check which acknowledged writes survived.
        REPORT["markers"] = {host: mongo(host, """
            print(JSON.stringify(db.markers.find().sort({_id:1}).toArray().map(m => m._id)));
        """) for host in PORTS}
        if not mongo(final, 'print(JSON.stringify(db.markers.drop()))'):
            raise RuntimeError("Probe cleanup failed for " + DATABASE)
    # Require both markers on every member before saving the report.
    if any(ids != [1, 2] for ids in REPORT["markers"].values()):
        raise RuntimeError("Unexpected replica contents")
    output = Path("target/replication.json")
    output.parent.mkdir(exist_ok=True)
    output.write_text(json.dumps(REPORT, indent=2) + "\n", encoding="utf-8")
    print(output.read_text(encoding="utf-8"))


if __name__ == "__main__":
    main()
