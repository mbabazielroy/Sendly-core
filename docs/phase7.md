# Sendly Core · v1.0.0-rc.1

**Local financial infrastructure simulator | Engineering review | 13 December 2026**

A failed browser response leaves the sender with a practical question. Did the transfer commit? Sendly Core stores an authenticated instruction, a permanent retry key and the resulting journal together. Its users can inspect a receipt after reconnecting. Operators can investigate a held transfer or compensate an eligible mistake without altering the original evidence.

This AI-assisted portfolio demonstrates Java 21, Spring Boot, Spring Security, PostgreSQL, React, TypeScript, Docker and GitHub Actions. Every identity, monetary claim and provider interaction is simulated. No external payment rails or real customer data are required. [PR 7](https://github.com/mbabazielroy/Sendly-core/pull/7) is the review boundary. Only the repository owner may authorize merge, licensing or publication. The existing repository is public. The application is restricted to trusted local demonstrations.

![Synthetic wallet dashboard](verification7/wallets.png)

## 1 · Design and release scope

```text
Browser on localhost, port 8180
  ↓ HTTP on loopback only
Spring Boot + React     → secure session checks → service authorization
  ↓ sendly_app                                      ↓
Private PostgreSQL 17   ← controlled procedures ← risk and approval checks
  ├─ immutable journals and signed postings
  ├─ permanent instructions and event-derived holds
  └─ full diagnostic → findings → restriction gate
Separate one-shot Flyway process → owner-only DDL
Separate operator logins → currency threshold proposal and approval
Offline only → classifier, provider simulator, projection, two-node lab
```

|Classification|Scope and primary evidence|
|---|---|
|Implemented and verified|Synthetic registration, bcrypt login, expiry and ownership checks, multi-currency wallets, Money, balanced funding and transfers, permanent retry, compensation, recovery cases and dual approval, issuance limits, deterministic risk, holds, gates and scans. See AccessTest, LedgerTest, MoneyTest, lab.py, release7.py and browser workflows.|
|Implemented with limited verification|V10 SQL threshold operations, private Actuator metrics, credential rotation procedure, logical restore and isolated Compose. Disposable fixtures and clean CI provide evidence within specific conditions.|
|Experimental|Two JVMs and routing, worker delivery, independent models, rollback-only fault fixtures, projection, offline ML and benchmark probes.|
|Documented design|Private cloud contract, collector dashboard, continuous recovery, provider clearing and FX accounting.|
|Deferred|Shared session store, complete scheduler isolation, live observability stack, prolonged endurance, online projection cutover, integrated settlement and executable FX.|
|Out of scope|Real credentials, real payments, actual identities, bank integration, compliance certification, commercial capacity claims and unrestricted public access.|

### Financial case study

```text
member 1 ── * wallet 1 ── 1 ledger_account 1 ── * posting * ── 1 journal
member 1 ── * instruction * ── 1 risk_policy
instruction 1 ── * risk_event         journal 1 ── * recovery_case
threshold_request 1 ── 0..1 threshold_decision ── 1 risk_policy
journal 1 ── 0..1 inverse journal    recovery_case 1 ── * case_event
```

A USD 750.00 issue adds 75000 minor units to the reserve asset by debit and to the wallet liability by credit. A reviewed USD 600.00 transfer leaves 75000 posted, 60000 reserved and 15000 available. Release restores availability without posting. Approval consumes the hold and posts a debit to the payer liability and credit to the payee in the same commit. A subsequent compensating journal reverses those signs only when the recipient can cover the debit and current authority permits it. Otherwise the recovery remains unresolved. Reversing funding never resets gross issuance limits.

The API transports integer strings. Java validates scale and limits. React uses BigInt. PostgreSQL checks references, currency, uniqueness and complete journals. Locked admission protects against overspending. Reconciliation independently checks shape, imbalance, currency, classification, negative balances, reserves, compensation, duplicate reversals, audit linkage, budgets, availability and risk linkage. Corruption triggers a restriction rather than an automatic rewrite.

![Reservation visible during review](verification7/reservation.png)

### Security and governance

The V10 migration fixes a stale-authority risk. Revisions cannot decrease. Status, password, role or scope changes advance them. This includes a disable and re-enable sequence. A compromised application login could still update credentials or misuse trusted actor metadata. See the independent audit.

V10 attaches a currency to an approved R01 hard decline and R02 review threshold. The historical null scope remains a global fallback. The applicable policy is the highest version for the currency or global scope. EUR can be version 2 while USD remains version 1. Velocity, lifetime and other amount heuristics are unchanged. An affected pending decision cannot consume after a policy change. Release remains possible. A committed receipt retains its original key. No market rates are inferred.

Two independently mapped database logins with active CONTROL scope are required for configuration. Their login names come from session_user. The web login cannot execute either threshold function. Proposals expire in 15 minutes. Approval takes the risk_epoch write lock before validating the prior policy, maker revision and checker authority. Admission takes a shared epoch lock. The concurrency test allows either legal ordering and checks the actual journal result. Owner mapping changes require a maintenance window. Privileged operators or two colluding administrators remain a trust risk.

![Independent review queue](verification7/risk.png)

## 2 · Performance case study

![Measured scan and mixed workload results](verification7/comparison.png)

Phase 4 reported 20.865 ms per reconciliation. Phase 5 reported 346.643 ms after adding risk data. These historical runs changed schema and environment. Phase 6 reproduced V8 and V9 three times each. The mean of scan medians moved from 180.17 to 26.57 ms. The corresponding hot-pair throughput moved from 93.06 to 91.94 writes/s. The scan improvement did not solve contention.

Phase 7 used the same 2516-journal workload and scripts/measure.sh before V10. One new run per ceiling used PostgreSQL 17.12, two CPU quota, 8 GiB limit, Python 3.12 and psycopg. Each timed ten scans and 200 concurrent writes across four workers on one EUR pair. Preserve the historical and fresh observations separately.

|Fresh control|Median full scan|Hot pair writes/s|Median transfer|
|---|---:|---:|---:|
|V8|151.833 ms|110.89|30.764 ms|
|V9|24.688 ms|121.81|28.264 ms|

The median scan difference is about 83.7% for this pair. No confidence claim from a single pair. The 200 writes/s and 20 ms median targets still fail. Additional joins and compilation were competing explanations. V8 fullon shows 164.661 ms compilation within a 190.643 ms instrumented query. V9 scopes jit=off to finish_scan, leaving the manual SQL plan free to compile. Every rule remains.

**Larger-data check.** scripts/jit7.py created 20 wallet pairs via controlled funding and transfers. At each size it analyzed statistics and alternated three on and three off runs of the same complete accounting_fault query in one read-only repeatable snapshot. Full scan and oracle followed. At 2516 journals the medians were 28.094 vs 27.041 ms. PostgreSQL did not compile the enabled plan. At 10000 they were 255.321 vs 97.774 ms with 180.455 ms compilation in the separate enabled EXPLAIN. No observed regression here. Cardinality, history mix and planner estimates matter. This is query timing, excluding the run bookkeeping in the historical comparison. Larger or different fixtures could cross over.

**Mixed load on V10.** Four closed-loop clients issued one balance read per four writes. The shared stage completed 8000 in 63.219 s at 126.54 operations/s. The subsequent independent stage completed 8000 in 36.300 s at 220.39/s. Two single-client cooldowns added 50 requests. Expected balances, Python oracle and scan checks passed. An earlier fixture ran out of starting units at cooldown. Its failure is retained. Container work and a disk-space incident overlapped the earlier attempt. The rerun used 9500 units per pair. No prolonged soak, open-loop admission or production capacity claim.

**Rejected optimization.** In Phase 6 the extra covering index occupied 63 MB and the largest fixture still used the older index. Precomputed reads reached 0.124 ms versus 12.418 ms for direct sums at 100000 hot postings. Those were simplified read fixtures. Keep the ledger authoritative until synchronous write cost, concurrency, expiry, reversal, independent drift detection and safe rebuild under live traffic are demonstrated. A future shadow projection should compare every account before any cutover.

## 3 · Reliability, recovery and observability

Two packaged JVMs against one isolated writer returned an identical receipt and a single funding journal. Four blocked database sessions filled one pool while six reads were outstanding. All recovered. A killed node returned 503. A fresh login recovered the reservation. Two surviving sessions returned 401 after authority changed. A second experiment killed a child JVM during blocked work, observed rollback, marked an orphan scan interrupted and completed a clean scan after restart. PostgreSQL also produced a genuine isolated deadlock 40P01 and cancellation 57014. The deliberately inserted duplicate audit reference activated READ_ONLY in a rolled-back fixture.

Keep node-local sessions for the single-node demo. JDBC Spring Session could retain sessions across replacements but would consume pool and write capacity. Redis adds expiration and network failure paths, another identity and possible hosting costs. Neither has measured justification for this release. Check live revisions regardless of session store. The temporary two-node proxy is a test helper. Unavailable routes are observed, and independent proxy termination is untested.

The separate protocol lab uses durable outbox attempts, fenced acknowledgements, signed events and a deduplicating inbox. Killing a child after mock acceptance and retrying preserved a single simulated provider identity. Four workers dispatched 100 commands in about 0.214 s. This measures dispatch only. The provider cannot settle customer balances. Keep the Phase 6 receivable and payable design disabled pending independent verification of failure, correction, return and cancellation journals.

**Recovery boundary.** V9 to V10 preserved ordered hashes across seven history tables. A disposable rehearsal restored an open case and a 55000-unit hold and replayed a prior funding key without changing history. That 154274-byte dump and restore took 0.351 and 0.399 seconds. A separate, checksummed 218192-byte archive containing 41 journals took 0.612 seconds including archive validation and 0.506 seconds to restore. Ordered financial history, wallets, policies and identities matched. The independent oracle and full reconciliation passed. Both used separate databases on the same server with existing roles. No test of cluster loss, WAL continuity or worker-state restoration. No guaranteed recovery time or acceptable loss window.

**Monitoring.** Authorized Actuator metrics expose operation outcomes, latency, Hikari utilization, JVM memory and GC. Browser checks verify role restrictions and bounded financial tag names. The operations UI shows scan status and restrictions. Keep the proposed Grafana dashboard private. No Prometheus registry, live Grafana, distributed tracing or persistent backlog collector was deployed. The two-second Phase 6 JFR sample is descriptive only. Trace overhead is unknown. Never attach cookies, request bodies, UUIDs or financial payloads to labels. Local objectives include zero critical discrepancies, zero duplicate effects, comparable median scan under 50 ms and investigation after two missing scheduled checks. These are targets without an SLA.

![Operational evidence](verification7/operations.png)

## 4 · Model review and verification

The offline generator uses seven synthetic scenarios. With seed 51403, 71 test positives among 4000 profiles and a validation-selected 0.30 threshold, the forest rerun reproduced F1 0.8261 on test and 0.8319 on shifted data. The rule proxy gave test F1 0.1357. Generator-selected features can expose scenario membership and the test stream lacks household and temporal separation. No real-world inference follows. ML has no admission authority.

|Gate|Evidence and result|
|---|---|
|Core workflows|37 Java tests, six frontend unit tests and four Playwright workflows passed. SpotBugs reported zero bugs. TypeScript and production build passed. See verification7/candidate.txt.|
|Financial integrity|Reference model seeds 42, 780301 and 20261213 plus reservation seed 50071, contention and failure probes passed. Generated model steps are not additional test cases. Post-browser accounting_fault returned zero.|
|Upgrade and restore|V10 preserved V9 synthetic history. Stale authority, stale policy, self-approval, web permission denial and competing approvals exercised in release7.py. See upgrade.txt and restore.txt.|
|Build and CI|Clean runner builds the JAR, web assets and images, initializes PostgreSQL, migrates, exercises private Compose, checks startup and graceful shutdown, scans history and images, saves inventories and checksums. Require green checks at the reviewed commit.|
|Material security|Local only. No known unresolved critical financial defect from these tests. Service and operator compromise remain high-impact assumptions. Upstream advisory analysis retained.|
|Access and cost|No public service, paid deployment, license, tag or release. CAD 0 additional deployment spend.|
|Limitations|No guaranteed availability, certification, production capacity, transparent failover, real-world ML performance or external settlement.|

## 5 · Recommendation

Proceed with a **local demonstration** and human review of the portfolio candidate. Keep public simulation hosting disabled. Approve a stable portfolio release only after reviewing the exact commit, CI, evidence, attribution and rights. A merge, release tag, publication, paid infrastructure and licensing each require separate explicit authorization.

Commercial research should begin with independent security and regulatory review, isolated service identities, authenticated encrypted restore, detailed operational governance and verified actor attribution. Follow with open-loop benchmarking, shadow projections, managed staging and recovery drills. Explore provider contracts, liquidity, FX precision and per-currency clearing only in a separate development track. None is an assertion that Sendly operates a financial institution.
