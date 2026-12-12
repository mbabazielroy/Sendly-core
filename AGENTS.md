# Sendly Core contributor rules

- Keep every workflow simulation-only. Never collect payment credentials or integrate payment rails. Use synthetic fixtures.
- Group Java code by capability under backend/src/main/java/io/sendly. Keep business rules independent of Spring and JDBC. Keep controllers thin and use parameterized SQL.
- Use integer minor units with checked arithmetic and explicit currency. Exchange integer strings with the browser and parse with BigInt. Never use floating point for money.
- Follow docs/architecture.md for posting invariants. A mutation needs authorization, failure-path tests and an explicit transaction boundary. Never edit an applied Flyway migration.
- Keep secrets out of commits and logs. Use only disposable development databases for tests. Follow README.md for setup, Maven verification and npm tests/build. Verify changes to packaging with Compose and check both GET routes.
- Record actual results, skipped checks and remaining risks in docs/progress.md. Update README, roadmap, architecture and decisions when contracts, scope or trade-offs change. Document workload and environment with any benchmark.
