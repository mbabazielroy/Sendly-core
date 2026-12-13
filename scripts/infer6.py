"""Offline single-threaded inference cost, with previously selected test sets."""

import json, time, pathlib
import risk_ml as ml

results = {}
for name, model in ml.models.items():
    if model is None:
        continue
    x, y, *_ = ml.sets["test"]
    model.predict_proba(x)
    times = []
    for _ in range(30):
        t = time.perf_counter_ns()
        model.predict_proba(x)
        times.append((time.perf_counter_ns() - t) / 1e6)
    results[name] = dict(rows=len(x), positive=int(y.sum()), batch_ms=times)
(
    pathlib.Path(__file__).resolve().parents[1] / "docs/evidence/inference.json"
).write_text(json.dumps(results, indent=1) + "\n")
