# Threat model

Assets include password hashes, session authority, wallet ownership and event history. Trust boundaries separate untrusted browsers from Spring, Spring from the database owner, and dependency publishers from CI. A privileged operator can change any lab data.

| Scenario | Control and evidence | Residual risk |
|---|---|---|
| Account probing or guessing | Same registration response, generic credential failure, dummy bcrypt work, PostgreSQL rate window. AccessTest checks known and unknown users. | No email proof. Registration followed by login can reveal prior ownership. Distributed sources bypass IP limits. |
| Session theft or fixation | HttpOnly, Strict cookie, replacement at login, idle and absolute expiry, revision checks. Browser and MockMvc exercise lifecycle. | Local HTTP, compromised browser and already running requests. |
| Cross-site writes | Spring CSRF, same-origin client, no CORS grant, CSP. Missing token rejected. | Script injection on the same origin can act as the user. |
| Cross-user reads and role injection | Owner in SQL predicate, 404 on miss, role from database, strict DTOs, admin routes. AccessTest covers both role and ownership. | No independent PostgreSQL row-level security. |
| Concurrent duplicate wallets | UNIQUE and ON CONFLICT, two independent login sessions in test. | A retry receives conflict. Transfer idempotency remains a separate future requirement. |
| Value fabrication | Unknown fields rejected. No balance column or mutation endpoint. | Future posting service must reject suspended wallets inside the posting transaction. |
| Event tampering | Runtime INSERT only, transactionally coupled writes. | Compromised runtime can forge events, owner can remove them. |
| Resource exhaustion | Bounded page and password sizes, throttle before hashing. | Session creation, log flooding and distributed traffic require upstream limits. |
| Dependency substitution | SHA-pinned actions, digest-pinned images, checksum enforcement and lockfile. | Toolchain drift and shared trust in mirror checksums. |

Revisit for money movement, external exposure, additional clients, role delegation or multi-instance deployment. No penetration test or compliance certification is implied.

## Phase 3 changes

The original zero-balance assumption has been superseded. Browser-controlled input can specify only a source where applicable, destination, currency, amount and key. An authenticated actor and trusted operation type enter the function. Composite FKs, immutable signed postings and transaction locks replace any client-supplied balance. A failed or unauthorized lookup is opaque. Participants see counterparty wallet identifiers but no counterparty email, password or client key. A known active destination can still reveal currency or status through rejection behavior.

Duplicate delivery is addressed by permanent keys, with no guarantee against intentional fresh-key retries. Fixed-window login limits do not bound financial traffic. A malicious administrator could repeat issuance under new keys. V5 enforces gross budgets. Administrators can also raise them. Add policy review and alerts before shared use. A high-volume wallet can become a lock hotspot. Fake identities remain possible. See [review](phase2-review.md) and [failure analysis](transactions.md).

## Operational abuse

Dual control limits unilateral reversal. Collusion, duplicate identities and compromised service credentials can still defeat independence. Revision checks fail closed and can strand approved cases. Case notes are administrator-visible, so never paste secrets. Competing restrictions share a gate with posting. A completed clean scan is point-in-time evidence. A database owner can subvert checks. Alert on interrupted runs and unusual policy changes. Limit connections and scan frequency at the trusted edge. See [independent findings](phase3-review.md).

## Phase 5

Threats include repeated fresh keys, stale scopes, operator collusion, investigator loss, signed replay, sequence gaps, model leakage and resource saturation. Actor admission locking, retained keys, owner-managed scopes, gated consumption, authenticated test messages and offline-only inference limit impact. Shared credentials, broad administrative visibility, in-memory provider keys and unbounded history remain risks. See [review](phase4-audit.md) and [controls](phase5.md).

## Phase 6

A revoked investigator could strand work, a stale consumer could acknowledge a later attempt and another application node can lose session state. V9 checks current claim authority, the protocol lab fences every acknowledgement, and a lost session requires a new login. Cursor reads remain principal-bound. The service credential and unverified synthetic email remain material trust assumptions.

## Phase 7

V10 addresses stale revision reuse. A database administrator controls identity mapping and can alter DDL. The request credential still has sensitive account update permissions. Only isolated use is supported. See [residual risks](audit7.md).
