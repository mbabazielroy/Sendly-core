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

## 2026-12-12 · Simulated ledger

Stacked on PR #2 at ba3608e. Implemented [accounting](accounting.md), permanent replay, status coordination, restricted posting, receipts and browser workflows. See [independent review](phase2-review.md), [acceptance matrix](phase3-acceptance.md), [guide and exercises](ledger-guide.md) and [25 interview answers](ledger-interview.md).

Local final implementation verification passed 29 Java, 6 frontend and 2 browser tests, SpotBugs, Docker startup and reconciliation on both lab databases. GitHub [implementation run 49038223707](https://github.com/mbabazielroy/Sendly-core/actions/runs/49038223707) passed on b65f054. The first browser attempt surfaced an input reset on insufficient funds. Keeping the form mounted resolved it. Explicit SQL copying and REVOKE fixed stale development grants after file replacement.

Next implement compensating journal reversals, then scheduled reconciliation and simulated risk controls. Keep private to simulated environments. No performance claims.

## Phase 4

[Report and acceptance evidence](phase4.md). Local verification passed 35 Java, six Vitest and three Chromium tests, real PostgreSQL contention and interruption labs, migration comparison and a synthetic baseline. The first CI lab attempt lacked Python 3.12. The workflow now provisions it explicitly. Review before merging. Next address stranded cases, independent policy review and synthetic risk signals.

## Phase 5

[Acceptance matrix, lab evidence and Phase 6 plan](phase5.md). Scoped governance, deterministic admission, hold release and consumption passed local tests. Offline classifier and isolated provider experiments completed. Customer settlement, live webhooks, FX execution, multi-node resilience and shadow inference remain deferred. Review [model limitations](models.md).

## Phase 6

Partial. V9, revocation recovery, paginated instruction recovery, fencing, migration, restore, profiling, two-node and mixed-load probes verified locally. Transfer targets missed. See [evidence](phase6.md). Provider financial effects, online projections, live monitoring and shared sessions remain deferred.

## Phase 7

Local candidate branch prepared. See [results](phase7.md) and [raw evidence](verification7/). Public hosting, tags, licensing and release are withheld.

## Proposed 1.0.0
Packaging and documentation only. Candidate checks remain historical. Use the external owner record keyed to the exact proposed commit for fresh checks, exceptions and hashes. No deployment or publication.
