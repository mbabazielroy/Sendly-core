# Phase 5 • Governance, reservations and simulated provider research

## Delivery boundary

[PR #4](https://github.com/mbabazielroy/Sendly-core/pull/4) reached main. The tree at ba6d39e matched b536662. The new branch feature/risk-and-payment-processing targets main directly. See the [independent source review](phase4-audit.md), [classifier evaluation](models.md), [portfolio guide](risk-guide.md) and [API](openapi.yaml). Human review is required before integration.

**Application.** V7 and V8 govern recovery, issuance, gate restoration, funding and transfer risk, reservations and investigations. Existing authorized recovery remains a separate compensating path with dual control and an available-funds check. The engine observes recovery frequency but does not classify reversal instructions.

**Protocol lab.** scripts/provider_lab.py exercises provider states and durable events in a disposable database. It has no application credentials, HTTP listener, wallet or ledger posting path. It runs using local owner access for disposable fixtures. No external settlement funds or releases a Sendly wallet. The provider dashboard, customer payment initiation and settlement browser workflow are deferred. The offline classifiers cannot approve or reject anything.

![Independent investigation](images/risk.png)

![Posted, available and held](images/reservation.png)

## Architecture and schema

```mermaid
flowchart TD
 Browser --> Security[Session / CSRF / Actor]
 Security --> Ledger[Ledger and FinancialWork]
 Security --> Operations
 Ledger --> Admission[post_simulation]
 Admission --> Risk[Immutable instruction]
 Risk -->|allow| Private[post_checked]
 Risk -->|review| Reservation[spendable projection]
 Risk -->|reject| History
 Operations -->|independent decision| Review[review_risk]
 Review -->|release| Reservation
 Review -->|consume| Private
 Private --> Journal[Journal + postings + audit]
 Operations --> Governance[proposal + decision]
 Governance --> Gate[Gate and budget versions]
 Journal --> Scan[accounting_fault]
 Reservation --> Scan
```

```mermaid
erDiagram
 MEMBER ||--o{ INSTRUCTION : submits
 RISK_POLICY ||--o{ INSTRUCTION : evaluates
 WALLET o|--o{ INSTRUCTION : reserves
 WALLET ||--o{ INSTRUCTION : receives
 INSTRUCTION ||--o{ RISK_EVENT : records
 INSTRUCTION o|--o| JOURNAL : matches
 MEMBER ||--o{ PROPOSAL : requests
 PROPOSAL ||--o| PROPOSAL_RESULT : resolves
 RECOVERY_CASE ||--o{ RECOVERY_BINDING : retains
```

An instruction ID is also its decision and investigation ID. journal linkage uses actor, category and permanent client key. Historical V6 journals predate this requirement. The new accounting_fault view includes legacy checks plus negative availability and instruction-to-journal state mismatch. It does not reconstruct every decision from historical inputs. The approved write boundary and restricted privileges are essential.

## Governance specification

V7 adds owner-provisioned member scopes. ISSUE admits funding, RECOVERY controls cases, CONTROL governs policy and gate changes, RISK controls investigations. All also require ADMIN. Existing administrators start with no new scopes. Role or scope changes advance the credential revision. Do not grant the web login role or scope updates. Existing ADMIN powers for manual scans, status administration, overview and metrics remain broader than these scopes.

A CONTROL maker proposes a budget or relaxation. A different active CONTROL principal approves within 15 minutes. Applying and approving are atomic. A maker may withdraw first. An obsolete baseline or stale maker fails. Policy versions compare per currency, restoration compares gate timestamps and requires a clean scan after the change. Tightening to READ_ONLY or NORMAL to RESTRICTED is immediate. The database owner retains an exceptional trust position, including provisioning risk_policy. A risk policy version change invalidates pending consumption. No application API changes risk rules.

A RECOVERY maker opens and an independent checker reviews and approves. Approval expires after 15 minutes. Legacy unexecuted approvals require a fresh cycle. WITHDRAW by maker or checker, or REASSIGN by a recovery operator, clears the assignment and approval on a live reviewed case. An invalid maker causes terminal rejection to permit a new case. The next reviewer must claim again. Previous blocked execution keys remain bound. Completed execution may replay under current authorized access. Retain immutable case_event, proposal, proposal_result, instruction and risk_event evidence. A blocked case returned to queue needs a fresh execution intent. A pre-existing stale tab key may conflict. Refresh the case and check receipts before starting another intent.

## Risk rule catalogue, version 1

Only validated, funded where necessary, authenticated instructions reach evaluation. Invalid input, unauthorized attempts, insufficient balance and database aborts do not commit a risk instruction. Rules count prior evaluated attempts, not HTTP retries. Failures outside that boundary still require separate abuse monitoring. Inputs are exclusively synthetic. No personal attributes enter scoring. All monetary comparisons use exact integer units or PostgreSQL numeric aggregates.

| ID | Prior facts and current comparison |
|---|---|
| R01 | At least 9,000,000 minor units |
| R02 | At least 100,000 minor units |
| R03 | FUND with at least ten preceding FUND attempts in one minute by actor |
| R04 | TRANSFER with at least ten preceding transfers in one minute by actor |
| R05 | Source funded in preceding five minutes |
| R06 | Actor created less than one day ago |
| R07 | At least three REJECT outcomes by actor for same operation in one hour |
| R08 | More than ten times prior hourly mean ALLOW amount for actor, operation and currency |
| R09 | At least five preceding hourly attempts for actor, operation and destination |
| R10 | At least two reversals in one hour with original destination among current wallets |

R01 or R07 rejects. R02 reviews. R03, R04, R08, R09 or R10 require review at 10,000 or more minor units. R05 together with R06 requires review at 50,000 or more. Otherwise allow. Global minor-unit thresholds have different economic meaning in JPY and KWD. No rate conversion is implied. The database versions review, rejection, velocity and lifetime. The other thresholds and rule combinations are revisioned in V8 source. Record rule IDs, features, evaluated time, expiry, policy and outcome. This is deterministic routing without a probability interpretation.

### Decision lifecycle and reservations

* ALLOW inserts an instruction and posts inside the same transaction. REJECT stores evidence only. REVIEW stores a pending instruction. Pending funding creates no reserve or customer credit. Pending transfers reserve the exact amount on their source.
* Available = posted − active unexpired reservations. Posted 75,000 USD minor units less a 60,000 transfer hold leaves 15,000 available. No posting exists for the hold. Declining restores 75,000 available. Consuming leaves 15,000 posted on the source and increases the recipient liability by 60,000. Only consumption creates the journal. The accounting entry debits the sender liability and credits the recipient liability.
* An independent RISK investigator cannot be the actor or a participant. CLAIM assigns once. NOTE, FALSE_POSITIVE and CONFIRMED annotate the synthetic investigation. Disposition annotations never post. A pending decision transitions through ASSIGNED to CONSUME or RELEASE. Expiry is derived using statement time and releases availability without background work. Terminal transitions are unique. A rejected case may be annotated but cannot execute. A disabled investigator can strand a review until expiry. No independent appeal or risk-case reassignment yet.
* Incoming attempts return HTTP 409 RISK_REVIEW or RISK_REJECTED after durable admission without a financial receipt. A repeated identical key returns the current disposition or committed receipt. Changed payload returns conflict. After uncertainty inspect GET /instructions and replay the same body/key. Results are bounded to the most recent 50. The admin queue shows 100 alerts and 300 recent events. Browser session loss can lose a client key. No automatic new intent.

### Concurrency and financial invariants

READ COMMITTED. Acquire permanent-key advisory lock, shared gate, actor velocity advisory lock, shared policy epoch, instruction for review, sorted members, sorted wallets, sorted ledger accounts and issuance lock when required. Load immutable instruction coordinates before locking for routing only. Recovery instead takes its case after the gate. Gate changes take the exclusive gate first. No remote dependency is called inside a financial transaction.

All debits share wallet locks. Recheck membership, scope, active status, policy, time and availability at consumption. The event frees its own reservation inside the transaction. A failed post rolls back that event. Compensation checks destination availability. The unique event and journal keys serialize duplicates. Existing bounded retries apply. Statement-time expiry may conservatively retain an expiring hold for a waiting statement. PostgreSQL checks current time again before completing consumption. Historical replay never spends funds again.

## Provider and event protocol

```mermaid
sequenceDiagram
 participant C as Lab client
 participant D as PostgreSQL
 participant W as Dispatcher
 participant P as MockGateway
 C->>D: Commit intent and outbox together
 W->>D: Claim due row with expiring lease
 W->>P: Submit using stable intent ID
 P->>P: Persist unique provider reference
 P-->>W: Acknowledge or lose response
 W->>D: Mark sent with attempt fence
 P->>D: Verify envelope then persist inbox bytes
 D->>D: Lock intent, validate transition, record outcome
```

PENDING → AUTHORIZED → SETTLED, CANCELLED or FAILED. The provider and local states use separate tables and commits within one disposable database. A terminal duplicate has no second statement. Commands retry with the same UUID. The outbox uses SKIP LOCKED, three sends and 100/200/400 ms lease intervals. Polling after exhaustion isolates an incident. Inbound processing uses locked transactions and 50/100 ms gap backoff, with an incident on third failure. The controlled test requeues verified original bytes after recording evidence. The harness drives polls explicitly. No always-on worker, production identity boundary or exactly-once transport is claimed.

HMAC-SHA256 from the Python standard library signs timestamp, dot and raw bytes. Check size ≤4096, accepted key ID, ±300 second freshness and constant-time signature comparison before decoding. Validate message shape and compare reference, amount and currency to known intent. Identical event IDs deduplicate. Changed bytes conflict. Late sequences cannot rewind state. Key material is random and ephemeral per experiment. Current and previous keys demonstrate overlap. A real simulator deployment would require durable secret versioning, retirement, independent service permissions, a rate-limited authenticated endpoint and a redrive role. The lab tests worker death, not whole-provider failover.

Statement inspection compares independent provider records with local intent projections. Covers missing rows, duplicate statements, currency, amount, state divergence, failed and awaiting settlement. A pending status alone is not a measured SLA violation. Independent comparison to internal settlement journals is **deferred**.

## Proposed accounting extension and FX design

No executable provider journals. For a future simulated outbound 1000-unit payment, reserve first. Release on pre-authorization failure. On accepted obligation debit customer liability 1000 and credit provider payable 1000. Settlement debits payable and credits simulated reserve. A failed settlement leaves the payable and opens investigation. Cancellation after recognition requires approved compensation. A confirmed return first restores reserve against payable, then clears payable against the original customer liability. Inbound credit would debit provider receivable and credit customer liability, then debit reserve and credit receivable on settlement. Require independent backing, exposure caps, unique event-to-journal mapping and adjusted reserve + receivable = customer liabilities + payable per currency before enabling. The mock statement is never evidence of real collateral.

Future FX quotes specify source and target codes, minor digits, positive rational major-unit rate n/d, rate version, fee, expiry, actor, amount and liquidity reservation. Compute target minor units as round-half-even((sourceMinor − sourceFee) × n × 10^targetDigits / (d × 10^sourceDigits)) with unbounded integer intermediates and checked endpoints. Retain exact residual numerator by currency pair and rate. Never credit fractional minor units. Reconcile residuals through approved rounding accounts when whole units accrue. Example synthetic USD 10.00 at JPY 150 per USD yields JPY 1500 before fees. Debit USD customer liability and credit USD platform inventory or clearing plus fee revenue. Debit JPY platform inventory or clearing and credit JPY customer liability. Balance each currency independently. Enforce funded inventory and liquidity caps under sorted account locks. Settle clearing against explicit currency reserves. Compensate both original legs at their original quantities and fee policy under one transaction. Reject expired quotes, stale rate versions, unavailable inventory or insufficient return funds. Neither quote API nor FX execution is enabled.

## Incident response

1. Restrict writes if a discrepancy is confirmed. Preserve receipt, instruction, event IDs and scan evidence. Do not paste session credentials into notes.
2. Inspect posted and available separately. Investigate source status, age, matching keys, risk version, approval deadline and existing resolution. Release only an eligible open review. Never edit an event or balance.
3. On connection loss recover by original key. On a provider sequence gap inspect the authoritative state and archived authenticated bytes. Keep unresolved items isolated. Never manufacture a settlement to clear a finding.
4. On credential compromise isolate the service, rotate secrets, revoke grants and reapply controlled provisioning. Investigate accepted actors and postings. Run a fresh scan and require independent CONTROL approval before reopening.
5. A clean scan cannot establish absence of compromise. Escalate unresolved differences and retain restrictions.

## Acceptance and traceability

| Condition | Observed verification |
|---|---|
| Preserve existing V6 history | Flyway upgrade to V8 on 16 journals and 32 postings. Ordered full-row exports had identical SHA-256 f6118815e8e72cc468f5746f2c382fb15fbbb684aab4a3e8ef7f035ede85ddcd. Separate lab compared six earlier records. |
| Enforce scopes and dual control | LedgerTest restoration, expiry and reassignment. lab.py risk_checks races proposal withdrawal vs approval, recovery execution vs revocation, withdrawal and reassignment. Direct runtime EXECUTE returned false for all five private helpers. |
| Protect available funds | LedgerTest reserveAndConsumeOnce verified replay, conflicting payload, suspension, reversal blocking and four duplicate consumption attempts. risk_checks serialized competing holds and consumption vs release and observed rollback after injected posting failure. |
| Explainability | lab.py signals asserted R01–R10 and observed concurrent prior counts 0 through 9, disabled actor denial, gate enforcement and false-positive evidence. |
| Model agreement | Seeds 42, 780301 and 20261213 ran 480 USD/KWD model steps. Seed 50071 checked another 100 reservation steps, including available amounts, duplicate dispositions and conservation. |
| Real interruption | Disposable backend termination, isolated deadlock 40P01, real timeout 57014 and Java child termination while writes waited. No partial funding, orphan INTERRUPTED, scheduled CLEAN and retained BLOCKED case. Both local database diagnostics returned zero findings. |
| Provider lab | Real dispatcher child killed after acceptance, injected lost response and timeout, four concurrent duplicate deliveries, invalid signature, altered body, stale timestamp, stale sequence, rollback-only statement discrepancies and gap redrive. Independent protocol only. |
| Frontend | Four Chromium journeys passed on the patched image. New workflow verifies independent assignment, release and balances. Existing workflows cover transfers, recovery, two lost responses and authentication. No end-to-end provider payment or complete accessibility certification. |
| Local builds | 37 Java tests, zero skipped. Six Vitest tests including OpenAPI. SpotBugs zero. TypeScript, Vite, Maven, image build and smoke passed. npm audit and OSV Java archive reported no findings. |
| Image | Initial OSV JSON detected 22 distinct advisory IDs across Alpine package families. Updated nine packages with signed APK repository metadata and version floors. Rescan reported zero advisories across 139 package entries. [Scan](image-scan.json) and [minimal CycloneDX inventory](image.cdx.json). Dynamic package availability limits byte reproducibility. PostgreSQL image not covered by this result. |

### Experiments and measurements

Follow README and [Phase 4 setup](phase4.md). Use Python 3.12 with the hashed lab requirements. Export local DB_PASSWORD and APP_PASSWORD. Use an isolated cluster only. Run python scripts/lab.py, then separately append kill, benchmark or api as one argument. Run python scripts/provider_lab.py --measure. Run without -O. Measurements replace the corresponding JSON captures. See [ML reproduction](models.md).

AMD EPYC 9V74, three visible CPUs, two-core quota, 8 GiB cgroup, Linux x86-64, PostgreSQL 17.12 in Docker, Python 3.12.14 and psycopg 3.3.10. Same lab methodology as [V6](baseline.json), local direct SQL. Twelve transfer and balance warm-ups, five reversal and risk warm-ups, one warm-up scan. Four-worker hot-pair test includes setup. Funding setup now requires review. [Raw measurements](risk-baseline.json) and plans at [100](risk-plan-100.txt), [500](risk-plan-500.txt), [2000](risk-plan-2000.txt) initial source postings.

| SQL operation | Samples | V6 median ms | V8 median ms |
|---|---:|---:|---:|
| Posted balance, 100 / 500 / 2000 lines | 200 each | 0.241 / 0.331 / 0.548 | 0.331 / 0.397 / 0.865 |
| Transfer, same sizes | 100 each | 3.088 / 3.599 / 8.277 | 4.936 / 5.277 / 11.225 |
| Contended transfer | 200 | 25.165 | 49.875 |
| Full reversal | 100 | 6.812 | 9.478 |
| Reconcile 2516 journals | 10 | 20.865 | 346.643 |
| Risk rejection including persistence | 100 | — | 3.857 |
| Evaluation and hold creation | 100 | — | 8.723 |

Concurrent throughput fell from 139.83 to 70.67 operations/s, p95 91.588 ms and p99 337.183 ms in V8. No observed unexpected errors. Short, shared-host samples include environmental contention and cannot isolate causality. The legacy balance query measures posted only. Increased reconciliation cost warrants profiling the new joins and projections before optimizing. No production capacity inference.

[Protocol lab timings](provider-timing.json) use one client and 100 samples each. Median local intent plus outbox 2.519 ms, authentication plus inbox 0.794 ms, authorization consumption 2.254 ms, single-record statement inspection 0.520 ms. The consumer completed 100 events in 0.240 seconds. Five stale deliveries warmed the event path. These figures exclude network transport. Browser durations are test suite elapsed times only.

[Loopback API timings](api-timing.json) use one client against a separate Java 21 jar with runtime grants. Each sample includes a fresh CSRF GET, cookie handling and the POST. Ten warm-ups then 100 calls per group. One-unit transfers measured median 36.133 ms, p95 58.156 ms and p99 65.674 ms. A lab-only policy with one-unit review threshold produced expected 409 reviews at median 15.471 ms, p95 28.174 ms and p99 39.684 ms. Zero unexpected errors. Starting 90,000 minus 110 posted and 110 reserved left 89,780 available. Reconciliation returned clean. No UI or network provider latency is implied.

## Phase 6 proposal • performance engineering and distributed reliability

1. Establish repeatability. Freeze the V8 workload, retain raw samples, alternate baseline and candidate on the same machine, record CPU throttling, memory, WAL and background traffic. Use five independent runs per configuration. Vary history from 100 to 100,000 lines, clients 1/4/16 and hot pairs vs independent wallets. Include replays, reservations, releases and policy changes. Report error counts and confidence intervals.
2. Diagnose before optimization. Capture EXPLAIN ANALYZE BUFFERS for spendable, hourly rules, risk_status and each reconciliation branch on disposable data. Collect pg_stat_statements, wait events, lock graphs, Hikari acquisition times and JVM allocation profiles. Separate admission, commit and response time. Benchmark with and without concurrent scanning.
3. Prototype incremental projections only after identifying cost. Compare bounded indexes and pre-aggregated joins first. If necessary maintain rebuildable journal checkpoints with per-wallet versions and a verified tail. Reservations must expire correctly without relying on cleanup. Check against an independent replay after every randomized sequence. Never use an eventually consistent cache for spending authority.
4. Add private telemetry and alert experiments. Budget tail latency, monitor oldest pending review, scan age, lock waits and dead letters. Test collector outages. Require stable low-cardinality metrics and no identifier leakage.
5. Run two Spring instances with shared PostgreSQL. Design session continuity and revision invalidation before failover. Add fenced scan ownership, dedicated worker grants, lease renewal and dead-worker detection. Kill nodes before and after durable acknowledgments, simulate partitions and promotion on disposable infrastructure, record recovery time and data loss. Keep financial reads on the authoritative writer. Never allow split-brain posting.
6. Before connecting settlement, build provider payable and clearing subledgers with immutable events, least privilege, payload-bound instructions, provider statement imports, nonnegative availability checks and an independent oracle. Require fault-injection, duplicate delivery, browser and balanced per-currency tests. Consider a broker only if measured outbox lag, replay demand or consumer isolation justifies its operational cost.

Release gates are zero unexplained accounting differences, no duplicate effects, no privilege regressions and repeatable performance evidence. Any invariant failure stops the trial. Preserve test data for diagnosis and roll back code or projections without deleting journals.
