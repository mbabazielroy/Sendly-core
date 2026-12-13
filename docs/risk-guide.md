# Case study • How to pause a payment without losing money

A synthetic customer receives USD 750 and immediately tries to send USD 600. Posting before review exposes the recipient to an uncertain recovery. Editing the balance hides the cause. A separate reservation keeps every cent attributable. The review can be declined, time out or commit once. This is the central engineering decision of Phase 5. Read [the evidence](phase5.md) before demonstrating it.

## Two walkthroughs

**Admission.** In frontend/src/Activity.tsx follow the amount string and browser key into Transactions.java. Ledger.java passes the authenticated actor and checked minor units to FinancialWork.java. In V8__risk.sql, post_simulation acquires the instruction and actor locks, checks replay, locks the participants and reads spendable. R05 and R06 plus 60,000 meet the combined review condition. The instruction commits before Java returns the review disposition. No journal exists at this point. In frontend/src/Risk.tsx an independent investigator claims the alert. Follow Operations.review into review_risk. The event marks that reservation consumed inside the same transaction that calls post_checked. A database failure rolls both back. Inspect reserveAndConsumeOnce in LedgerTest.java and risk_checks in scripts/lab.py. Predict the posted and available balances before running each experiment.

**Event delivery.** In scripts/provider_lab.py trace initiate, dispatch, MockGateway.submit, envelope, receive and process. Initiation and outbox insertion share a commit. Dispatch leases work then calls the simulated provider. Killing that worker after remote acceptance leaves an uncertain outcome. Replay uses the stable key. HMAC authenticates raw bytes before JSON decoding. The inbox persists the message once. Worker transactions apply only eligible state transitions, and delayed predecessors can unblock a gap. The reconciliation view compares two projections. There is intentionally no route from the protocol lab to customer wallets. Implementing that route would require the chart extension in phase5.md.

## Forty technical interviews

1. **Why keep holds outside the journal?** V8 spendable tracks a temporary restriction on existing ownership. There is no transfer at review time.
2. **What happens when two holds need the same funds?** post_simulation serializes source access and reads committed reservations after the wait. A request exceeding availability fails.
3. **How can a hold outlive the browser?** instruction is durable. risk_status reconstructs its disposition and GET /instructions returns recent actor-owned records.
4. **What prevents repeated consumption?** The unique resolve_once index, locked instruction and permanent journal key make duplicate consumption return the existing resolution.
5. **Why record CONSUME before posting?** Within one transaction it excludes the instruction's own reservation. Any failed post rolls back the exclusion.
6. **How does a release affect accounting?** RELEASE removes the reservation from availability and creates no journal.
7. **Does expiry need a background job?** V8 derives expiry during reads. An expired hold stops reducing availability even if no worker runs.
8. **How can a reversal conflict with a hold?** It debits the original destination. compensate compares the required amount with spendable and records a blocked case when necessary.
9. **What if the sender is disabled after review starts?** The final controlled procedure checks current status and original revision. Release remains possible.
10. **What changes when a risk policy changes?** An outstanding decision tied to an older version cannot authorize a new posting.
11. **Why take an actor lock as well as wallet locks?** Velocity spans several wallets. The actor lock orders new decisions across that actor's accounts.
12. **Can an advisory hash collision cause a duplicate?** It can add waiting. Permanent equality and uniqueness use full database fields.
13. **How is payload substitution detected?** V8 compares stored source, destination, currency and amount for the authenticated actor, kind and key.
14. **Why is READ COMMITTED deliberate?** Later statements must observe the previous lock holder's commit. A stale snapshot would invalidate that reasoning.
15. **What if the issuer exceeds the current ceiling during review?** The funding trigger enforces the current gross caps during actual posting.
16. **Who can withdraw a recovery approval?** V7 allows the maker or assigned checker with current RECOVERY authority before execution.
17. **What does reassignment invalidate?** case_step clears checker assignment and approval. Historical case_event and key bindings remain.
18. **How does revocation affect a signed-in admin?** invalidate_scope advances revision. The security guard and database recheck it.
19. **What prevents a stale policy proposal winning?** decide_proposal compares the current currency policy version against the proposal baseline while holding the gate.
20. **Why keep controls for tightening immediate?** One operator can stop risk quickly. Relaxing restrictions requires independent approval and a qualifying clean scan.
21. **What is still trusted?** The service supplies actor metadata, database owners provision roles and independent identities may collude.
22. **Does R07 include insufficient-funds failures?** No. It counts persisted risk rejections. Earlier admission failures roll back and need separate telemetry.
23. **Why avoid cross-currency mean amounts?** A JPY unit and USD cent have different meanings. R08 filters by currency.
24. **Why might R06 produce false positives?** New users may legitimately transfer soon after funding. R06 alone never establishes misconduct.
25. **Does marking a false positive move money?** No. Annotation and financial disposition are separate actions in risk_event.
26. **What is a transactional outbox?** An intent and its delivery obligation commit together. A worker later delivers the stored command.
27. **What failure does an inbox address?** Durable event identity prevents concurrent delivery from producing multiple inbox records.
28. **Why authenticate bytes before decoding?** The MAC must cover exactly what the sender authenticated. Re-encoding can change those bytes.
29. **Is a timestamp sufficient for replay protection?** No. Repeated signed deliveries inside the window still need durable event identity.
30. **How is late delivery processed?** Old sequence numbers become STALE. Missing predecessors cause bounded retries and incident isolation.
31. **How can an acknowledgment be lost without losing provider state?** The gateway commits independently. A crashed dispatcher may never acknowledge its outbox lease.
32. **What does SKIP LOCKED guarantee?** It avoids waiting for claimed rows. It cannot guarantee FIFO order or unique network delivery.
33. **Why fence an acknowledgment?** An old worker's result must not overwrite a newer attempt's lease.
34. **Why separate authorization from settlement?** A recognized obligation may remain unpaid. Its payable must survive an unresolved settlement failure.
35. **Why is deterministic risk the baseline?** Its features and decisions can be reproduced and reviewed before model complexity is considered.
36. **Why avoid accuracy alone?** With 71 positives in 4,000 test rows a classifier can miss every positive and still exceed 98% accuracy.
37. **How were thresholds selected?** scripts/risk_ml.py sweeps validation thresholds for F1, then measures separate test and shift profiles.
38. **What does calibration measure?** Agreement between model output and observed synthetic label frequency. Good ranking does not imply calibration.
39. **Why is the forest result insufficient for deployment?** The generator embeds strong scenario signals and has no independently observed real outcomes.
40. **Where would you profile first?** Compare the reconciliation branches with EXPLAIN ANALYZE BUFFERS. Then separate actor lock waits from growing aggregation costs on hot wallets.

