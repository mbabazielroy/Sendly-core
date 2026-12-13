# Solution notes · Open after attempting the work

## Interview answers

1. Same-origin cookies avoid a refresh-token workflow. In-memory sessions trade restart persistence and multi-node simplicity for direct logout. See SecurityConfig.java and decision 005.
2. Login changes browser authority. A forced login could put a victim in another account. Spring checks the masked session token. See api.ts and AuthController.java.
3. AuthController invalidates the previous session, saves a new context and records the sign-in time. AccessTest verifies invalidation.
4. Unicode characters take varying space. Identity.java rejects more than 72 UTF-8 bytes to avoid silently treating different passwords as equivalent.
5. Identity.java hashes before the conflict-aware insert and verifies unknown accounts against a dummy hash. Equal response shapes reduce disclosure. Verified email would address registration probing more completely.
6. SecurityConfig.java rejects an old revision even after an account is reactivated. A request already in flight can still finish. Wallet creation rechecks under a lock.
7. The upsert in SecurityConfig.java updates one source row atomically. A fixed window still permits bursts across boundaries and affects shared addresses.
8. Wallets.java gets the actor from Spring and includes owner_id in both read queries. UUID unpredictability is incidental.
9. V1__catalog_and_wallets.sql enforces the composite unique constraint. Wallets.java maps the losing insert to 409. AccessTest coordinates two requests with a barrier.
10. The owner-scoped query gives the same result for foreign and absent records. Wallets.java logs the denial internally.
11. V2 and the two status services distinguish wallet state from member access. A suspended wallet stays visible. Disabling the member revokes sign-in and sessions.
12. The credentials DTO omits role, unknown fields fail validation, V2 defaults to USER and runtime.sql grants no role writes.
13. Database mutations and their success events share Spring transactions. Session changes and database events cannot be committed atomically. See Audit.java, Identity.java and AuthController.java.
14. Future BIGINT values could exceed JS safe integers. Wallets.java returns a string and format.ts renders BigInt using currency scale. Phase 3 now projects balances from signed postings.
15. AccessTest simulates absolute expiry. The browser journey verifies Chromium behavior, not cross-browser compatibility. There is no load test, immutable external log or verified mailbox flow. See acceptance.md.
16. The reporting entity owes its customer the available amount. A credit increases that obligation. V3 assigns exactly one liability to each wallet.
17. Each currency has a fictional SIM_RESERVE asset. post_simulation debits that account and credits the recipient liability. This does not verify real assets.
18. A debit reduces a liability. Credit the destination by the same amount to preserve total obligations. Inspect economicsReplayAndOwnership.
19. Equal counts of USD and JPY minor units have no common economic meaning. V3 constrains both account and journal currency via composite keys.
20. Money.Unit defines the application scale, currency.minor_digits drives display, and the posting contract transports canonical integer text. Currency changes need coordinated changes to all three.
21. A bounded value maps directly to PostgreSQL BIGINT. Checked operations reject overflow. SQL aggregates widen to NUMERIC. See Money and the range tests.
22. JavaScript Number loses integer precision above 2^53−1. Transactions rejects numeric JSON amounts. format uses BigInt without a floating-point intermediate.
23. It can validate one amount, not the set. V3 deferred constraint triggers inspect the completed journal at commit.
24. A journal trigger catches an empty header. A posting trigger catches a later append. LedgerTest exercises both.
25. The runtime lacks direct DML grants. Triggers also reject ordinary updates and deletes by privileged writers. Owners can alter DDL, so this is not tamper-proof.
26. After TransactionTemplate returns and the server reads the committed receipt. A callback result alone can precede a failed deferred constraint. See Ledger and Activity.
27. Serialize access to the affected wallets and accounts, then read the sum in a later statement. The next writer sees the first committed debit.
28. A→B and B→A acquire the same two rows in the same order regardless of payment direction. LedgerTest.oppositeDirections verifies both effects.
29. A fresh statement sees changes made by the preceding lock holder. A fixed earlier snapshot could be stale. V3 rejects unreviewed isolation modes.
30. When an invariant spans predicates without stable rows to lock. It introduces aborts requiring fresh transaction retries. Current posting touches known participants.
31. Member share locks conflict with status updates. The winner can commit first. The waiter sees the resulting state. LedgerTest observes actual blocking.
32. SecurityConfig checks at request entry. A revocation might occur later. post_simulation rechecks the locked member. AdminGuard protects administrator status actions similarly.
33. Actor, category and UUID key identify the intent. Source, destination, currency and units form a lossless typed fingerprint. Order of JSON fields has no effect.
34. They wait unnecessarily. The full unique tuple and fingerprint still distinguish requests. See V3.
35. Forgetting a committed key could turn a late retry into another posting. The journal itself is the durable record.
36. V5 receipt links let earlier clients retain valid references while disclosing the correction.
37. execute_recovery credits reserve and debits liability, reducing both by the same amount.
38. It swaps the liability effects between two customers. Reserve stays unchanged.
39. The V5 unique original models a single full compensation. Partial recovery needs a locked cumulative amount and per-part approvals.
40. No. case_step excludes compensating journals and execution checks eligibility again.
41. It preserves an economic rejection, reason and retry identity without inventing missing funds.
42. No. V5 rechecks actual available funds at execution because spending can intervene.
43. case_step compares authenticated IDs and the table constrains maker and checker to differ.
44. The case row lock serializes REVIEW. The second sees UNDER_REVIEW and fails.
45. Captured member revisions become stale. check_operator rejects stale authority. Check the current case assignment before retrying.
46. The checker, REVERSAL operation, UUID key and immutable case binding. A reused key on another case conflicts.
47. Row locking, the stored execution key, terminal state and unique original constrain effects.
48. V8 spendable tracks a temporary restriction on existing ownership. There is no transfer at review time.
49. post_simulation serializes source access and reads committed reservations after the wait. A request exceeding availability fails.
50. instruction is durable. risk_status reconstructs its disposition and GET /instructions returns recent actor-owned records.
51. The unique resolve_once index, locked instruction and permanent journal key make duplicate consumption return the existing resolution.
52. Within one transaction it excludes the instruction's own reservation. Any failed post rolls back the exclusion.
53. RELEASE removes the reservation from availability and creates no journal.
54. V8 derives expiry during reads. An expired hold stops reducing availability even if no worker runs.
55. It debits the original destination. compensate compares the required amount with spendable and records a blocked case when necessary.
56. The final controlled procedure checks current status and original revision. Release remains possible.
57. An outstanding decision tied to a superseded applicable version cannot authorize a new posting.
58. Velocity spans several wallets. The actor lock orders new decisions across that actor's accounts.
59. It can add waiting. Permanent equality and uniqueness use full database fields.
60. V8 compares stored source, destination, currency and amount for the authenticated actor, kind and key.
61. Later statements must observe the previous lock holder's commit. A stale snapshot would invalidate that reasoning.
62. The funding trigger enforces the current gross caps during actual posting.
63. One full scripts/lab.py benchmark on a new database. Individual transfers share cache and locks.
64. It preserves a rerunnable control after V9 becomes the default.
65. Completed operations divided by elapsed batch time, including worker setup in the four-client comparison.
66. Reduce initialization effects. Twelve warm-ups do not guarantee steady state.
67. Rank the sorted durations. For 200 observations the 198th is the nearest-rank estimate.
68. Ten samples make a high percentile indistinguishable from the maximum.
69. Independent approximately normal run summaries. Three ordered repeats give weak support.
70. Closed-loop clients stop issuing arrivals while waiting, understating queues under sustained demand.
71. Reads and writes have different cost and locking. A mixed rate cannot establish write capacity.
72. They show where constraints remain and prevent selective reporting.
73. Compare fullon and fulloff on one fixture, then compare compilation time with total time.
74. No. The cost scale drives plan and compilation decisions.
75. Larger analytic queries may benefit from compilation elsewhere.
76. Prior journals can acquire late audit discrepancies, and reservations change with time.
77. Shared CTEs and different join plans invalidate that inference.
78. PostgreSQL reused a cached block. CPU and lock costs remain.
79. The largest measured plan kept the smaller index and an additional 63 MB was allocated.
80. Required values must be in the index and MVCC visibility established through the visibility map.
81. Partition pruning needs aligned predicates. Wallet histories can span all time partitions.
82. Ledger.instructions orders by evaluated and UUID, seeking strictly below the previous pair.
83. Both the cursor lookup and result rows are actor-filtered. Foreign anchors return no rows.
84. Yes. Reviews complete and expire. Refresh from the first page for current state.
85. An increase to an asset or a reduction of a customer liability.
86. Credits are negative in posting storage, so customer-facing balance negates their net.
87. Only consumption creates the authorized journal. Release and timeout remove the reservation.
88. Inverse signed legs travel through the same insert trigger.
89. Posting identity and journal replay checks precede the projection trigger. A separate consumer would need its own deduplication.
90. Many exact integer lines can overflow a bounded intermediate total.
91. V10 prevents an older authority snapshot becoming current again even if a service writes an earlier revision.
92. Existing instructions reference global immutable versions. A null scope lets them remain applicable until superseded for their currency.
93. The risk_epoch row is locked exclusively. The second checker must still match the current version after waiting.
94. A separately mapped SQL login with live CONTROL authority and execution rights distinct from the maker. See approve_threshold.
95. A modifier can replace both files. Store authenticated digests or signatures separately and encrypt before moving a dump.
96. A later filesystem layer hides it from the running container. Lower layers retain the original bytes.
97. No. The estimated cost and server settings determine compilation. Inspect the JIT section in scripts/jit7.py output.
98. Shared administrator credentials or a public write surface would permit cross-visitor effects. Use offline evidence.
99. An empty schema reveals ordering and missing-role assumptions. History exposes compatibility and replay defects.
100. The service login remains trusted, sessions are local and external security, workload and disaster recovery assurances remain incomplete.

