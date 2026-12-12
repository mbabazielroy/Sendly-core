# Progress tracker

## 2026-12-12 · Foundation

- [x] Java 21, Spring Boot 3.5.16, PostgreSQL 17, Flyway and React/TypeScript catalog.
- [x] Local verification. Maven clean verify passed 3 integration tests with no skips. npm ci, 4 Vitest checks, type checking and the Vite build passed.
- [x] Docker Compose image built and ran as a non-root user. Health, currency response, HTML and compiled JS passed scripts/smoke.sh. Clean packaging and explicit file ownership fixed stale packaging and a container permission issue.
- [x] GitHub Actions workflow added.
- [x] [Hosted CI passed](https://github.com/mbabazielroy/Sendly-core/actions/runs/49033283278) on 6dc2f41, including the container smoke test. Run 1 encountered HTTP 429, so CI uses Google’s Maven Central mirror. Browser interactions and performance remain untested.
- [ ] Next milestone is identity and wallet ownership. See [roadmap](roadmap.md).

No real funds or payment integrations. No ledger writes, authentication, reconciliation, fraud checks, deployment or benchmark results yet.

## 2026-12-12 · Identity and wallets

- Foundation review completed on 2672d46. GitHub records repository owner merge of PR #1. The feature branch starts at that audited commit.
- Implemented and locally verified registration, sessions, credentials, ownership, status changes, event logging, restricted DB grants, dashboard, OpenAPI and browser workflow. See [acceptance](acceptance.md).
- Final local run passed Maven clean verify (14 tests, no skips), SpotBugs (0 findings), npm ci, npm audit (0 reported vulnerabilities), Vitest (5), tsc, Vite, Compose, smoke and Playwright (1 journey with three axe scans). OSV java/archive reported no findings on the packaged libraries. Vite ignored Lucide module-level use-client directives in this client-only build.
- Hosted [first Phase 2 run](https://github.com/mbabazielroy/Sendly-core/actions/runs/49035874683) passed before adding the final audit assertion and contract/accessibility checks. Use the PR checks for the latest revision.
- Open items include identity proof, recovery, external audit integrity, manual accessibility review and multi-instance session design. No benchmark, load test or deployment. Next build a checked Money type, then immutable balanced journals with PostgreSQL rollback tests.
