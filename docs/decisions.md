# Engineering decisions

## 001 · Modular monolith — accepted

One deployable Spring Boot process and one database keep posting, deduplication and auditing inside a local transaction. Modules share scaling and release cycles. Revisit service separation only with measured operational needs.

## 002 · Exact amounts — accepted

Store integer minor units with currency metadata. BIGINT bounds the range, so use checked Java arithmetic and reject overflow. JavaScript BigInt preserves values past 2^53. Rates and rounding policy require a separate decision before FX support.

## 003 · PostgreSQL coordination — planned

Unique constraints and row locks serialize conflicting writes. A busy account can limit throughput. Benchmark contention before adding projections or caching. Redis introduces invalidation and lock expiry risks. Kafka adds delivery and ordering concerns. Consider an outbox and broker when independent consumers require durable asynchronous delivery.

## 004 · Direct JDBC and Flyway — accepted

Explicit SQL makes constraints and future locking queries reviewable. The cost is manual mapping and PostgreSQL-specific tests. CI uses PostgreSQL to exercise the same constraints as local development.

## 005 · Same-origin server sessions — accepted

A first-party browser can use a short opaque cookie and Spring's session repository. Logout invalidates server state, and checking the account revision on each request revokes other sessions after credential or status changes. This costs one query per authenticated request. Restarts sign everybody out. Horizontal growth would require shared sessions or sticky routing and a revocation design.

Bearer tokens suit independent clients and reduce session storage. A stolen token can be replayed until expiry. Early revocation, key rotation and refresh workflows add operational responsibilities. Web storage exposes tokens to injected scripts. Putting tokens in cookies still requires CSRF protection. Reconsider for mobile clients. Keep cookies HttpOnly, validate CSRF and deny cross-origin access.

## 006 · Passwords and failure handling — accepted

Use Spring bcrypt at cost 12. Reject input above the bcrypt byte limit before hashing or matching. Per-hash salts are supplied by the library. Argon2id offers memory hardness but needs additional provider and memory tuning. Measure cost on target hardware before exposure. Generic responses, dummy verification and an atomic per-source window reduce enumeration and guessing. Neither mechanism proves mailbox ownership.

## 007 · Owner-scoped resources — accepted

Authenticate at the filter chain, then pass the actor to the service. The unique database index handles contention even if both callers see an available currency. A missing wallet and a foreign wallet return the same error. Status transitions are administrative actions. The owner can inspect suspended wallets. The API has no balance setter.

## 008 · Migration and audit privileges — accepted

The owner runs Flyway separately. The app can insert security events but cannot rewrite them or grant a role. Successful mutations share a transaction with their audit event. Auth failures and denials use standalone inserts. Failure to write an event can block an operation. A future independent sink should address owner tampering and alert on ingestion failure.

## 009 · Signed 64-bit units and wider sums

Use signed long and BIGINT for individual postings. The currency-specific scale makes them lossless and simple to index. Reject rather than round excess precision. Limit funding to ten million and transfers to one billion minor units. These are simulator policy choices. Use Math.addExact and subtractExact in Money. BigInteger or unrestricted NUMERIC would avoid fixed-range constraints but increase implementation and interoperability costs. PostgreSQL widens SUM and the procedure checks the resulting wallet range. Browser conversions use BigInt and string transport.

## 010 · Controlled procedure and deferred validation

Only a controlled, least-privilege function writes accounting rows. A two-line journal captures the entire current economic operation. Deferred triggers allow both rows to arrive before validation. This increases PostgreSQL coupling and validation cost while protecting against application mistakes. Supporting multi-leg fees or FX requires a new reviewed posting shape.

## 011 · Locks and permanent replay

Use READ COMMITTED, ordered row locks and a fresh statement after waiting. Keep permanent typed request fields and a unique key on the journal. This avoids a cache or expiring duplicate-prevention record. Serialization and optimistic alternatives, retry policy and scale trade-offs are described in [transactions](transactions.md).

## Phase 4 decisions

1. Append inverse journals under two independent administrator identities. Reject partial compensation until remaining-amount serialization is designed. This preserves evidence at the cost of unresolved cases.
2. Serialize gross issuance by currency. Net caps would permit recycling. Full scans favor auditability over high-volume throughput.
3. Coordinate through a shared admission row and a separate advisory scan lock. This keeps one service but needs spare pool capacity. Preserve historical reads and require evidence for reopening.
4. Keep private Micrometer metrics and defer external collectors. See [alternatives, trade-offs and measurements](phase4.md).

## Phase 5

- Use an immutable instruction and event-derived reservation to avoid creating accounting movements for pending review. Accept higher read cost and profile it.
- Retain scoped administrator capabilities and require two identities for policy and restoration. Revocation can strand work until reassignment or expiry.
- Keep the signed delivery simulator on PostgreSQL and in isolated databases. Defer a broker until there is measured queue pressure. No provider financial effects until verified settlement accounting.
- Use deterministic rules for authority. Keep statistical classification offline because the generated labels cannot establish external validity.

## Phase 6

Accept function-local JIT control based on paired plans. Reject additional covering index for now. Keep availability ledger-derived, route sessions locally in the test and fence acknowledgements with owner and attempt. Defer distributed stores until measured. See [trade-offs](phase6.md).

## Phase 7

Keep direct admission, PostgreSQL and node-local sessions. Use distinct SQL logins for threshold control and keep global policies backward compatible. Remove the unused startup helper from the active filesystem. Provide a provider-free Terraform design only. See [audit](audit7.md).