## Programming

- **P1** Use an anchored digit pattern and a bounded integer conversion.
- **P2** Use a Java record, normalize the currency at the boundary and test equality.
- **P3** Use addExact after matching currency.
- **P4** Pad to at least four digits and split three places from the end.
- **P5** Use a composite journal and currency key.
- **P6** Insert into a hash set, collect IDs whose insertion fails.
- **P7** Use sorted index ceil(0.95*n)-1.
- **P8** Advance two cursors and prefer the left series on equality.
- **P9** Use typed Spring parameters with a 400 regression test.
- **P10** Check JsonNode.isTextual and then validate its text.
- **P11** Convert the original string to BigInt before any arithmetic.
- **P12** Use an allowlisted typed map and static default.
- **P13** Match PENDING and ASSIGNED server-side and test both.
- **P14** Increment a request generation ref and compare before applying data.
- **P15** Group by journal and currency, summing indexed legs as integers.
- **P16** Negate each signed amount and reference the original ID.
- **P17** Compare authenticated actor with immutable maker before transition.
- **P18** Sort by timestamp and event sequence, preserve all equal times.
- **P19** Subtract active 550 once, yielding 250.
- **P20** Use now strictly before expiry and exclude terminal events.
- **P21** Find max version among matching currency and null global rows.
- **P22** Seed an RNG, pick one positive integer and emit its negative in the same currency.
- **P23** Remove ranges while the same assertion fails on a reset fixture.
- **P24** Read resolved config without logging secrets and require loopback host IP.
- **P25** Send TERM via Compose stop, inspect exit state and shutdown markers.
- **P26** Report compilation absent separately from zero measured duration.
- **P27** Compute both from scale.json and inspect actual index selection.
- **P28** Divide index_bytes by twice the journal count.
- **P29** Time pre-warmed identical routes, separate CSRF and authentication costs.
- **P30** Use a fixed pool, barrier, per-operation deadlines and join assertions.
- **P31** Reauthenticate and retrieve pending instructions without resending.
- **P32** Check status, deadline, owner and generation in one conditional UPDATE.
- **P33** Bound the exponent before multiplication and cap at the maximum.
- **P34** Define an explicit undefined case, report counts and denominator.
- **P35** One divided by 71 is about 1.41 percentage points.
- **P36** Use a barrier and require either complete commit before restriction or zero legs afterward.
- **P37** Hash the ordered history, replay a known key and compare again.
- **P38** Use a disposable pre-dated fixture inserted by owner, assert P4002 and unchanged version.
- **P39** Stream rows by journal and compare shape, currency, signs, ownership and exact totals against expectations.
- **P40** Verify hashes, raw counts, revision, CI conclusions and explicit unknowns, failing closed on omissions.

