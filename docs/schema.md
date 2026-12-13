# PostgreSQL schema

Flyway [V1](../backend/src/main/resources/db/migration/V1__catalog_and_wallets.sql) creates currency and wallet. [V2](../backend/src/main/resources/db/migration/V2__identity.sql) adds member, status, ownership, audit and rate windows. Upgrades preserve existing constraints. V2 refuses unattributed legacy wallets.

```mermaid
erDiagram
  MEMBER ||--o{ WALLET : owns
  CURRENCY ||--o{ WALLET : denominates
  MEMBER {
    uuid id PK
    text email UK
    text password_hash
    text role
    text status
    bigint revision
    timestamptz created_at
  }
  WALLET {
    uuid id PK
    uuid owner_id FK
    text currency_code FK
    text status
    timestamptz created_at
  }
  CURRENCY {
    text code PK
    smallint minor_digits
  }
  SECURITY_EVENT {
    bigint id PK
    uuid request_id
    text action
    uuid actor
    uuid target
    timestamptz occurred_at
  }
  AUTH_WINDOW {
    inet source PK
    timestamptz started
    int attempts
  }
```

- Member email uniqueness applies after strip and lowercase. The application validates ASCII address syntax. The database checks normalized storage. A bcrypt format check is deliberately tied to cost 12. Migrate it before changing cost or algorithm.
- Wallet uniqueness covers (owner_id, currency_code) even during suspension. The paging index orders each owner's rows by creation time and UUID. There is no persisted balance. The API returns the negative sum of that liability’s signed postings, initially "0".
- Members start ACTIVE. Administrators can transition another account ACTIVE ↔ DISABLED. Both transitions invalidate earlier revisions. Wallets start ACTIVE and allow ACTIVE ↔ SUSPENDED by an administrator only. Both states remain readable by the owner. A repeated status, missing target or account self-change returns 409. Neither resource has a delete endpoint.
- Security event actor and target are soft references because anonymous events, unknown resources and different resource types are possible. No credential is stored there. The retention index covers occurred_at.
- The per-IP window uses one atomic upsert. Concurrent attempts share the same counter. The cleanup task runs every ten minutes.
- [Runtime grants](../scripts/runtime.sql) restrict column writes. The migration owner is required separately. Upgrade by forward migration after a tested backup. The previous application cannot enforce V2 ownership, so avoid reverting to it against populated data.

See [V3 and V4 ledger schema and ER diagram](accounting.md). The runtime has no direct read or mutation grants on journal, posting or ledger_account.

## V5 and V6

[ER diagram](phase4.md) and [state machine](recovery-design.md). The nullable journal.original and journal.recovery are individually unique. Rejected cases release the live-case slot. case_event retains prior decisions. issuance_policy versions remain immutable. financial_gate and issuance_lock serialize admission and gross usage. reconciliation_run owns finding rows with investigation notes. Apply runtime.sql after upgrading.

## V7 and V8

See the [ER diagram](phase5.md). V7 adds scopes, proposal, proposal_result, recovery_binding and recovery_case.approval_until. V8 adds risk_policy, risk_epoch, instruction, risk_event, risk_status and spendable. Active holds derive from immutable instruction rows with time and terminal-event predicates. Only a committed journal changes posted value. Reapply runtime.sql and explicitly provision scoped test administrators.

## Phase 6

V9 replaces assigned_once with claim_revision on (decision,actor,revision) for CLAIM. risk_event → latest claim → active_investigator joins current member authority → risk_status. review_risk locks the prior claimant with the participant set. finish_scan has local jit=off. No balance column added. The candidate table is confined to the lab.

## Phase 7

V10 extends risk_policy with nullable applies_to and adds policy_operator, threshold_request and threshold_decision. The membership trigger enforces monotonic revisions. No journal rewrite. See [entity relationships](phase7.md).