## Twenty independent programming exercises

Use an isolated lab and your own branch. For each exercise write a failing assertion, implement the change, collect evidence and describe one remaining failure mode.

1. Format posted, held and available amounts for zero- and three-decimal currencies.
2. Write a read-only query deriving reservations independently of spendable.
3. Add table-driven tests for values immediately around each amount threshold.
4. Display a translated explanation for each rule and a safe fallback for unknown versions.
5. Demonstrate that a customer cannot retrieve another customer's instruction using the API.
6. Test expiry with two database sessions and a controlled short-lived policy.
7. Assert a replay leaves minute velocity unchanged.
8. Add a regression showing three declines trigger R07 only for the correct actor and operation.
9. Implement stable cursor pagination across equal evaluation timestamps.
10. Add an investigation timeline test covering claim, note, release and duplicate release.
11. Reproduce a funding approval invalidated by a stricter gross ceiling.
12. Test that an expired recovery approval cannot be reused after reassignment.
13. Write a barrier-driven test for one ordinary spend racing multiple holds.
14. Extend the reservation model with randomized time and replayable failing prefixes.
15. Create a provider statement fixture with an unknown reference and quantify missing records.
16. Test key retirement with valid old messages inside and outside an overlap period.
17. Add deterministic jitter to lab retries and chart the effect on synchronized workers.
18. Recompute confusion matrices independently and compare two capacity-constrained thresholds.
19. Construct a new shift split that keeps prevalence fixed while changing missingness.
20. Build an indexed alternative to one reconciliation branch and compare results against every generated state before timing it.

## Ten system design exercises

1. Design scoped permissions across several operators with independent assignment, emergency revocation and audited break-glass access.
2. Design reassignment for abandoned risk investigations without releasing reservations early.
3. Specify per-currency thresholds and immutable policy rollout across concurrent writers.
4. Design multi-node reconciliation with fencing during coordinator loss and pool exhaustion.
5. Extend the chart for provider payables, short settlement and verified returns. Draw every journal.
6. Design webhook authentication for overlapping key rotation, skew and delayed redelivery.
7. Partition a durable queue while retaining per-instruction ordering and bounded incident replay.
8. Design shadow inference with label arrival delays and a hard separation from settlement authority.
9. Design a balance projection with historical checkpoints, rebuild verification and expired holds.
10. Plan a regional outage rehearsal. Define recovery objectives, writer fencing and independent reconciliation before reopening.

## Demonstration scripts

**Five-minute recruiter demo.** Prepare three isolated browser profiles with an ISSUE administrator as synthetic sender, a customer recipient and a separate RISK investigator. Minute one, explain the no-money boundary and show an empty USD wallet. Minute two, issue USD 750 and immediately request USD 600 to the recipient. Minute three, show USD 750 posted, USD 600 held and USD 150 available. Minute four, use the investigator to claim and decline. Minute five, reload both wallets, show the recovered availability and explain why there is no transfer receipt. Use fresh profiles because prior activity changes risk signals.

**Fifteen-minute technical demo.** Minutes 0–3 reproduce the hold and inspect the immutable decision. Minutes 3–6 show the actor lock, wallet ordering and available calculation in V8. Minutes 6–8 consume a separate approved hold and retry the original key. Minutes 8–10 demonstrate independent authorization and the distinction between findings and monitoring failure. Minutes 10–12 run provider_lab.py and explain the killed worker and signed redelivery. Minutes 12–14 interpret the confusion matrices and selection split. Minute 15 show the reconciliation regression, identify the first query plan to inspect and state the deferred ledger boundaries.

## Portfolio attribution

The owner supplied the objectives and constraints. Codex assisted with source implementation, test execution, measurements and this guide. No personal coding contribution or employment history is inferred. Identify AI assistance and attribute to yourself only changes or experiments you personally performed and can reproduce.

Verified project-level résumé statements:

- AI-assisted Java and PostgreSQL simulation implementing scoped financial controls, deterministic risk decisions and atomic reservation consumption.
- Project verification included 37 Java tests, four browser journeys and a separate 100-step reservation reference model.
- Offline experiment compared four classifiers and deterministic rules on 24,000 synthetic profiles across four splits.
- Disposable event harness recovered after a worker was killed following simulated provider acceptance. Customer settlement remains deferred.
