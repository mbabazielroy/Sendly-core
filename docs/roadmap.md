# Development roadmap

| Stage | Deliverable | Exit check |
| --- | --- | --- |
| 1 ✓ | Currency catalog, wallet schema, local stack and CI | Build image and verify API against PostgreSQL |
| 2 reviewed locally | Authentication, roles, ownership FK, wallet creation, audit trail and OpenAPI | Anonymous and cross-user access denied, duplicate creation tested |
| 3 verified locally | Exact money type, ledger, simulated issuance and atomic transfers | Every journal balances, failures roll back, no customer overdrafts |
| 4 verified locally | Full reversals, gross budgets, safety modes, automated reconciliation and metrics | Review [evidence and limitations](phase4.md) |
| 5 partial | Governance, holds and risk verified. Provider protocol lab only | [Acceptance and remaining work](phase5.md) |
| 6 partial | [Reconciliation, cursor recovery, worker fencing and performance evidence](phase6.md) | Preserve accounting equivalence before connecting settlement |
| 7 | Private staging only with budget approval, PITR rehearsal and portfolio publication | Scan images, validate migrations and rehearse rollback |

Transfers are confined to the isolated simulation. Keep the entire lab private. No stage includes real funds.

## Phase 7

Local-only v1.0.0-rc.1 proposed. Before any commercial track require explicit ownership, licensing, security, regulatory and budget decisions. See [research boundary](phase7.md).
