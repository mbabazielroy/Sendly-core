"""Produce compact image inventories and retain all OSV advisory matches."""

from pathlib import Path
import sys, json

out = Path(sys.argv[1])
out.mkdir(exist_ok=True)
for image in sys.argv[2:]:
    source = Path(image)
    data = json.loads(source.read_text())
    packages = [p for group in data["results"] for p in group["packages"]]
    if not packages:
        raise ValueError("missing inventory")
    components = [
        dict(
            type="library",
            name=p["package"]["name"],
            version=p["package"]["version"],
            group=p["package"]["ecosystem"],
        )
        for p in packages
    ]
    matches = [
        dict(package=p["package"], ids=[v["id"] for v in p["vulnerabilities"]])
        for p in packages
        if p.get("vulnerabilities")
    ]
    print(source.stem, len(components), "components", len(matches), "matched packages")
    (out / (source.stem + ".cdx.json")).write_text(
        json.dumps(
            dict(
                bomFormat="CycloneDX",
                specVersion="1.5",
                version=1,
                components=components,
            ),
            indent=2,
        )
        + "\n"
    )
    (out / (source.stem + ".matches.json")).write_text(
        json.dumps(matches, indent=2) + "\n"
    )
