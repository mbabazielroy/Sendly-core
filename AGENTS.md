# Sendly Core contributor rules

- Keep every workflow simulation-only. Never collect payment credentials or integrate payment rails. Use synthetic fixtures.
- Group Java code by capability under backend/src/main/java/io/sendly. Keep business rules independent of Spring and JDBC. Keep controllers thin and use parameterized SQL.
- Use integer minor units with checked arithmetic and explicit currency. Exchange integer strings with the browser and parse with BigInt. Never use floating point for money.
- Follow docs/architecture.md for posting invariants. A mutation needs authorization, failure-path tests and an explicit transaction boundary. Never edit an applied Flyway migration.
- Keep secrets out of commits and logs. Use only disposable development databases for tests. Follow README.md for setup, Maven verification and npm tests/build. Verify changes to packaging with Compose and check both GET routes.
- Record actual results, skipped checks and remaining risks in docs/progress.md. Update README, roadmap, architecture and decisions when contracts, scope or trade-offs change. Document workload and environment with any benchmark.

## Identity and wallet changes

- Read SECURITY.md and docs/schema.md. Use synthetic accounts, a separate sendly_test database and the README provisioning flow. Never pass migration credentials to the web runtime.
- Require Spring Security and server-derived owners. Preserve CSRF, lifecycle checks and revision revocation. Never include DTOs, passwords, tokens or cookies in diagnostics.
- Update docs/openapi.yaml alongside routes. Add successful and negative PostgreSQL tests, including contention for uniqueness changes. Keep the Playwright journey passing using normal credentials and browser CSRF.
- Run SpotBugs, npm audit, TypeScript, Vitest, image smoke checks and Chromium. Record dependency scanner scope. An automated accessibility scan cannot certify accessibility.

## Ledger

- Read docs/accounting.md and docs/transactions.md before changing SQL or financial API contracts. Preserve permanent keys, ordered locks and atomic journal, posting and audit commits.
- Keep controller flags closed outside simulation. Require amount strings, CSRF and authenticated actors. Never add a direct balance update or a public posting endpoint.
- Use disposable PostgreSQL for test trigger injection. Verify final state, actual blocking and least-privilege execution. Run scripts/reconcile.sql and retain failing seeds. Browser fixtures provision a test administrator in the isolated Docker database.

## Financial recovery

Read docs/recovery-design.md and docs/phase4.md before changing locks, policy or investigation flows. Require independent maker and checker, permanent original links, append-only evidence and gross usage including pre-upgrade history. Keep shared gate admission through commit. Keep history readable during restrictions. Test under scripts/runtime.sql grants. Run scripts/lab.py in an isolated local cluster. Never run destructive fault fixtures against shared data. Keep measured artifacts tied to their workload and distinguish injected exceptions from actual interruption.

## Risk, reservations and provider lab

Read docs/phase5.md before changing financial admission. Preserve V1–V8. Never expose private posting helpers. Enforce scopes and current revisions in the database. Every new debit must consider available funds. Never commit consumption apart from its posting. Keep policy inputs versioned and reports reproducible. Run scripts/lab.py and scripts/provider_lab.py in disposable PostgreSQL. Keep provider and classifier experiments outside financial authority. Preserve the V6 baseline and label overhead by measurement boundary.

## Phase 6

Keep V8 and V9 benchmark ceilings reproducible. Use unique output directories. Never install scripts/projection.sql or experimental provider tables into the app. Run recovery6.py on an isolated cluster before changing scan, posting or claim semantics. Preserve denial checks and compare final database state. No identifiers or recordings with secrets in evidence.

## Phase 7

Preserve V1–V10. Exercise scripts/release7.py for policy or privilege changes. Keep threshold operator identities outside web credentials. Never commit .demo.env, dumps or unredacted session or provider data. Use a dedicated Compose project for demonstrations.
