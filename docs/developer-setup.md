# Run the local lab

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
mvn -C -s .github/maven-settings.xml -B -f backend/pom.xml clean verify com.github.spotbugs:spotbugs-maven-plugin:4.9.8.1:check
(cd frontend && npm ci && npm audit && npm test && npm run build)
sh scripts/provision.sh
docker compose up -d --build app
sh scripts/smoke.sh
(cd frontend && npx playwright install chromium && npm run e2e)
```

Visit http://127.0.0.1:8080. Use a synthetic email such as tester@example.test and a unique test password. Stop with `docker compose down`. The database volume persists. Repeat builds after changes. The commands use the repository’s documented Central mirror because the direct endpoint returned HTTP 429 on a fresh runner. See [mirror review](audit.md).

The test profile uses sendly_test. The migration command uses sendly and exits. The application uses sendly_app with APP_PASSWORD passed as its database password. No migration credential goes into the app container. V2 rejects legacy wallets without owners. Resolve any such rows explicitly before upgrading. Never invent owners to satisfy the FK.

For hot reload, stop the app container and use `DB_PASSWORD="$APP_PASSWORD" COOKIE_SECURE=false SENDLY_LEDGER_ENABLED=true java -jar backend/target/core-*.jar --server.address=127.0.0.1`. In a second terminal run `cd frontend && npm run dev`. Vite proxies /api. The cookie override is for loopback HTTP only. The simulated workflow creates persistent synthetic test accounts. Avoid repeated runs within the 20-attempt minute.

## Operations and documentation

- [API contract](openapi.yaml) and [authentication sequences](sequences.md)
- [Architecture and ledger](architecture.md), [schema](schema.md) and [decisions](decisions.md)
- [Security and local admin provisioning](../SECURITY.md), [threat model](threat-model.md) and [audit](audit.md)
- [Acceptance evidence](acceptance.md), [progress](progress.md), [roadmap](roadmap.md) and [contributor instructions](../AGENTS.md)
- [Technical walkthrough and interview practice](interview.md)

Health is at /actuator/health. GitHub Actions verifies migrations, tests, static checks, packaged startup and Chromium. There is no automated deployment.

## Exercise the simulation

Use [the local administrator procedure](../SECURITY.md) for a synthetic identity. Create a wallet and expand Wallet ID. Choose Simulate funding, select the matching currency, paste the ID and review the exact amount. In another browser context register a second test user and create a wallet of that currency. Send a smaller amount using its wallet ID. Refresh the recipient dashboard and inspect the two receipts. No external deposit or transfer is made.

See the Phase 4 report for branch history. V3 backfills all wallets. V4 restricts runtime reads to a receipt projection. Run provisioning after updating migrations or grants. Use separate, isolated databases for browser testing. Playwright uses Docker to provision a randomly named test administrator inside the disposable lab. Never run these fixtures against shared data. The Compose setup explicitly enables the ledger. Without the enable flag the posting and history controller stays disabled.

- [Accounting specification, chart and invariants](accounting.md)
- [Lock ordering, failure modes and idempotency](transactions.md)
- [Phase 2 review](phase2-review.md) and [Phase 3 test evidence](phase3-acceptance.md)
- [Learning guide and ten exercises](ledger-guide.md)
- [Mobile receipt](images/receipt.png)
- [25 interview questions and answers](ledger-interview.md)
