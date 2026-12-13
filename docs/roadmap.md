# Development roadmap

| Stage | Deliverable | Exit check |
| --- | --- | --- |
| 1 ✓ | Currency catalog, wallet schema, local stack and CI | Build image and verify API against PostgreSQL |
| 2 reviewed locally | Authentication, roles, ownership FK, wallet creation, audit trail and OpenAPI | Anonymous and cross-user access denied, duplicate creation tested |
| 3 verified locally | Exact money type, ledger, simulated issuance and atomic transfers | Every journal balances, failures roll back, no customer overdrafts |
| 4 verified locally | Full reversals, gross budgets, safety modes, automated reconciliation and metrics | Review [evidence and limitations](phase4.md) |
| 5 | Recovery reassignment, policy review and simulated fraud rules | Seeded discrepancies detected and decisions auditable |
| 6 | Metrics, tracing, alerts and reproducible benchmarks | Publish workload, hardware, throughput, latency percentiles and invariant checks |
| 7 | Delivery automation to an isolated simulation environment | Scan images, validate migrations and rehearse rollback |

Transfers are confined to the isolated simulation. Keep the entire lab private. No stage includes real funds.
