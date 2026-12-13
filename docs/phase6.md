# Phase 6 · Where the scan spent its time

Simulation only · Engineering case study and verification record · [Pull request 6](https://github.com/mbabazielroy/Sendly-core/pull/6)

## Decision

Keep direct ledger admission. Ship the narrowly scoped scan setting and recovery fixes for review. Keep projections and mock settlement outside the application. A scan met its laboratory target. Contended transfers missed theirs. This branch is unsuitable for real funds, public deployment or guarantees about capacity.

PR 5 merged into main at 4a40a76. The compared feature tip efd97ac and main had identical trees. V1–V8, application, provider simulator and historical experiments were present. No stacked dependency. See [review](audit6.md), [pre-run targets](acceptance6.md), [evidence](evidence/) and [practice guide](guide6.md). The bootstrap files and raw observations live in the same Git history as the changes.

![Offline comparison of six database runs and a separate burst test](evidence/dashboard.png)

## Method and results

Reproduce on an isolated Linux environment with the README build, provisioned roles and scripts/lab-requirements.txt installed with pip --require-hashes. Provide DB_PASSWORD for the disposable database creator and APP_PASSWORD for child Spring processes. Keep those credentials out of shell history and artifacts. Never point these labs at shared infrastructure. Run from the repository root, with Python assertions enabled. Use new directory names to preserve the record.

```sh
for n in 1 2 3; do sh scripts/measure.sh replicate-v8-$n 8; done
for n in 1 2 3; do sh scripts/measure.sh replicate-v9-$n 9; done
PROFILE_RULES=1 sh scripts/measure.sh repeat-profile 9
python3 scripts/summary6.py
python3 scripts/load6.py
python3 scripts/load6.py --sustained
python3 scripts/scale6.py
python3 scripts/recovery6.py
python3 scripts/nodes6.py
python3 scripts/lab.py kill
python3 scripts/lab.py api
python3 scripts/provider_lab.py --measure
```

summary6.py reads the frozen base1–3 and after1–3 folders. Use a disposable checkout for commands with fixed output paths. measure.sh records host settings and samples cgroup CPU microseconds and memory bytes once per second. This is whole-environment usage, including cache and background tasks. AMD EPYC 9V74, two CPU quota, 8 GiB cgroup limit, local container volume on overlay-backed lab storage, no fsync bypass. PostgreSQL 17.12, shared buffers 128 MiB, work_mem 4 MiB, 100 connections, synchronous commit on. No preloaded pg_stat_statements. Python 3.12.14, psycopg 3.3.10, autocommit. JVM and JDBC pool excluded from the database comparison.

The V8 ceiling recreates Phase 5 before V9. Fixed distribution, generated UUIDs, no stochastic workload seed. Fund and approve an EUR source, warm with 12 one-unit transfers and reads. Grow to 100, 500 and 2,000 source lines, sampling 200 reads and 100 transfers per stage. Then four connections each perform 50 closed-loop one-unit transfers on the same pair. Throughput includes worker startup. Percentiles use ranked request times. Prepare 105 further transfers and approvals, warm five reversals, time 100. Time ten full scans at 2,516 journals. Measure risk declines and holds separately with 100 of each after warm-up. Verify 10,500 reserved and clean final scan. Expected declines are not successful payments. Timers, durations, warm-up, samples, counters and plans are in each run directory. Scripts fail on unexpected results.

|Run|Writes/s|p50 ms|p95 ms|p99 ms|Scan median ms|Transfer median at 100 / 500 / 2k ms|
|---|---:|---:|---:|---:|---:|---|
|V8 1|96.11|38.205|57.787|83.307|187.733|3.899 / 5.278 / 9.336|
|V8 2|95.62|36.240|58.576|104.630|180.180|3.782 / 5.240 / 9.210|
|V8 3|87.46|39.957|59.547|108.324|172.597|4.569 / 5.734 / 10.270|
|V9 1|92.68|36.004|68.873|129.502|27.976|4.883 / 6.140 / 9.793|
|V9 2|85.91|43.527|64.938|102.288|28.224|2.916 / 4.253 / 10.794|
|V9 3|97.22|38.055|55.410|96.857|23.517|4.773 / 5.081 / 8.863|

All six completed 200 concurrent writes each without reported errors. Across runs, mean of scan medians fell from 180.17 ±18.80 to 26.57 ±6.58 ms. Throughput was 93.06 ±12.07 then 91.94 ±14.14/s. Approximate 95% Student t half-widths use three run summaries per cohort and two degrees of freedom. Ordering, warm caches, host interference and few repeats limit inference. Mean cgroup utilization was 50.3% and 48.8% of quota. Mean sampled peak usage was 1,972 and 1,970 MiB. See stats.txt in table order followed by CPU and memory. A separate rule profiling run reached 83.88/s, p99 235.708 ms and scan median 27.44 ms. Keep it separate by design. The historical 70.67/s and 346.643 ms were not reproduced exactly. No reliable transfer gain. The 200/s lower target and 20/50/100 ms latency goals failed as a group.

### Profiling and counterfactual

Inspect [fullon](evidence/base1/fullon.txt), [fulloff](evidence/base1/fulloff.txt) and [V9 with JIT off](evidence/after1/fulloff.txt). The combined estimate crosses jit_above_cost 100000. In base1, compiling 285 functions consumed 136.238 of 164.523 ms. The same view without JIT took 36.798 ms. Individual legacy, risk and reserve queries took 22.965, 2.829 and 1.136 ms with JIT off. Extra joins matter, but compilation better explains this run. Historical Phase 4 timing alone cannot establish causality. V9 sets jit off only inside finish_scan. Manual SQL outside the function may still compile. Repeat at larger scale before extending the setting.

[Individual EXPLAIN ANALYZE plans](evidence/profile/) with shared buffer statistics isolate audit link 8.186, shape 7.081, currency 6.479, risk link 3.184, imbalance 2.132, reserve 1.836, compensation 1.490, customer balance 1.259, over-reservation 1.190, budget 0.439, duplicate reversal 0.064 and classification 0.014 ms. Plans share work in the combined query, so adding these durations would mislead. Keep full scans. A high-water journal ID misses late audits, changed reservations and corrections to relations. Future incremental checks need dirty-account tracking and periodic independent full sweeps.

### Scaling experiment

scale6.py creates temporary two-leg fixtures with 101 pairs, initial reserve funding, alternating transfers and separate USD and EUR units. It verifies cardinality, journal balance, currency agreement, nonzero amounts, every running liability and each currency total. These simplified tables lack the application’s events, risk and transaction overhead. The first hot wallet participates in exactly a tenth of journals. Thirty reads follow an analyzed plan per method.

|Journal pairs|Hot lines|Basic median ms|Extra index present ms|Precomputed ms|Extra bytes|
|---:|---:|---:|---:|---:|---:|
|1,000|100|0.2444|0.2118|0.1391|81,920|
|10,000|1,000|0.2905|0.3957|0.1158|647,168|
|100,000|10,000|1.2219|1.1629|0.2437|6,332,416|
|1,000,000|100,000|12.4178|12.7640|0.1241|63,102,976|

At 2 million legs the planner still used legs_account_idx with a bitmap heap scan. Reject the additional INCLUDE index here. Scale.json (lowercase filename) includes index build durations. Future writes would maintain an extra index. Sustained write amplification and vacuumed visibility-map effects are unmeasured. No production table partitioning, locking relaxation or caching change.

### Separate workloads

The API measured one logged-in cookie jar, fresh CSRF fetch per request, loopback child Java 21, default application pool and JVM settings. After warm-up, 100 transfers had 24.494/35.975/42.420 ms median/p95/p99. One hundred hold responses had 15.142/26.649/40.104 ms. Both series had zero unexpected errors. Neither measures login or browser render time. Browser duration is acceptance-suite time. No subtraction from database numbers to estimate authentication overhead.

load6.py mixes one read per four writes and scans during the burst and after it. Each worker issues 25 requests. At 16 clients on a shared pair it observed 86.2 mixed operations/s and up to 15 lock waiters. Separate pairs reached 173.1/s with zero sampled lock waits. Four clients saw 148.6 and 220.2 respectively. Single-client initial runs were 158.7 and 102.0, cooldown 123.9 and 135.2. Short closed-loop batches include monitoring overhead and omit queueing outside the clients. Polling every 20 ms can miss waits. Histories grow across stages. These observations support contention as a concern without isolating every SQL cost. Do not substitute mixed rates for the transfer target.


In the longer probe the shared pair completed 5,000 requests in 51.540 s at 97.0/s, p50/p95/p99 37.45/81.98/195.91 ms. The separate pairs followed for 5,000 in 25.222 s at 198.2/s, 11.47/39.69/57.51 ms. Two 25-request cooldowns reached 56.1 and 49.4/s on the enlarged history. All final expected balances, independent oracle checks and scans passed. This is a short sustained run. An hours-long soak, open-loop arrival schedule, steady-state GC and failover under sustained load remain open.

## Accounting and projection runbook

```text
Authenticated browser → local route cookie → Spring A or Spring B
                                                ↓
                           same PostgreSQL primary, separate sessions
                           ├─ instruction → risk_event → active reservation
                           ├─ journal → two postings → wallet_balance
                           └─ accounting_fault → findings → financial gate

Separate database only     posting → candidate totals ↔ independent rebuild
Separate protocol lab      intent + outbox → mock → signed inbox → statement check
```

An 80,000 minor-unit USD issue debits reserve and credits customer liability. Review of 55,000 leaves 80,000 posted and 25,000 available. Release frees the hold. Consumption reduces the payer liability by a debit and increases the recipient liability by a credit while retiring the hold inside the same transaction. Compensation posts inverse legs. A reversal must respect other holds and never restores gross issuance budget. A different browser can inspect committed instructions under the same account. The server cannot reconstruct a request that never arrived. Check status and retry only with the same original key and payload.

V9 changes no journal or posting. Direct aggregation avoids duplicated authority but grows with history. A synchronous trigger adds hot row writes and potential deadlocks. Async materialization can lag. Checkpoints require a commit-consistent frontier because IDs can be allocated before older transactions commit. A hybrid could materialize posted totals and derive reservations live under the same locks. None replaces current admission.

The lab candidate in scripts/projection.sql adds signed integer deltas into numeric totals, counting posting rows per account as a diagnostic version. A posting insert triggers once and rolls back with the transaction. Existing immutable journal keys prevent replay inserts. There is no separate consumer or public adjustment grant. The counter is not a fencing token. Reservation events and expiry remain live. Independent Python code reconstructs customer liabilities, currency, inverse lines, active holds and availability without using candidate totals. It does not independently reproduce every audit or policy rule.

**Maintenance procedure.** Stop financial writes, drain transactions and verify a backup. In an isolated restore, run recovery6.rebuild inside one transaction with SHARE lock on posting. Delete only candidate rows, group immutable postings by account, compare totals and counts with drift, then commit. Empty accounts imply zero. Recompute live holds at a common observation time before comparing available funds. On mismatch keep writes disabled and investigate. The lab introduced a one-unit error, terminated the PostgreSQL backend before rebuild commit, observed persistent drift and retried successfully. Live online cutover, multiple concurrent rebuild owners and trigger write overhead need further validation.

## Two-node reliability

scripts/nodes6.py runs two Java 21 child processes, 224 MiB max heap each, four Hikari slots each. The temporary loopback router round-robins new sessions, keeps an HttpOnly route cookie and never replays a mutation. It checks health before the experiment. Use only in the disposable lab. No TLS, production routing, automatic dead-node removal or shared session store. An attacker changing the route cookie cannot obtain authority from it.

Concurrent identical funding via two logins gave one journal and the same receipt. The same pending hold was visible to both. Foreign and unknown instruction cursors returned empty. The ISSUE-only administrator could not fetch the RISK queue. A deliberate table lock on the disposable instruction table occupied four backend sessions during six outstanding reads. All six returned the expected records after release. This tests saturation and recovery before timeout. Killing one node returned 503 on its route. The other node retained its session. A fresh login recovered 25,000 available. Removing issuer scope invalidated both surviving sessions with 401. Scan and independent oracle passed. LAB_JFR=1 captures a short private recording on the survivor and discards it. The two-second summary includes 24 park events, one GC and 20 execution samples. No causal latency attribution from such a short sample.

Session options remain local affinity with login after loss, JDBC Spring Session with indexed expiry and extra writes on the primary, or Redis Spring Session with TTL, another credential, outage and stale-state path. Prefer measuring JDBC first. Preserve revision checks on every node. Neither store was deployed or benchmarked. More application replicas multiply pools and scheduling attempts while the hot wallet still serializes in PostgreSQL. Reserve database slots for scans, migration and incident handling.

## Delivery and settlement boundary

In scripts/provider_lab.py intent creation and enqueue are atomic. SKIP LOCKED leases carry owner UUID and monotonically increasing attempt. Failures back off exponentially. Exhaustion records an incident and isolates work. Only the current unexpired attempt can complete READY work. The provider key remains stable across owners. The signed inbox deduplicates event identities and checks instruction reference, amount, currency and sequence. A sequence gap can be redriven using original verified bytes after investigation. Operator redrive is a lab procedure. There is no public webhook or general redrive API.

Four workers dispatched 100 distinct commands at 449.21/s with the initial short deadline and 357.47/s with the final configuration. One sample per configuration, no attribution to deadline alone. A real child died after external simulation acceptance. Lost acknowledgement and another attempt produced one provider record. Expired ownership, wrong owner/token, terminal duplicates, timeout exhaustion, invalid signatures, delayed messages, failure, cancellation and statement faults are exercised. These are command rates, with no customer settlement. No exactly-once network claim.

|Option|Ordering and replay|Pressure, recovery and cost|
|---|---|---|
|PostgreSQL outbox|Transaction durability, per-intent sequence and retained rows|Poll in bounded batches, lease reassignment, vacuum and primary I/O cost|
|RabbitMQ|Queue ordering affected by redelivery, acknowledgements and dead-letter routes|Prefetch bounds outstanding deliveries, durable quorum queues require separate nodes, historical replay needs retention design|
|Kafka|Partition by instruction for ordering, offsets and retained replay|Consumer lag, rebalance and partition sizing, extra storage and brokers|

Keep PostgreSQL until measured backlog or independent replay consumers justify a broker. Both broker alternatives still need transactional publication and consumer deduplication.

### Proposed settlement contract, disabled

For USD 25.00 inbound, authorization alone records pending state. If acceptance creates a binding claim, debit provider receivable 2,500 and credit pending customer liability 2,500. On confirmation debit simulated reserve and credit receivable, then debit pending liability and credit wallet liability. Failed acceptance unwinds pending entries only. For outbound reserve 2,500 first. On binding acceptance consume the hold, debit wallet liability and credit provider payable. Settlement debits payable and credits reserve. A definitive pre-settlement failure compensates the obligation. An uncertain response preserves the obligation and triggers status inquiry. Cancellation requires provider evidence. A confirmed return needs a new linked inverse journal with fresh admission, liquidity, restrictions and nonnegative available checks. Where recovery would overdraw a wallet, escalate a case. Never sum unlike currencies.

Before enabling this design require scoped provider principals, bounded raw bytes, key ID and rotation overlap, timestamp tolerance, constant-time signature verification, durable event identity and exact matching to a pre-authorized instruction. Webhook data cannot select accounts. Serialize on intent and existing admission order, bind unique settlement keys, enforce budgets and independently compare statements with journal legs, returns, currency, missing and duplicate records. Existing statement comparison cannot detect incorrect customer credits or debits. No executable FX. Retain the rational-rate, currency precision and residual design from Phase 5.

## Restore and verification matrix

|Evidence under docs/evidence|Conclusion and scope|
|---|---|
|verification.txt|37 Java tests including PostgreSQL, zero skips and SpotBugs findings, six frontend tests, TypeScript/Vite, npm audit and four Chromium flows. Docker image built and smoke tested. Post-browser accounting_fault returned zero rows.|
|model.txt|Reference seeds 42, 780301, 20261213 and reservation seed 50071, concurrent holds, budget and gate races, real deadlock 40P01, terminated connection, statement cancellation 57014, isolated duplicate audit activated READ_ONLY.|
|recovery.log.txt and recovery-repeat.txt|V8 synthetic history survived V9. Identical finding tuples on clean and injected duplicate-audit fixtures. Replacement claimant race, rollback, reversal and terminated rebuild verified.|
|kill.txt|Child JVM killed during blocked work. Rollback, overlapping scan 409, orphan marked INTERRUPTED, scheduled CLEAN, blocked recovery case retained.|
|nodes-jfr.txt, worker-final.txt|Real JVM and Python child loss, pool occupancy, durable replay, worker fencing. Lost responses also simulated in browser tests.|
|scale.json, sustained.json, load.json and run folders|Separate read-only fixture, mixed and hot-write distributions. No long-haul SLO evidence.|
|*.osv.json, *.cdx.json, gosu.json|Extracted package evidence and advisory ranges. See review for remaining exposure.|

pg_dump -Fc captured 140,360 bytes in 1.105 s. pg_restore --exit-on-error -1 into a newly created database took 1.012 s. A second sample took 0.560 and 0.963 s respectively. The generated database alone is dropped at completion. Compare ordered SHA-256 histories of journals, postings, instructions, risk events, security events, case events and recovery cases. Rebuild projection, run independent oracle and full scan, replay original funding key and confirm history unchanged with the 55,000 hold intact. Restore uses the same server roles and a tiny fixture. It does not recover sessions, provider worker state, globals, WAL or point-in-time data. For an incident, preserve the original, suspend workers and writes, restore separately, reconcile before cutover, reassess expiry against current time and require independent approval to resume. No RTO or RPO guarantee.

![Customer sees a reserved transfer](evidence/reservation.png)

![Administrative investigation](evidence/risk.png)

## Monitoring and model review

Existing admin-only Actuator metrics expose financial operations, timers, scans, JVM and pool data. Generate the offline snapshot with node evidence.mjs from frontend after npm ci. The companion Grafana JSON is a proposed dashboard for a future private Prometheus registry. No live scraper, Grafana service, tracing exporter or public endpoint was added. Proposed indicators are clean completed scans, oldest pending instruction, active holds, lock waits, oldest unacknowledged event and dead letters alongside latency. Investigate any critical finding immediately, missing two consecutive scheduled runs or sustained saturation. Never use UUIDs as labels. Propagate correlation IDs through API, risk, JDBC, scan and delivery spans. Sample 1% initially, scrub cookies, SQL values, request bodies and session secrets, expire after 24 hours and measure overhead before enabling.

Offline rerun with seed 51403 and single-threaded BLAS/OpenMP used scripts/infer6.py. Test comprised 71 positives among 4,000 rows. Validation-selected forest threshold 0.30 yielded synthetic test F1 0.8261 and shift 0.8319. The rule proxy scored 0.1357 on test. Median warmed batch inference across 30 repetitions was 0.303 ms logistic, 0.116 tree, 11.841 forest and 8.674 boost. See risk-ml.json for calibration, confusion and precision-recall data. Scenario-conditioned feature generation makes separation easier. With only 71 positives, one miss moves recall by 1.41 percentage points. Random independent streams do not test time, household or cross-device leakage. Hold out later cohorts and related identities, perturb missingness and recalibrate before any shadow trial. No model controls money.

## Phase 7 proposal

1. Close open trust and measurement gaps locally first. Rotate service credentials, split scheduler and web roles, validate a rebuilt database helper, rehearse key rotation and run sustained saturation with request arrival timestamps. Add currency-specific risk versioning and a safe voluntary investigation handoff. Finish settlement verification or omit settlement entirely.
2. After explicit budget approval, provision a private synthetic environment with IaC, cost limits, short-lived CI identity, pinned signed artifacts, isolated network, managed PostgreSQL and two stateless instances behind TLS. Load-test JDBC sessions and revocation before considering Redis. Gate migrations on restore compatibility. Keep prior app images and use additive schema rollout.
3. Enable encrypted backups, WAL archiving, point-in-time recovery and independently controlled restore credentials. Rehearse loss of an instance and a database in isolation. Measure time to validated service and last recovered commit. Verify pending holds, replay keys, worker fencing, immutable hashes and a clean scan before operator-approved traffic switch.
4. Publish sanitized diagrams, repeatable experiments, failing cases and an AI assistance disclosure. Demonstrate rollback and a missed target alongside the scan improvement. No live credentials, personal data, paid deployment or public administration surface.
