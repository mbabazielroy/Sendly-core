# Architecture and data model

## Running today

React → same-origin Spring MVC → CurrencyCatalog → JdbcCurrencyCatalog → PostgreSQL 17.

Spring serves the built UI and exposes health. The catalog interface isolates the query from HTTP. A separate service would currently forward a single call. Add application services when rules or transaction boundaries appear.

Flyway V1 creates currency(code PK, minor_digits) and wallet(id UUID PK, owner_id UUID, currency_code FK, created_at). One owner can have one wallet per supported currency. Currency precision is constrained to 0–4. Owner IDs are placeholders until the identity migration adds a foreign key. No wallet API exists. Treat precision as immutable once postings exist. A scale change would reinterpret historical amounts.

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

Compose binds to loopback. The development database user owns the schema and has elevated privileges. Separate migration and runtime roles before shared deployment. Add TLS, secret management, access controls and log redaction before exposing private data.
