# Practice guide · Performance and resilience

## Walkthrough

Begin at scripts/lab.py, function benchmark. Trace one one-unit EUR transfer from post through V8 post_simulation and into post_checked. Follow the authority revision, locked members, wallets and instruction key. Read both posting signs. Explain why the available calculation must include live reservations even though no posted amount changed when a review began. Trace the same operation from Transactions.java to Ledger.java to see where principal and client key enter. Read FinancialWork.java for retry boundaries. Compare database-only timing with the CSRF round trip in kill_app. Label every unit and sample count.

Next inspect base1/fullon.txt from the bottom upward. Compare execution, planning and JIT totals. At the top compare estimated cost with the server threshold. Open fulloff.txt to test compilation separately. Trace V6 accounting_fault through the V8 rename and UNION ALL extension. Find the local setting in V9. Rerun recovery6.py to compare the findings on intentionally divergent data. Then open scale6.py. Predict which index will win before inspecting the million-pair plan. Discuss how a vacuumed table and a low-selectivity wallet change the calculus.

For distribution, start scripts/nodes6.py. Draw a route cookie and session cookie separately. Follow a concurrent funding key through both JVMs to one database. Check the held instruction before killing the first process. Predict which request receives 503, which receives 401 after scope removal and which can see the reservation before revocation. In provider_lab.py trace lease, dispatch, gateway.submit and acknowledge. Mark where a remote effect survives a local crash. Explain why the key must stay stable even when the attempt number changes. Inspect statement reconciliation before discussing customer integration.

## Fifty interview questions with answers

1. **What is the comparison unit?** One full scripts/lab.py benchmark on a new database. Individual transfers share cache and locks.
2. **Why stop migrations at V8?** It preserves a rerunnable control after V9 becomes the default.
3. **What is measured by throughput?** Completed operations divided by elapsed batch time, including worker setup in the four-client comparison.
4. **Why warm up?** Reduce initialization effects. Twelve warm-ups do not guarantee steady state.
5. **How is p99 obtained?** Rank the sorted durations. For 200 observations the 198th is the nearest-rank estimate.
6. **Why no scan p99?** Ten samples make a high percentile indistinguishable from the maximum.
7. **What is the repeat interval assumption?** Independent approximately normal run summaries. Three ordered repeats give weak support.
8. **What is coordinated omission?** Closed-loop clients stop issuing arrivals while waiting, understating queues under sustained demand.
9. **Why separate mixed throughput?** Reads and writes have different cost and locking. A mixed rate cannot establish write capacity.
10. **Why keep failed targets?** They show where constraints remain and prevent selective reporting.
11. **How did you identify JIT overhead?** Compare fullon and fulloff on one fixture, then compare compilation time with total time.
12. **Does planner cost mean milliseconds?** No. The cost scale drives plan and compilation decisions.
13. **Why limit jit=off to finish_scan?** Larger analytic queries may benefit from compilation elsewhere.
14. **Why retain full scans?** Prior journals can acquire late audit discrepancies, and reservations change with time.
15. **Can isolated rule times be added?** Shared CTEs and different join plans invalidate that inference.
16. **What does a shared buffer hit indicate?** PostgreSQL reused a cached block. CPU and lock costs remain.
17. **Why reject the covering index?** The largest measured plan kept the smaller index and an additional 63 MB was allocated.
18. **When can index-only scans avoid heap reads?** Required values must be in the index and MVCC visibility established through the visibility map.
19. **Why avoid partitioning now?** Partition pruning needs aligned predicates. Wallet histories can span all time partitions.
20. **How does cursor paging handle ties?** Ledger.instructions orders by evaluated and UUID, seeking strictly below the previous pair.
21. **What stops cursor disclosure?** Both the cursor lookup and result rows are actor-filtered. Foreign anchors return no rows.
22. **Can a pending page change?** Yes. Reviews complete and expire. Refresh from the first page for current state.
23. **What is a positive debit here?** An increase to an asset or a reduction of a customer liability.
24. **Why negative signed liability totals?** Credits are negative in posting storage, so customer-facing balance negates their net.
25. **When does a hold post?** Only consumption creates the authorized journal. Release and timeout remove the reservation.
26. **How do reversals affect projections?** Inverse signed legs travel through the same insert trigger.
27. **What prevents duplicate application?** Posting identity and journal replay checks precede the projection trigger. A separate consumer would need its own deduplication.
28. **Why numeric for the sum?** Many exact integer lines can overflow a bounded intermediate total.
29. **What does projection version mean?** Applied line count. It cannot establish commit order.
30. **Why lock posting during rebuild?** Block writers across deletion and recomputation so no line falls between snapshots.
31. **What if rebuild dies?** The uncommitted replacement rolls back. Existing drift remains visible until a successful retry.
32. **How independent is oracle()?** Python reconstructs signs, balances, holds and inverses. It does not reimplement every policy.
33. **What stranded assignments?** V8 allowed one permanent claim even after reviewer authority changed.
34. **How is replacement safe?** V9 locks the instruction and relevant members, then checks the latest claimant’s live revision and scope.
35. **Can a valid claimant simply be displaced?** No. Voluntary transfer needs an explicit authorized handoff design.
36. **Why can four connections be inadequate?** A blocked operation occupies a connection until completion, queuing other requests.
37. **What is the load-balancer cookie for?** Routing only. Authentication is independently enforced by Spring.
38. **What survives JVM loss?** Durable instructions and keys survive. A node-local session does not.
39. **Why avoid automatic POST failover?** The first transaction may already have committed. Replay needs the original authorized key.
40. **Would Redis solve double spending?** No. The transactional guard belongs with authoritative PostgreSQL state.
41. **Why use SKIP LOCKED?** Workers can claim different ready rows without queuing behind one owner.
42. **Is a worker UUID sufficient?** The same worker may reacquire a row. The attempt number distinguishes ownership generations.
43. **Why check the lease deadline too?** Expired owners must fail even if the successor has not arrived.
44. **What if the provider accepted before a crash?** Retry using the same intent and verify the provider’s durable answer.
45. **Why keep an inbox?** It records authenticated delivery identity and supports gap handling and safe reprocessing.
46. **Would Kafka remove the outbox?** Database commit and broker publication would still be separate failure domains.
47. **How does logical restore differ from PITR?** A dump restores a snapshot. Continuous WAL plus a compatible base backup can recover to a selected time.
48. **What does an OSV match prove?** A package version matched an advisory. Reachability depends on operating system, code paths and configuration.
49. **Why is synthetic F1 insufficient?** The generator defines both scenario prevalence and feature distributions. External behavior may differ.
50. **What would you change before hosting?** Separate identities, validate disaster recovery, benchmark shared sessions, restrict administration and repeat controlled workloads under failure.