## Debugging

- **D1** Refresh CSRF with the current session after session rotation.
- **D2** Inspect member revision and request Guard lookup, assert 401 next request.
- **D3** Check Secure flag. Keep HTTP exception limited to loopback simulation.
- **D4** Delay the old response and guard updates by request generation.
- **D5** Trace JSON parsing for Number coercion and preserve string plus BigInt.
- **D6** Test 390px, allow wrapping and min-width zero on flex children.
- **D7** Check scope, revision, expiry, mode and remaining recipient funds.
- **D8** Inspect permanent key reuse and unique original relationship before retry.
- **D9** Inspect terminal events and expiry. Stale execution must roll back consumption.
- **D10** Verify server matchers and negative USER API tests.
- **D11** Check stored maker revision and monotonic trigger under V10.
- **D12** Remove identifier tags and retain bounded operation and outcome values.
- **D13** Compare actual plan and visibility map rather than DDL alone.
- **D14** Reproduce with the old attempt number and inspect conditional update count.
- **D15** Ensure provider deduplication uses stable intent, independent of attempt.
- **D16** Persist verified bytes, defer until prerequisite or investigate bounded exhaustion.
- **D17** Audit scenario overlap, prevalence, calibration and threshold fitting.
- **D18** Sort numeric version prefix, reproduce in a fresh temporary database.
- **D19** Budget the hot pair for all phases, preserve aborted evidence and rerun.
- **D20** Check storage driver, writable layers and free space. Preserve volumes and reproduce on clean runner.

