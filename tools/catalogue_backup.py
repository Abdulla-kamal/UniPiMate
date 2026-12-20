"""Back up the two local catalogue collections and verify them in a fresh temporary database."""
import json
import subprocess
import uuid
from datetime import datetime, timezone
from pathlib import Path

DOCKER = ["docker", "compose", "exec", "-T", "mongo1"]
URI = "mongodb://mongo1:27017,mongo2:27018,mongo3:27019/?replicaSet=rs0"
COLLECTIONS = ("courses", "skills")


def query(script):
    result = subprocess.run(DOCKER + ["mongosh", "--quiet", "--norc", URI, "--eval", script],
                            check=True, stdout=subprocess.PIPE, text=True)
    return json.loads(result.stdout.strip())


def main():
    directory = Path("data/local/backups") / datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%SZ")
    directory.mkdir(parents=True)
    temporary = "unipimate_restore_" + uuid.uuid4().hex
    check = f'const copy = db.getSiblingDB("{temporary}");\n'
    if query(check + "print(JSON.stringify(copy.getCollectionNames()))"):
        raise RuntimeError("Restore requires an empty database")
    for name in COLLECTIONS:
        archive = directory / (name + ".archive.gz")
        with archive.open("xb") as output:
            subprocess.run(DOCKER + ["mongodump", "--uri=" + URI, "--db=unipimate",
                                    "--collection=" + name, "--gzip", "--archive", "--quiet"],
                           stdout=output, check=True)
    try:
        for name in COLLECTIONS:
            archive = directory / (name + ".archive.gz")
            with archive.open("rb") as source:
                subprocess.run(DOCKER + ["mongorestore", "--uri=" + URI, "--archive", "--gzip",
                                         "--nsInclude=unipimate." + name, "--nsFrom=unipimate." + name,
                                         "--nsTo=" + temporary + "." + name, "--stopOnError", "--quiet"],
                               stdin=source, check=True)
            count = query(check + f'const name = "{name}";\n' + """
                const original = db.getSiblingDB("unipimate").getCollection(name);
                const restored = copy.getCollection(name);
                const a = original.find().sort({_id:1});
                const b = restored.find().sort({_id:1});
                let count = 0;
                while (a.hasNext()) {
                    if (!b.hasNext() || EJSON.stringify(a.next(), {relaxed:false}) !==
                        EJSON.stringify(b.next(), {relaxed:false})) throw Error("Different documents");
                    count++;
                }
                if (!count || b.hasNext()) throw Error("Unexpected document count");
                const indexes = c => c.getIndexes().map(i => i.name).sort().join(",");
                if (indexes(original) !== indexes(restored)) throw Error("Different index names");
                print(JSON.stringify(count));
            """)
            print(archive, archive.stat().st_size, "bytes,", count, "documents matched", flush=True)
    finally:
        query(check + """
            if (!/^unipimate_restore_[a-f0-9]{32}$/.test(copy.getName())) throw Error("Unsafe name");
            for (const name of ["courses","skills"]) {
                if (copy.getCollectionNames().includes(name)) copy.getCollection(name).drop();
            }
            print(JSON.stringify(copy.getCollectionNames().length));
        """)


if __name__ == "__main__":
    main()
