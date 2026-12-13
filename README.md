# Sendly Core 1.0.0 · Local simulation portfolio

**What happens if a transfer commits and the browser never gets the receipt?** Sendly Core is a local wallet simulator that lets you follow the request, retry it safely and inspect the accounting records. All funds and identities are synthetic.

Java 21 · Spring Boot · Spring Security · PostgreSQL 17 · React · TypeScript · Docker Compose · GitHub Actions

[Two-minute project overview](docs/case-study.md) · [Demo scripts](docs/portfolio7.md) · [Engineering report](docs/phase7.md) · [API](docs/openapi.yaml) · [Proposed release](docs/release-description.md)

![Synthetic wallet balances and activity](docs/verification7/wallets.png)

## How it works

1. **Authenticate.** Spring Security checks the session, CSRF token and current account authority. Wallet access is owner-scoped.
2. **Decide.** Deterministic risk rules allow, reject or hold a request. A USD 600 hold against USD 750 leaves USD 150 available without changing the posted balance.
3. **Commit.** PostgreSQL coordinates concurrent writers and records balanced debit and credit entries in exact minor units. Reusing a committed key with the same request returns the existing receipt.
4. **Recover.** An independent reviewer can approve an eligible reversal. Compensating entries preserve the original journal. Reconciliation can restrict writes when it finds a critical discrepancy.

## Evidence worth exploring

- [Two application instances](docs/verification7/nodes.txt) returned one receipt for duplicate funding and persisted one journal. Losing a node can require another login.
- A local comparison with 2,516 journals measured median full scans of [151.83 ms](docs/evidence/release8/result.json) and [24.69 ms](docs/evidence/release9/result.json) after scoping PostgreSQL JIT suppression to the scan. Contended transfers missed the 200 writes/s target.
- [Candidate tests](docs/verification7/candidate.txt) passed 37 Java tests, six frontend tests and four Chromium workflows. A [restore rehearsal](docs/verification7/restore.txt) checked 41 synthetic journals.

## Try it locally

Use Linux, JDK 21, Maven 3.9, Node 24 with npm, Docker Compose 2.24.4+, OpenSSL and a POSIX shell. From the repository root run the following command.

```sh
scripts/demo.sh up
```

Open [localhost on port 8180](http://127.0.0.1:8180). Register a synthetic identity and create a wallet. Funding requires a separately provisioned operator. Follow the [runbook](docs/runbook7.md) for administrator setup. Stop with `scripts/demo.sh down`. The volume persists. Keep `.demo.env` private.

**Local demonstration only.** Never expose this service publicly. The application database credential carries significant authority. The offline classifier, provider simulator and balance projection are experiments. Real payments, integrated settlement and executable FX are excluded.

Codex assisted with implementation, testing and documentation. This is a portfolio project. No open-source license has been selected.

[Developer setup](docs/developer-setup.md) · [Security](SECURITY.md) · [Accounting](docs/accounting.md) · [Study programme](docs/study7.md)
