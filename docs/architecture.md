# Architecture and data model

## Runtime

One non-root container serves built React assets and a Spring MVC API. PostgreSQL holds identity, wallets, catalog, security events and throttle windows. Browser sessions live in application memory. A separate startup mode runs Flyway with owner credentials and exits. The web process has a restricted login and Flyway disabled.

- The public catalog uses CurrencyCatalog and its JDBC adapter. AuthController and WalletController validate transport requests, with no caller-selected owner or role.
- SecurityConfig uses Spring Security filters for session context, request IDs, freshness, throttling, CSRF and route authorization. AuthController explicitly replaces and saves the session after credentials are verified. See [sequences](sequences.md).
- Identity and Wallets define use cases and transactions. Parameterized SQL lives in these services for now. Extract persistence ports before ledger rules span multiple aggregates. Domain calculations must stay independent of the framework.
- Member revisions protect subsequent requests. Creating a wallet takes a shared lock on the active member and checks revision again. A single conflict-aware insert plus a unique index arbitrates duplicate creation. Success and event commit together. Request IDs support diagnostics and confer no retry guarantees.
- Each new wallet exposes an exact integer string of zero. Owner-filtered reads return suspended wallets too. See [data model](schema.md) and [HTTP API](openapi.yaml).

## Planned ledger contract

| Relation | Key rules |
| --- | --- |
| principal | UUID key and unique authenticated subject. Derive caller from verified identity. |
| account | UUID, currency, kind and optional unique wallet reference. Include system clearing accounts so issuance always has a counterpart. |
| journal | UUID, actor, timestamp, optional unique reversal_of FK. Full reversals only initially. |
| posting | Journal FK, line number, account, currency and nonzero signed BIGINT minor units. Composite account/currency FK prevents mismatches. |
| request | Unique actor, operation and idempotency key together. Persist canonical request hash and outcome. |
| audit_event | Actor, action, target, timestamp, correlation ID and safe metadata. Restrict modification and retention. |

Debit is positive and credit negative. Customer wallets are liabilities, so available funds equal credits minus debits. For a USD 5.00 transfer debit the sender +500 and credit the recipient −500. Each journal must contain at least two distinct accounts and sum to zero per currency. Start with same-currency transfers. Reject excess precision and overflow. Return amounts as decimal integer strings.

1. Authenticate, authorize ownership and validate amount and currency. Claim the request key using a unique insert inside one database transaction. Replay the stored result for identical retries. Reject changed payloads with HTTP 409.
2. At READ COMMITTED lock affected account rows in stable UUID order. All writers must follow this protocol. Re-read committed balances in a subsequent statement under the locks, check funds and apply simulated risk rules.
3. Insert the journal, postings, audit event and request outcome together. Use a controlled posting function with restricted grants and deferred checks for complete, balanced journals. A row CHECK alone cannot validate sibling rows. Prohibit additions to finalized journals. Roll back on failure.
4. Reverse by posting negated lines under the same locks and checks. Preserve originals. Reconcile from a consistent snapshot, reporting imbalance, missing counterparts and projection drift without silently repairing history.

Before exposing mutations, test simultaneous retries, opposing transfers, overspending, crash rollback and duplicate reversals using separate PostgreSQL connections. None of these ledger guarantees are implemented yet.

## Security boundary

Compose binds to loopback. See [security policy](../SECURITY.md) for cookie, migration, operator and retention boundaries. The threat model identifies additional controls needed before shared use.