## Database engineering

- **B1** LEFT JOIN member on owner_id and filter missing member.
- **B2** Group by owner_id and currency_code having count greater than one.
- **B3** In a disposable transaction compare the incomplete statement state with commit validation.
- **B4** Group signed_minor by journal_id,currency with nonzero sum.
- **B5** Use separate connections. READ COMMITTED can see the new row on read two.
- **B6** Begin repeatable read read only before both reads and coordinate a concurrent commit.
- **B7** Compare latest applicable policy IDs for each before and after approval.
- **B8** Lock risk_epoch exclusively, recheck previous version after waiting.
- **B9** Run jit7.py and inspect estimated cost, JIT block and execution time.
- **B10** Take the maximum of each lock_waiters array, treating empty arrays as unsampled.
- **B11** Identify index matches grouped by heap page, then inspect shared hit and read counters.
- **B12** Verify SHA-256 from a trusted copy and run pg_restore --list before isolated restore.
- **B13** Verify unexpired decision, no terminal event and recomputed reserve.
- **B14** Acquire SHARE lock on posting then replace aggregates inside one transaction.
- **B15** Capture ordered hashes of journal, evidence and case rows and require equality after migration.

## System design

- **S1** Split issuance, review and control. Bind every action to a revision and test revocation.
- **S2** Separate identities, immutable evidence and periodic independent review. Two colluding operators remain possible.
- **S3** Separate read, restore and key custody, require restore approval and tamper-evident logs.
- **S4** Measure JDBC expiry cleanup first, preserve per-request authority checks and fail closed on storage outage.
- **S5** Divide server capacity after reserving operator and scan slots. Bound queues and shed excess load.
- **S6** Remove unhealthy targets, force reauthentication when affinity fails and never replay ambiguous mutations automatically.
- **S7** Restore base plus WAL to an isolated timestamp and compare known pre/post markers.
- **S8** Fence old workers, reconcile external acceptance and resume with stable IDs.
- **S9** Recompute using current authoritative time and retain original evidence.
- **S10** Restrict collector identity, use bounded labels, record latency and independent scan outcomes.
- **S11** Compare durable backlog and replay needs against outbox polling costs, retain inbox deduplication.
- **S12** Publish static sanitized receipts and charts without any backend credentials.
- **S13** Version per-currency rates, specify rounding and independently balance both books. Keep execution off.
- **S14** Use commit-aware catch-up, independent reconciliation and locked final cutover with rollback.
- **S15** Verify commit, sign artifacts separately, separate deployment permissions and require human approval.

## Mock interview criteria

1. Require string input, precision bounds, exact conversion and a refreshed token after login.
2. Require consistent member and wallet ordering, atomic availability validation and conflicting request evidence.
3. Require immutable history comparison, live role checks, monotonic revisions and an isolated restore path.
4. Require matched workloads, estimated versus actual costs, a larger fixture and failure criteria.
5. Require distinct session and instruction identities, durable replay and a stale attempt that cannot acknowledge work.
