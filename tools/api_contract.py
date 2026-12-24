"""After mvnw verify, compare successful HTTP requests with the generated OpenAPI contract."""
import json
import re
from pathlib import Path

target = Path("target")
spec = json.loads((target / "openapi.json").read_text(encoding="utf-8"))
# Collect the successful routes recorded by each HTTP test suite.
tested = set()
for suite in ["CoreApiTests", "AnalyticsApiTests", "GraphApiTests", "health"]:
    tested.update((target / (suite + ".routes")).read_text(encoding="utf-8").splitlines())

# Normalize path variable names so different ID labels compare as the same route.
documented = set()
for route, operations in spec["paths"].items():
    for method in operations:
        documented.add(method.upper() + " " + re.sub(r"{[^}]+}", "{id}", route))

# Report missing tests and undocumented routes before publishing the contract.
if not documented or documented != tested:
    raise SystemExit(f"No success recorded: {documented - tested}\nUndocumented: {tested - documented}")
print(f"{len(tested)} of {len(documented)} operations have successful HTTP tests")
# Save the generated OpenAPI document only after the two sets match.
Path("docs/openapi.json").write_text(json.dumps(spec, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
