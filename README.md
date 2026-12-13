# Sendly Core

A simulation-only wallet platform built with Java 21, Spring Boot 4.1.3, Spring Security, PostgreSQL 17, React and TypeScript. Register a synthetic account, create wallets in EUR, JPY, KWD and USD, and change your password. Wallets start empty. Administrators can simulate funding and owners can transfer between active wallets in the same currency. All balances come from committed double-entry postings. No payment integration or real funds.

## Phase 6 · Performance and recovery

[Report and reproducible commands](docs/phase6.md) · [Audit](docs/audit6.md) · [Practice guide](docs/guide6.md) · [Evidence](docs/evidence/)

V9 scopes JIT to improve full scans and allows another eligible investigator to claim work after authority expires. Open Instruction status and holds to find pending work across sessions. Compose uses the pinned image's PostgreSQL UID 70 and rejects incompatible volume ownership. Back up before migration. The projection, two-node router and provider protocol are separate experiments. No settlement or FX execution.

## Phase 5 • risk and governance

[Report, measured results and Phase 6 proposal](docs/phase5.md) · [Independent review](docs/phase4-audit.md) · [Model cards](docs/models.md) · [40 interviews, exercises and demos](docs/risk-guide.md).

Use separate synthetic operator profiles provisioned through [SECURITY.md](SECURITY.md). Existing admins require explicit scopes after upgrade. Transfers can now be held for independent review. Wallets show posted, reserved and available amounts. See [hold screenshot](docs/images/reservation.png) and [risk queue](docs/images/risk.png). The mock gateway is an isolated Python/PostgreSQL lab. No provider payments, FX execution or ML decisions are enabled in the application.

After provisioning, use the pinned Python environment in [the lab guide](docs/phase4.md). Run python scripts/lab.py and python scripts/provider_lab.py inside it. For a trusted local TLS proxy, build with docker build --secret id=build_ca,src=/etc/ssl/certs/ca-certificates.crt -t sendly-core-app . and start with docker compose up -d --no-build app. The optional public CA bundle stays outside the image.

![Simulated USD ledger activity](docs/images/ledger.png)

## Financial recovery

Use two separate synthetic ADMIN accounts. In Operations, request a full reversal using an original journal ID and reason. In the other session take review, approve and execute. Refresh both receipts, inspect gross usage and run reconciliation. A BLOCKED case is unresolved. Never edit balances or use real identities.

- [Engineering report, architecture, metrics, acceptance matrix, recovery runbook and measured baseline](docs/phase4.md)
- [Independent review](docs/phase3-review.md) and [accounting contract](docs/recovery-design.md)
- [Technical walkthrough, 30 interview answers and exercises](docs/recovery-guide.md)
- [Operations dashboard](docs/images/operations.png) and [mobile checks](docs/images/checks-mobile.png)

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

For hot reload, stop the app container and use `DB_PASSWORD="$APP_PASSWORD" COOKIE_SECURE=false SENDLY_LEDGER_ENABLED=true java -jar backend/target/core-*.jar`. In a second terminal run `cd frontend && npm run dev`. Vite proxies /api. The cookie override is for loopback HTTP only. The simulated workflow creates persistent synthetic test accounts. Avoid repeated runs within the 20-attempt minute.

## Operations and documentation

- [API contract](docs/openapi.yaml) and [authentication sequences](docs/sequences.md)
- [Architecture and ledger](docs/architecture.md), [schema](docs/schema.md) and [decisions](docs/decisions.md)
- [Security and local admin provisioning](SECURITY.md), [threat model](docs/threat-model.md) and [audit](docs/audit.md)
- [Acceptance evidence](docs/acceptance.md), [progress](docs/progress.md), [roadmap](docs/roadmap.md) and [contributor instructions](AGENTS.md)
- [Technical walkthrough and interview practice](docs/interview.md)

Health is at /actuator/health. GitHub Actions verifies migrations, tests, static checks, packaged startup and Chromium. There is no automated deployment.

## Exercise the simulation

Use [the local administrator procedure](SECURITY.md) for a synthetic identity. Create a wallet and expand Wallet ID. Choose Simulate funding, select the matching currency, paste the ID and review the exact amount. In another browser context register a second test user and create a wallet of that currency. Send a smaller amount using its wallet ID. Refresh the recipient dashboard and inspect the two receipts. No external deposit or transfer is made.

See the Phase 4 report for branch history. V3 backfills all wallets. V4 restricts runtime reads to a receipt projection. Run provisioning after updating migrations or grants. Use separate, isolated databases for browser testing. Playwright uses Docker to provision a randomly named test administrator inside the disposable lab. Never run these fixtures against shared data. The Compose setup explicitly enables the ledger. Without the enable flag the posting and history controller stays disabled.

- [Accounting specification, chart and invariants](docs/accounting.md)
- [Lock ordering, failure modes and idempotency](docs/transactions.md)
- [Phase 2 review](docs/phase2-review.md) and [Phase 3 test evidence](docs/phase3-acceptance.md)
- [Learning guide and ten exercises](docs/ledger-guide.md)
- [Mobile receipt](docs/images/receipt.png)
- [25 interview questions and answers](docs/ledger-interview.md)