## Twenty-five programming exercises

Use your own branch and disposable databases. Write an expected failing test first, then show the smallest fix and explain the observed state.

1. Parse result.json and reject missing samples.
2. Recompute the median without using statistics.median and compare it with the stored value.
3. Implement nearest-rank percentiles with tests for 1, 10 and 200 observations.
4. Calculate quota-normalized CPU from two resources lines.
5. Validate that each four-worker batch contains 200 measurements.
6. Extract planning and JIT times from a plan without assuming JIT exists.
7. Plot latency versus history with separate units for read and write.
8. Write a per-currency zero-sum checker for generated pairs.
9. Generate a deliberately wrong leg in a rollback fixture and assert detection.
10. Build a liability normal-balance calculator with arbitrary-size integers.
11. Add a same-timestamp cursor tie test.
12. Test a valid foreign cursor in a second user’s session.
13. Simulate a slow dashboard response after changing the pending filter and verify stale results are ignored.
14. Add a browser test for the last empty alert page.
15. Prove that an active investigator cannot be replaced.
16. Race claim replacement with authority restoration and record both legal serial outcomes.
17. Add an expiry boundary to the reservation oracle using a controlled observation time.
18. Compare projection totals after every randomized reversal.
19. Interrupt a rebuild at three points and compare committed hashes.
20. Add a fencing test where the same owner UUID reacquires work.
21. Build a backlog-age histogram without event identifiers.
22. Introduce a delayed statement and verify that a second reconciliation clears only the new observation.
23. Extend nodes6.py to restart one node on a new port and test reauthentication.
24. Implement a bounded open-loop arrival driver recording offered, rejected and completed work.
25. Restore a disposable provider database and prove safe recovery of an expired lease after acceptance.

## Fifteen design interviews

For each, draw the trust boundary, describe a race, propose a failure test and name a falsifiable acceptance criterion.

1. Design a coordinated logout across replicas without accepting stale revisions.
2. Choose JDBC sessions or Redis for a flash crowd and model the outage path.
3. Allocate PostgreSQL pools across eight replicas with reserved operator capacity.
4. Design actor-safe keyset pagination during policy changes.
5. Design currency-specific rule versions with independent approval.
6. Design a voluntary investigator handoff without self-approval.
7. Propose an online projection rebuild with concurrent writes and verifiable catch-up.
8. Design a consistent checkpoint for late-committing journals.
9. Partition a ledger without losing global idempotency.
10. Design incremental diagnostics that still catch delayed audit corruption.
11. Compare ordered PostgreSQL delivery with partitioned broker replay.
12. Design a webhook key rotation under prolonged delivery delay.
13. Design confirmed settlement reversal after recipient spending.
14. Model replication lag during regional recovery with outstanding reservations.
15. Design an isolated cloud demonstration with a fixed budget and verifiable teardown.

## Demonstrations and attribution

**Five minutes.** In minute one introduce simulated liabilities and the no-real-funds boundary. In minute two show a pending transfer and explain available funds. In minute three show the investigator’s independent action. In minute four compare the two EXPLAIN plans. Finish with the missed transfer target and a concrete next experiment.

**Fifteen minutes.** Spend three minutes tracing admission and cursor ownership, three comparing diagnostic costs, three reproducing a fenced worker failure, three showing the two-node test and three explaining the restore sequence and settlement gate. If using recorded evidence, say so. Never show secrets or claim a live performance run from a screenshot.

**Recruiter summary.** Sendly Core is a simulation of how a wallet service can keep financial history consistent during duplicate requests, account restrictions and process failure. Its laboratory makes performance claims reproducible and documents where the design still falls short.

**Project evidence suitable for a portfolio after personal verification**

- AI-assisted simulator project with a scoped PostgreSQL scan change. Across three runs per version on 2,516 journals, the mean of scan medians moved from 180.17 to 26.57 ms.
- Two-node demonstration of one journal for a duplicate request, reauthentication after node loss and independent balance checks after restore.
- Synthetic query laboratory covering one million simplified journal pairs, with published plans and a rejected index experiment.

Codex generated the Phase 6 implementation and executed these checks. These are project results. Claim personal implementation or debugging only for changes you actually make and can explain. Keep a record of your own commits, tests and analysis. This is not employment or live financial operations experience.
