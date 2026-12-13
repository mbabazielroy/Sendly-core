# Simulated accounting specification

The reporting entity is Sendly. Each currency is a separate book. A wallet is a claim held by the customer and owed by the simulated platform. All entries are fictional. No bank deposits, money movement or redeemable claims exist.

## Chart and signs

| Classification | Normal side | Increase | Use |
|---|---|---|---|
| ASSET | Debit | Positive | Platform SIM_RESERVE per supported currency |
| LIABILITY | Credit | Negative | One account for each customer wallet |
| EQUITY | Credit | Negative | Reserved for platform capital |
| REVENUE | Credit | Negative | Reserved for earned fees |
| EXPENSE | Debit | Positive | Reserved for platform costs |

The last three classifications are valid schema categories with no current posting route. The four simulation reserves model assumed external backing. Funding records an assumed inflow and the corresponding customer obligation. There is no external verification of this backing. Only an active administrator may issue up to 10,000,000 minor units per successful funding operation. The simulation has no cumulative or daily cap. Active owners may transfer up to 1,000,000 minor units between distinct active wallets in one currency.

## Worked example

| Journal | Debit | Credit | Signed sum |
|---|---|---|---:|
| Simulate USD 125.75 deposit | USD reserve +12575 | Customer A liability −12575 | 0 |
| Send USD 25.25 | A liability +2525 | B liability −2525 | 0 |

Reserve debit balance remains 12575. A's signed liability is −10050 and B's is −2525. Display the negation of each liability sum. An empty wallet uses zero. A transfer changes the distribution of obligations without affecting reserve assets or aggregate customer value. JPY 100 uses 100 units and KWD 1.005 uses 1005. Never sum different currencies.

## Ledger schema

See [V3](../backend/src/main/resources/db/migration/V3__ledger.sql) and [V4](../backend/src/main/resources/db/migration/V4__receipt_projection.sql).

```mermaid
erDiagram
 MEMBER ||--o{ JOURNAL : authorizes
 MEMBER ||--o{ WALLET : owns
 WALLET o|--|| LEDGER_ACCOUNT : identifies
 LEDGER_ACCOUNT ||--o{ POSTING : records
 JOURNAL ||--|{ POSTING : contains
 CURRENCY ||--o{ LEDGER_ACCOUNT : denominates
 JOURNAL {
   uuid id PK
   uuid actor FK
   text category
   uuid client_key
   uuid request_id UK
   uuid source FK
   uuid destination FK
   text currency
   bigint amount
   timestamptz posted_at
 }
 LEDGER_ACCOUNT {
   uuid id PK
   text currency FK
   text classification
   uuid wallet_id UK
   text platform_code
 }
 POSTING {
   uuid id PK
   uuid journal_id FK
   uuid account_id FK
   text currency
   bigint signed_minor
 }
```

V3 backfills existing wallets and installs the wallet insert trigger. Each journal has exactly two lines under the current protocol. The source is null for funding. The journal ID is the public transaction reference. The audit target links to that ID, and the request ID ties the original HTTP request to the event. Replays receive a fresh HTTP request header but retain the original receipt. posted_at records insertion time, not a global commit sequence.

## Invariant catalogue

| Invariant | Primary enforcement | Independent check |
|---|---|---|
| Positive exact amount, immutable currency scale | String parser, Money, BIGINT, operation bounds, scale trigger | Decimal round trips and boundary tests |
| Existing accounts and one currency | Composite FKs on account and journal plus wallet link | Currency rejection test |
| Complete journal, debit and credit, correct accounts | Deferred triggers on both journal and posting INSERT. Group by currency, require two rows, zero sum and exact direction and amount | Reconciliation checks lines independently |
| Immutable history | No table grants to web login. UPDATE and DELETE triggers. Extra lines fail at commit | Role probe and owner negative tests |
| No negative or overflowing wallet | Ordered locks, fresh balance read, NUMERIC sum and deferred range test | Reference model and reconciliation |
| Single effect for committed key | Transaction-scoped advisory lock and unique actor/category/key | Concurrent retry and browser lost-response tests |
| No partial success | One transaction includes journal, postings and audit insert | Three injected failure stages |
| Authorized owner or issuer | Spring route and actor, DB role, revision and membership checks | Cross-account, stale actor and role tests |
| Reserve equals obligations | Restricted posting shapes and immutable accounts | Per-currency totals in reconciliation |

The operator can run `docker compose exec -T db psql -U sendly -v ON_ERROR_STOP=1 <scripts/reconcile.sql`. This reads a repeatable snapshot. Empty output means no listed discrepancy. Investigate exceptions and preserve evidence. V6 adds scheduled checks. No automatic repair or external reserve verification. Retain journal-linked events alongside the journal.

## Additional invariants from V5

Each REVERSAL has one eligible original, one case and exactly the inverse lines in the same currency. Gross funding is never refunded. BLOCKED has no resolution journal. See [worked examples and enforcement](phase4.md) and [approval semantics](recovery-design.md).

## Availability invariant

V8 spendable computes posted balance less live source reservations. The issue, transfer, compensation and review protocols must preserve available >= 0. RELEASE and expiry never journal. CONSUME and post commit together. See [the detailed example and deferred settlement chart](phase5.md).

## Phase 6

Projection data has zero admission authority. The independent checker sums signed posting lines, compares inverse journals, reconstructs live holds and rejects negative available balances. Unverified provider settlement and FX must produce no customer journals. See [Phase 6](phase6.md).
