# Transaction coordination and failure modes

## Lifecycle

```mermaid
sequenceDiagram
 participant UI as Browser
 participant API as Spring
 participant PG as PostgreSQL
 UI->>API: Confirm payload with CSRF token and Idempotency-Key
 API->>API: Authenticate and validate typed input
 API->>PG: Begin READ COMMITTED and call post_simulation
 PG->>PG: Serialize key and lock members in UUID order
 alt Matching committed request
 PG-->>API: Original journal UUID
 else New intent
 PG->>PG: Lock wallets and accounts, validate and sum
 PG->>PG: Insert journal, debit, credit and audit
 PG-->>API: New journal UUID
 end
 API->>PG: Commit and run deferred checks
 PG-->>API: Commit acknowledged
 API->>PG: Read authorized receipt
 API-->>UI: 200 with original reference
```

Only committed rows are visible. There is no editable pending state. A rejected intent has no journal and no reserved key. Successful journals have no mutable status. A future reversal must be an independently authorized compensating journal.

## Lock protocol

One operation per Spring TransactionTemplate transaction. Wait up to three seconds per lock. Stable order applies within each group.

1. Acquire pg_advisory_xact_lock on a 64-bit hash of actor, category and UUID key. A collision causes contention only. The unique tuple uses the original values.
2. Take member FOR SHARE locks for actor and both owners in ascending UUID order. Recheck active actor, revision and funding role. Look up a previous commit. Successful replays do not spend again, even after wallet suspension. Account revocation still blocks access.
3. Take wallet FOR UPDATE locks in ascending UUID order. Validate current owner, availability, currency and status. Member and wallet status writes conflict with these locks. AdminGuard locks administrator and target members in UUID order before account status updates. Wallet status changes lock administrator before wallet. A change that wins the lock forces a later posting to revalidate. A posting that wins can finish first.
4. Lock ledger accounts FOR UPDATE by ascending UUID. The reserve can serialize funding in one currency. Opposite transfers choose the same order. Read balances in a subsequent statement inside a volatile PL/pgSQL function at READ COMMITTED so a waiter sees the previous commit.
5. Insert only after validation. Commit releases all locks. The database rejects execution at another isolation level. A repeatable snapshot predating a wait could miss a prior debit.

SERIALIZABLE could detect more conflicts at the cost of more retries. Optimistic concurrency would need a versioned aggregate updated on every posting. Direct ledger aggregation avoids projection drift at the cost of reads proportional to account history. Benchmark before caching. Offset pagination uses timestamp and UUID ordering and may shift during concurrent inserts.

## Idempotency contract

The caller generates a random UUID for each confirmed intent. The scope is the authenticated member and operation. The canonical fingerprint is a typed tuple of source UUID or null, destination UUID, currency code and exact BIGINT units. JSON order and whitespace do not participate. The complete tuple avoids digest collisions. The same key and tuple returns the original receipt. A different valid tuple returns 409 KEY_CONFLICT. Independent actors and categories have independent keys. Invalid inputs may fail validation first.

The journal is also the idempotency record. There is no expiration or cleanup job. Any archive must retain queryable unique keys, fingerprints and receipt references forever. A failed transaction reserves nothing. Browser sessionStorage holds the unresolved intent and key by member in that tab. It contains wallet IDs and simulated amounts, never credentials. Closing the tab or clearing site data can lose it. Inspect history before creating any replacement intent. A new key can authorize another payment.

| Failure | Result and recovery |
|---|---|
| Bad CSRF, missing identity, stale revision | Reject before mutation. Sign in again when required. |
| Unknown or foreign source, unavailable destination | Generic 404. No balances or identity returned. |
| Amount, self-transfer, currency or source status invalid | 400. Correct the intent. |
| Insufficient funds | 409, no journal. No automatic resubmission. |
| Deadlock 40P01, serialization 40001 or lock timeout 55P03 | Up to three fresh attempts for known aborts. Then 503 RETRY_SAME_KEY. No automatic retry for arbitrary connection errors. |
| Journal, posting, audit or deferred check fails | Roll back entire write. No success response. |
| Connection lost or receipt fetch fails after commit | Outcome uncertain. Submit the same key and payload. The browser tests this across reload. |
| Database owner compromise | Application guards are insufficient. Isolate credentials, preserve snapshots, investigate and reconcile. |

## Recovery extension

The Phase 3 sequence above now takes a shared gate immediately after the advisory key. Reversal additionally locks the case before members. Issuance locks currency last. See [global order](recovery-design.md). A BLOCKED result reserves a case execution key even though it has no journal. Reuse that key. See [failure experiments](phase4.md).

## V8 admission

Read the [global order and permanent decision contract](phase5.md). Use the scoped public procedures. A risk review or rejection persists an instruction even without a journal. Replaying a reviewed key cannot reserve twice. Reversal execution now requires an unexpired approval or existing committed replay.
