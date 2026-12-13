# Architecture and data model

## Runtime

One non-root container serves built React assets and a Spring MVC API. PostgreSQL holds identity, wallets, catalog, security events and throttle windows. Browser sessions live in application memory. A separate startup mode runs Flyway with owner credentials and exits. The web process has a restricted login and Flyway disabled.

- The public catalog uses CurrencyCatalog and its JDBC adapter. AuthController and WalletController validate transport requests, with no caller-selected owner or role.
- SecurityConfig uses Spring Security filters for session context, request IDs, freshness, throttling, CSRF and route authorization. AuthController explicitly replaces and saves the session after credentials are verified. See [sequences](sequences.md).
- Identity and Wallets define use cases and transactions. Parameterized SQL lives in these services for now. Extract persistence ports before ledger rules span multiple aggregates. Domain calculations must stay independent of the framework.
- Member revisions protect subsequent requests. Creating a wallet takes a shared lock on the active member and checks revision again. A single conflict-aware insert plus a unique index arbitrates duplicate creation. Success and event commit together. Request IDs support diagnostics and confer no retry guarantees.
- Each new wallet exposes an exact integer string of zero. Owner-filtered reads return suspended wallets too. See [data model](schema.md) and [HTTP API](openapi.yaml).

## Posted ledger

FinancialWork wraps each controlled write and replay check in a fresh transaction. PostgreSQL owns serialization, authorization rechecks, constraints and commit-time validation. The HTTP controller reads receipts after commit. Views compute balances and restrict readable receipt fields. History is scoped to participants or the issuer. The design intentionally couples writes to PostgreSQL.

See [accounting](accounting.md), [locking and retries](transactions.md), [security](../SECURITY.md) and [threats](threat-model.md). See [Phase 4 diagrams and operational decisions](phase4.md) for linked reversals, scheduling and admission control.

## Phase 5

[Admission diagram, decision lifecycle and protocol sequence](phase5.md). post_simulation now binds each new funding or transfer to risk evidence. review_risk resolves a pending instruction in the database. The Python provider and classification labs remain separate from Spring.

## Phase 6

[Distributed lab and boundaries](phase6.md). Two application processes use one PostgreSQL writer. Local route affinity does not replicate sessions. Fencing, provider and projection tests run in disposable databases.

## Phase 7

The private overlay isolates the database on an internal network and publishes only the loopback port. Separate SQL threshold operators approve currency versions. See [architecture](phase7.md).
