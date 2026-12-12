# Sendly Core

A financial infrastructure lab for simulated funds only. The first release displays currency precision from PostgreSQL. It cannot move funds, accept credentials or connect to payment networks.

## Run locally

Use JDK 21, Maven 3.9, Node 24 with npm, Docker Compose v2 and a POSIX shell. Run from the repository root with ports 5432 and 8080 available. Generate the local secret once per database volume.

```sh
test -f .env || (umask 077 && echo "DB_PASSWORD=$(openssl rand -hex 24)" > .env)
export DB_PASSWORD=$(cut -d= -f2- .env)
docker compose up -d --wait db
mvn -B -f backend/pom.xml clean verify
(cd frontend && npm ci && npm test && npm run build)
docker compose up -d --build app
sh scripts/smoke.sh
```

Open http://localhost:8080 after Spring starts. The image packages the verified jar and built web assets. Repeat the builds after source changes. Stop with `docker compose down` to preserve the database.

For live development stop the app container, keep the database running and run `mvn -f backend/pom.xml spring-boot:run` with DB_PASSWORD exported. In another terminal run `cd frontend && npm run dev`. Vite proxies /api to port 8080.

## HTTP contract

| Public GET route | Successful response |
| --- | --- |
| /api/v1/currencies | JSON array sorted by code. Each item gives an ISO currency code and number of decimal places, e.g. `{"code":"KWD","minorDigits":3}`. |
| /actuator/health | `{"status":"UP"}` when healthy. Database failure can cause HTTP 503. |

The catalog contains EUR, JPY, KWD and USD. One minor unit of KWD displays as 0.001. This is a precision example, never an account balance.

## Engineering guide

- [Architecture and database design](docs/architecture.md)
- [Decisions and trade-offs](docs/decisions.md)
- [Roadmap](docs/roadmap.md)
- [Progress and verification](docs/progress.md)
- [Contributor instructions](AGENTS.md)

GitHub Actions runs the backend against a fresh PostgreSQL service, tests and builds the frontend, then builds the image on pushes and pull requests. No deployment is configured.

- [Foundation engineering audit](docs/audit.md)
- Run browser checks against the running stack with `cd frontend && npx playwright install chromium && npm run e2e`.
