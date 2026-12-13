# Phase 4 engineering report and acceptance record

Synthetic data only. No claim of real collateral, exhaustive coverage, operational readiness or regulatory assurance.

## Integration

GitHub marked [#2](https://github.com/mbabazielroy/Sendly-core/pull/2) and [#3](https://github.com/mbabazielroy/Sendly-core/pull/3) merged. The second merge went to the old identity branch after main had absorbed #2. Main at 35aaff9 still lacked V3 and V4. This feature starts there. Commit 9f7e643 carries the reviewed 88bc0ed tree intact. Verify with `git diff --exit-code 88bc0ed 9f7e643`. Review recovery alone with `git diff 9f7e643..HEAD`. Integrate this branch into main only after approval. Avoid importing Phase 3 twice.

Start with the [independent review](phase3-review.md), [pre-implementation contract](recovery-design.md), [OpenAPI](openapi.yaml) and [portfolio walkthrough](recovery-guide.md).

![Checker queue](images/operations.png)

[Mobile reconciliation capture](images/checks-mobile.png)

## Architecture and schema

```mermaid
flowchart LR
 React[Activity and Operations] --> Security[Session, CSRF, role and revision]
 Security --> API[Transactions and Operations]
 API --> Work[FinancialWork]
 Work --> SQL[PostgreSQL controlled functions]
 SQL --> Gate[Shared financial gate]
 Gate --> Ledger[Journal, postings, events]
 SQL --> Cases[Cases and approvals]
 SQL --> Limits[Gross issuance policies]
 API --> Scan[Reconciler]
 Scheduler --> Scan
 Scan --> Checks[Single snapshot accounting_fault]
 Checks --> Runs[Runs, findings and notes]
 Checks -->|critical| Stop[Exclusive gate update]
 Work --> Metrics[Admin Actuator metrics]
 Scan --> Metrics
```

```mermaid
erDiagram
 MEMBER ||--o{ RECOVERY_CASE : requests
 MEMBER o|--o{ RECOVERY_CASE : checks
 JOURNAL ||--o{ RECOVERY_CASE : investigated
 RECOVERY_CASE ||--|{ CASE_EVENT : records
 RECOVERY_CASE o|--o| JOURNAL : resolves
 JOURNAL o|--o| JOURNAL : compensates
 ISSUANCE_POLICY o|--o{ JOURNAL : governs
 JOURNAL ||--|{ POSTING : contains
 LEDGER_ACCOUNT ||--o{ POSTING : receives
 RECONCILIATION_RUN ||--o{ FINDING : detects
 FINDING ||--o{ INVESTIGATION : documents
```

V5 adds optional journal links, policy versions, immutable case and control evidence, current usage views, currency lock rows and a singleton gate. Only one non-rejected case per original. Rejected attempts remain visible. V6 adds checks, durable runs and finding notes. Reapply scripts/runtime.sql via provisioning after Flyway. Check database ownership separately from HTTP authorization.

## Financial invariants and decision record

* Debit is positive, credit negative. Fund 5000 USD minor units with +5000 reserve and −5000 liability. Transfer 1200 with +1200 sender liability and −1200 recipient liability. Reversing the transfer gives −1200 sender and +1200 recipient. The funding reversal then debits the original customer's liability 5000 and credits reserve 5000. Attempting funding reversal before restoring the missing 1200 blocks if no other funds exist.
* V5 execute_recovery takes no amount or destination. It negates original lines. Unique original and case references cap compensation at one full amount. validate_journal checks at commit. Keep original coordinates on the receipt and invert display direction in Activity. No mutable balances, cancellation by deletion, FX or partial recovery.
* The checker selects the case. The service supplies both session actor and revision. OPEN records a reason and note. REVIEW reserves the case for one independent checker. APPROVE and execution revalidate maker authority. Decisions and effects are separate commits. An unsuccessful economic check commits BLOCKED evidence only. A SQL exception rolls back even the case update. REJECT is terminal. NOTE adds context to live cases. CLOSE follows execution. Authority lost after approval leaves an unresolved case for governance review. Never change a revision back.
* READ COMMITTED with ordered locks permits unrelated writers. The shared gate prevents a committed mode switch from racing an admitted writer. A writer admitted first may finish. Lock order and idempotency are specified in [the contract](recovery-design.md). Hash collisions serialize unrelated keys but equality uses full fields. Execution keys survive closure. An attempt aborted before recording state does not reserve a key.
* Each FUND consumes gross minor units, including legacy funding, regardless of subsequent reversals. Initial ceilings per currency are 10,000,000 per operation, 1,000,000,000,000 lifetime, 100,000,000,000 per UTC calendar day, 1,000,000,000 lifetime per wallet and 10,000,000,000 lifetime per issuing administrator. One wallet per member and currency makes the wallet cap a member cap. Numeric aggregates avoid bigint summation overflow. Changes append issuer, reason and version under the same currency lock used by guard_issue. Lower ceilings block new funding until all limits permit it. They do not relabel old journals. Costs include serialized issuance and growing scans.
* Single ADMIN for policy, issuance, manual scans and modes. Two distinct active ADMIN identities for reversal. This reduces accidental unilateral reversals. Collusion, compromised application credentials, deliberate policy increases and weak identity assurance remain risks.

## Reconciliation, safety policy and recovery runbook

Reconciler starts after two minutes, then waits fifteen minutes between runs by default. Manual and scheduled callers compete for transaction advisory lock (712,404). The coordinator holds one pool connection. Independent transactions use another for RUNNING and completion. Provision at least two connections and monitor pool waits. All checks and examined counts share one statement snapshot. Examined counts journals, accounts and postings. Duration comes from persisted timestamps. No overlapping work is intended through this service. Loss of the coordinator connection or direct privileged invocation is outside that guarantee.

V6 accounting_fault checks journal shape, per-currency sum, classification, posting currency, customer ranges, reserve agreement, reversal links and inverse entries, duplicate compensation, audit cardinality and metadata, and policy-version usage windows. Legacy issuance consumes headroom without retroactive version requirements. These checks share code with scripts/reconcile.sql. Independent evidence comes from the Python balance model. No external assets are asserted.

1. For a lost response, refresh the case and both receipts. Replay the identical key and case as checker. Never generate a new intent to compensate for an uncertain outcome. A BLOCKED case retains the key. Investigate participant restrictions or depleted funds before retrying.
2. For suspected anomalies, record the reason and select RESTRICTED to stop new funding and transfers while retaining approved recovery. READ_ONLY also blocks new reversals. History, investigation, controls and authorized replay remain available. NORMAL permits all otherwise authorized operations.
3. Every current rule reports CRITICAL. A positive finding persists the evidence and switches to READ_ONLY atomically with scan completion. In-flight work may precede the exclusive gate lock. Record finding notes, inspect journal and audit references, preserve the dataset and investigate the cause. Never patch a posting. If no safe resolution exists, leave restricted and escalate. Rehearse restoration separately on a verified disposable copy.
4. A timeout or unavailable database is an infrastructure fault. A failed scan or unavailable metrics is a monitoring gap. Neither proves an accounting discrepancy. Check pool saturation and database health, restore connectivity and rerun. FAILED denotes recorded failure. On next acquisition abandoned RUNNING rows become INTERRUPTED. No automatic financial repair or automatic reopening.
5. To leave READ_ONLY or return to NORMAL require a CLEAN run started after the last gate change, then an active administrator and recorded reason. Verify the control event and rescan. This is a point-in-time check and trusts the database clock.

## Metrics catalogue

ADMIN-only /actuator/metrics. Use sendly.financial.operations grouped by operation and outcome (attempt, commit, replay, blocked, conflict, insufficient, rejected, retry, error). Retries include administrative work. sendly.financial.latency times financial calls including retries. sendly.reconciliation.runs counts clean, discrepancy and failed completion paths. sendly.reconciliation.discrepancies counts findings. Compare hikaricp.connections.active with hikaricp.connections.max and pending. No identifiers in labels. Rejections before the service and abrupt process deaths may be absent. Durable journals and runs remain authoritative. Defer Prometheus export and Grafana until a private collection path, retention and alert owners exist.

## Acceptance and traceability

| Acceptance condition | Evidence and observed outcome |
|---|---|
| Migration preserves history | Local Flyway V4 → V6 comparison of five original journal projections and ten postings had identical SHA-256 41ab00d3b00c523f2f8174154e1dfdccaac6bb30e4fa818ce6aba8f124f81c57. Separate lab compared six original rows. |
| One compensating effect | LedgerTest fundingCompensationIsPermanentAndKeyed returned one ID across four equal calls. blockedTransferSurvivesAndCannotExecuteTwice rejected three of four different keys. Balance and accounting_fault checked. |
| Maker-checker | decisionsAreIndependentAndCurrent rejected two of three competing approvals. lab.py contested REVIEW, invalid journal, non-admin and disabled maker. Browser API denied maker approval with 403. |
| No partial state | reversalFailureDoesNotConsumeApproval injected posting, audit and event exceptions. No reversal journal persisted, approval and balance survived. retriesOnlyAbortedTransactionsAndStopsAtThree exercised bounded retries via injection. |
| Real interruptions | lab.py observed a real isolated deadlock 40P01, terminated backend connection and statement timeout 57014. kill mode terminated its own JVM while writes waited, observed rollback and persistent BLOCKED, overlapping scan HTTP 409, INTERRUPTED then scheduled CLEAN. Separate experiments from injected errors. |
| Gross ceilings and restrictions | lab.py combinations checked all four cumulative ceilings under contention and no reversal refund, spending and suspension races, and observed a blocked writer before mode commit. |
| Accounting properties | Seeds 42, 780301, 20261213 each exercised 80 generated steps in each of USD and KWD on three wallets per currency. Compared wallet state and gross usage after each step. Seed, currency, step and operands are reported on failure. |
| Reconciliation | Both local databases returned zero fault rows. A disposable duplicate audit fixture produced one finding and READ_ONLY, then rolled back. Individual fault classes lack exhaustive corruption fixtures. |
| Client recovery | Playwright ledger.spec.ts used separate administrator contexts, dropped two successful HTTP responses, retried, verified zero balance and linked receipts, ran reconciliation and mobile axe checks. This is limited accessibility evidence. |
| Build and security | Local Java 21 clean verify passed 35 tests, none skipped. SpotBugs zero findings. Six Vitest tests including OpenAPI, TypeScript and Vite build, Docker image, runtime grants, smoke and three Chromium journeys passed. npm audit and OSV Java archive scan reported no issues. No image OS certification. |

## Reproduction

Follow README provisioning with exported local credentials. Use only an isolated local PostgreSQL 17 cluster with sendly_app provisioned. The lab creates and drops uniquely named databases and needs owner rights. Python 3.12 Linux x86-64 wheel hashes are pinned. Do not use Python optimization flags because the lab uses assertions.

```sh
python3.12 -m venv /tmp/sendly-lab
/tmp/sendly-lab/bin/pip install --only-binary=:all: --require-hashes -r scripts/lab-requirements.txt
/tmp/sendly-lab/bin/python scripts/lab.py audit
/tmp/sendly-lab/bin/python scripts/lab.py
/tmp/sendly-lab/bin/python scripts/lab.py kill
/tmp/sendly-lab/bin/python scripts/lab.py benchmark
```

Kill mode requires the local packaged jar and APP_PASSWORD. Benchmark mode replaces the JSON and plan captures. CI runs the default lab. Keep process termination and timing experiments local.

## Performance baseline

Linux x86-64, AMD EPYC 9V74, three visible CPUs, two-core quota, 8 GiB cgroup, rootless Docker PostgreSQL 17.12, Python 3.12.14 with psycopg 3.3.10 over loopback. Direct SQL, synthetic hot pair, no HTTP. Twelve warm-up transfers and balance reads, five warm-up reversals, one warm-up scan. Initial source posting counts grow during writes. Approval preparation excluded. All measured calls completed with zero observed errors. [Raw durations, percentiles, rates and counts](baseline.json).

| Workload | Samples | Median ms |
|---|---:|---:|
| Balance at 100 / 500 / 2000 lines | 200 each | 0.241 / 0.331 / 0.548 |
| Transfer at same starting sizes | 100 each | 3.088 / 3.599 / 8.277 |
| Four concurrent workers on one pair | 200 | 25.165 |
| Full reversal | 100 | 6.812 |
| Scan at 2516 journals | 10 | 20.865 |

Concurrent transfers completed in 1.4303 s including worker setup, 139.83/s with p95 39.227 ms and p99 80.4 ms. Ten scans are too few for meaningful tails. Compare [100](plan-100.txt), [500](plan-500.txt) and [2000](plan-2000.txt) EXPLAIN ANALYZE captures. The largest aggregate visited 2000 matching postings. History-dependent reads and hot-wallet lock waits deserve separate profiling before considering projections. A short shared-host run cannot establish capacity.

## Remaining work

Dashboard lists are bounded to recent records. Long-lived cases need pagination, search, reassignment and an independently approved withdrawal protocol. No real identity verification, immutable external archive, distributed tracing, paging service, failover drill or external reconciliation. Add per-rule discrepancy fixtures and an independent scanner before trusting automated restoration decisions. These experiments cover finite schedules.
