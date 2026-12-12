# Sendly Core

A simulation-only wallet platform built with Java 21, Spring Boot 4.1.3, Spring Security, PostgreSQL 17, React and TypeScript. Register a synthetic account, create wallets in EUR, JPY, KWD and USD, and change your password. Wallets always display zero. There is no funding, transfer or payment integration.

![Wallet dashboard with four empty simulated wallets](docs/images/wallets.png)

## Run the local lab

Install JDK 21, Maven 3.9, Node 24 with npm, Docker Compose v2, OpenSSL and a POSIX shell. Use a disposable local PostgreSQL volume. Ports 5432 and 8080 bind to loopback. Keep the original DB_PASSWORD when upgrading an existing volume.

From the repository root, generate separate random credentials once. Use only the local file you control.

```sh
umask 077
test -f .env || echo "DB_PASSWORD=$(openssl rand -hex 24)" > .env
grep -q '^APP_PASSWORD=' .env || echo "APP_PASSWORD=$(openssl rand -hex 24)" >> .env
set -a
. ./.env
set +a
docker compose up -d --wait db
sh scripts/test-db.sh
mvn -C -B -f backend/pom.xml clean verify com.github.spotbugs:spotbugs-maven-plugin:4.9.8.1:check
(cd frontend && npm ci && npm audit && npm test && npm run build)
sh scripts/provision.sh
docker compose up -d --build app
sh scripts/smoke.sh
(cd frontend && npx playwright install chromium && npm run e2e)
```

Visit http://127.0.0.1:8080. Use a synthetic email such as tester@example.test and a unique test password. Stop with `docker compose down`. The database volume persists. Repeat builds after changes. If Central rate-limits requests, add `-s .github/maven-settings.xml` to Maven. See [mirror review](docs/audit.md).

The test profile uses sendly_test. The migration command uses sendly and exits. The application uses sendly_app with APP_PASSWORD passed as its database password. No migration credential goes into the app container. V2 rejects legacy wallets without owners. Resolve any such rows explicitly before upgrading. Never invent owners to satisfy the FK.

For hot reload, stop the app container and use `DB_PASSWORD="$APP_PASSWORD" COOKIE_SECURE=false java -jar backend/target/core-*.jar`. In a second terminal run `cd frontend && npm run dev`. Vite proxies /api. The cookie override is for loopback HTTP only. The simulated workflow creates persistent synthetic test accounts. Avoid repeated runs within the 20-attempt minute.

## Operations and documentation

- [API contract](docs/openapi.yaml) and [authentication sequences](docs/sequences.md)
- [Architecture and future ledger](docs/architecture.md), [schema](docs/schema.md) and [decisions](docs/decisions.md)
- [Security and local admin provisioning](SECURITY.md), [threat model](docs/threat-model.md) and [audit](docs/audit.md)
- [Acceptance evidence](docs/acceptance.md), [progress](docs/progress.md), [roadmap](docs/roadmap.md) and [contributor instructions](AGENTS.md)
- [Technical walkthrough and interview practice](docs/interview.md)

Health is at /actuator/health. GitHub Actions verifies migrations, tests, static checks, packaged startup and Chromium. There is no automated deployment.
