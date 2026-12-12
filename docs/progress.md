# Progress tracker

## 2026-12-12 · Foundation

- [x] Java 21, Spring Boot 3.5.16, PostgreSQL 17, Flyway and React/TypeScript catalog.
- [x] Local verification. Maven clean verify passed 3 integration tests with no skips. npm ci, 4 Vitest checks, type checking and the Vite build passed.
- [x] Docker Compose image built and ran as a non-root user. Health, currency response, HTML and compiled JS passed scripts/smoke.sh. Clean packaging and explicit file ownership fixed stale packaging and a container permission issue.
- [x] GitHub Actions workflow added.
- [x] [Hosted CI passed](https://github.com/mbabazielroy/Sendly-core/actions/runs/49033283278) on 6dc2f41, including the container smoke test. Run 1 encountered HTTP 429, so CI uses Google’s Maven Central mirror. Browser interactions and performance remain untested.
- [ ] Next milestone is identity and wallet ownership. See [roadmap](roadmap.md).

No real funds or payment integrations. No ledger writes, authentication, reconciliation, fraud checks, deployment or benchmark results yet.
