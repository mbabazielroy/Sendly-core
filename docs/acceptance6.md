# Pre-run criteria
Use the V8 benchmark distribution, 12 warm-up transfers and reads, four workers on one EUR pair and 200 measured writes. Keep every run. Compare 2516-journal scans. Targets are 200–500/s, median under 20 ms, p95 under 50 ms, p99 under 100 ms and full scan under 50 ms. Reject changes with divergent diagnostics, any unexpected error, balance, authorization or replay violation. Treat small samples as exploratory. Independent workloads and fixture creation are separate.

## Phase 6

Post-run disposition. Comparable scan met target, contended transfer targets missed. Clean and duplicate-audit diagnostics agreed. Recovery, migration and contention fixtures passed within tested scope. Full tracing, endurance, external settlement, shared sessions and online rebuild lack acceptance evidence. See [matrix](phase6.md).
