"""Summaries of the predeclared runs. The repeat unit is the entire run."""

import json, statistics as s, math, pathlib

d = pathlib.Path(__file__).resolve().parents[1] / "docs/evidence"
for cohort in ["base", "after"]:
    rows = []
    for i in range(1, 4):
        p = d / (cohort + str(i))
        result = json.loads((p / "result.json").read_text())
        m = {r["label"]: r for r in result["measurements"]}
        assert result["journals"] == 2516 and not any(r["errors"] for r in m.values())
        transfer = m["concurrent transfers"]
        stats = [
            list(map(int, [a, b, c]))
            for a, _, b, c in (
                line.split() for line in (p / "resources").read_text().splitlines()
            )
        ]
        cpu = (stats[-1][1] - stats[0][1]) / 20000 / (stats[-1][0] - stats[0][0])
        row = (
            [transfer[k] for k in ("per_second", "median_ms", "p95_ms", "p99_ms")]
            + [
                m[k]["median_ms"]
                for k in ("reconcile", "transfer-100", "transfer-500", "transfer-2000")
            ]
            + [cpu, max(r[2] for r in stats) / 2**20]
        )
        print(p.name, *[round(a, 3) for a in row])
        rows.append(row)
    for metric in zip(*rows):
        print(
            "mean +/- half width",
            round(s.mean(metric), 3),
            round(4.30265 * s.stdev(metric) / math.sqrt(3), 3),
        )
