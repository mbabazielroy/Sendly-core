"""Convert OSV --all-packages JSON into a minimal CycloneDX component inventory."""

import json, sys
from pathlib import Path

root = Path(__file__).resolve().parents[1] / "docs"


def scan(path):
    data = json.loads(Path(path).read_text())
    packages = [p for g in data["results"] for p in g["packages"]]
    vulns = sorted({v["id"] for p in packages for v in p.get("vulnerabilities", [])})
    return packages, dict(entries=len(packages), advisories=vulns)


_, before = scan(sys.argv[1])
entries, after = scan(sys.argv[2])
components = []
for entry in entries:
    p = entry["package"]
    components.append(
        {
            "type": "library",
            "name": p.get("os_package_name", p["name"]),
            "version": p["version"],
            "group": p["ecosystem"],
        }
    )
(root / "image-scan.json").write_text(
    json.dumps(dict(before=before, after=after), indent=2) + "\n"
)
(root / "image.cdx.json").write_text(
    json.dumps(
        dict(
            bomFormat="CycloneDX", specVersion="1.5", version=1, components=components
        ),
        indent=2,
    )
    + "\n"
)
