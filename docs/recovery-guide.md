# Recovery engineering case study

## Recruiter explanation

Sendly Core is an AI-assisted simulation of a wallet platform. It shows how two operators can correct a mistaken transaction without editing history, how the system handles a lost confirmation, and how automated checks can stop further financial writes.

## Engineering problem and choices

Suppose a simulated USD 85.75 deposit was duplicated. The customer has since spent USD 60. Editing the balance erases provenance. Deleting the original breaks old receipts and retry semantics. An unrestricted compensating debit creates an overdraft. Here the checker sees BLOCKED and the exact shortfall can be investigated. Eligible corrections append inverse postings. The original stays discoverable. This decision trades instant resolution for accountable, sometimes unresolved cases.

A mutable balance cache would make reads cheaper but add another consistency boundary. A single ledger with ordered PostgreSQL locks kept the prototype understandable. A separate job service would add deployment and coordination costs. Spring scheduling and a transaction-scoped advisory lock suffice for this experiment, at the cost of a dedicated coordinator connection during scans. See the [measured results and failure evidence](phase4.md). Median balance latency rose from 0.241 to 0.548 ms across the measured history sizes. Investigate the aggregate before designing a cache.

## Follow an operation in source

1. Start in [Operations.tsx](../frontend/src/Operations.tsx). The checker selects a case. The browser reuses a stored key, obtains CSRF protection through api.ts and waits for the server result. Read Activity.tsx for receipt direction. Try to explain why a reversal of funding goes back to the simulation reserve.
2. Open [Operations.java](../backend/src/main/java/io/sendly/access/Operations.java). Java records constrain fields. The security chain guards the route. Actor comes from the authenticated principal. A case request has no user-supplied approver or amount.
3. Trace [FinancialWork.java](../backend/src/main/java/io/sendly/access/FinancialWork.java). Each attempt runs in a fresh transaction. A query may return an ID before PostgreSQL checks deferred constraints. Only the transaction template's successful return confirms commit. The stored request ID distinguishes a replay for metrics.
4. Read [V5](../backend/src/main/resources/db/migration/V5__recovery.sql) in order of case_step, execute_recovery, validate_journal and guard_issue. Draw a timeline where spending locks the destination first. The reversal waits, rereads the reduced liability and persists a blocked event. Reverse the order and spending can fail instead. The original debit is positive. Its inverse credit is negative. Negating both lines preserves zero sum.
5. Inspect [V6](../backend/src/main/resources/db/migration/V6__operations.sql) and [Reconciler.java](../backend/src/main/java/io/sendly/access/Reconciler.java). Follow begin_scan through finish_scan. Compare the age of the coordinator transaction with the fresh worker statement snapshot. Find the gate update and the predicates needed to leave READ_ONLY.
6. Study [LedgerTest](../backend/src/test/java/io/sendly/access/LedgerTest.java), [the independent lab](../scripts/lab.py) and [browser tests](../frontend/e2e/ledger.spec.ts). Change a seed locally, predict the failure state before running and use exact SQL totals to check it. Keep disposable fixtures separate from shared data.

## Five-minute demonstration

Prepare a fresh lab, two synthetic administrators in separate browser profiles and an empty USD wallet. Use owner-only test provisioning as demonstrated in the Playwright account helper.

* 0–1 minute. Identify the simulation banner. Fund USD 85.75 and show its receipt and gross usage.
* 1–2. Open a DUPLICATE case using the journal ID. Show the maker cannot review it. The balance has not changed.
* 2–3. Refresh the checker queue, record evidence, take review and approve. Explain why execution is separate.
* 3–4. Execute once, refresh the wallet, show zero and both linked receipts. Confirm gross usage remains 8575 minor units for a fresh currency.
* 4–5. Run reconciliation. Show counts, status and restrictions. Explain the two dropped responses in ledger.spec.ts and why an unresolved case can legitimately persist.

## Authorship and portfolio language

The project owner supplied objectives and constraints. Codex assisted with implementation, documentation and executing experiments. No independent coding work by the owner is inferred. Use the following as project descriptions, identify AI assistance, and separately list only changes you personally authored, reviewed or reproduced.

* AI-assisted simulation project with PostgreSQL compensating journals, two-administrator approval, immutable event history and cumulative issuance checks.
* Project verification included 35 Java tests, six frontend tests and three browser workflows, including two lost reversal confirmations.
* Local SQL benchmark completed 200 same-pair transfers across four workers in 1.4303 seconds. Scope is limited to the documented lab.

## Thirty interview questions and answers

1. **Why preserve the original?** V5 receipt links let earlier clients retain valid references while disclosing the correction.
2. **How does funding reversal affect backing?** execute_recovery credits reserve and debits liability, reducing both by the same amount.
3. **How does a transfer reversal differ?** It swaps the liability effects between two customers. Reserve stays unchanged.
4. **Why avoid partial reversal?** The V5 unique original models a single full compensation. Partial recovery needs a locked cumulative amount and per-part approvals.
5. **Can a reversal be reversed?** No. case_step excludes compensating journals and execution checks eligibility again.
6. **Why store BLOCKED?** It preserves an economic rejection, reason and retry identity without inventing missing funds.
7. **Is approval a reservation?** No. V5 rechecks actual available funds at execution because spending can intervene.
8. **How is self-approval rejected?** case_step compares authenticated IDs and the table constrains maker and checker to differ.
9. **Can two reviewers claim the same case?** The case row lock serializes REVIEW. The second sees UNDER_REVIEW and fails.
10. **What if a password changes?** Captured member revisions become stale. check_operator rejects stale authority. Reassignment remains future work.
11. **What identifies equivalent execution?** The checker, REVERSAL operation, UUID key and immutable case binding. A reused key on another case conflicts.
12. **What if two keys target one case?** Row locking, the stored execution key, terminal state and unique original constrain effects.
13. **What does a lost response imply?** Commit is uncertain. Operations.tsx reuses the key and the server can return the prior resolution.
14. **Why use READ COMMITTED?** Fresh statements after row waits see prior commits. Locking still coordinates the read and subsequent write.
15. **Does an advisory hash collision merge requests?** No. It adds waiting. The database compares the complete identity.
16. **Why sort member and wallet locks?** V5 avoids opposite-order acquisition for opposite-direction transfers and their corrections.
17. **Which failures are retried?** FinancialWork retries deadlock, serialization and lock-unavailable SQL states for at most three attempts.
18. **Why count commits after the transaction returns?** The deferred journal check can still reject a successful SQL statement at commit.
19. **Why does a reversal leave issuance usage unchanged?** guard_issue counts FUND only. Recycling funds cannot refill the gross allowance.
20. **How is policy drift addressed?** A funding journal links to its policy version. V6 checks cumulative usage against that historical configuration.
21. **How is a day defined?** UTC calendar date at issuance, after acquiring the currency lock. System clock integrity matters.
22. **Why use numeric sums?** PostgreSQL aggregates bigint into numeric, preserving exactness across totals larger than a single bigint.
23. **How can a mode switch stop writers?** operational_control takes the exclusive gate. Shared admissions finish first. Later admissions see the new mode.
24. **Does a monitoring outage freeze operations?** A scan failure alone does not activate READ_ONLY. Confirmed accounting findings do.
25. **Why two scan transactions plus coordination?** RUNNING must survive worker rollback. A separate outer lock guards the interval.
26. **What detects interrupted reconciliation?** The next begin_scan marks abandoned RUNNING rows INTERRUPTED before starting again.
27. **How is snapshot consistency maintained?** A single finish_scan statement captures faults and examined counts using one MVCC snapshot.
28. **Why restrict metric dimensions?** UUID labels scale with transactions and leak identifiers. FinancialWork uses a bounded vocabulary.
29. **What does the benchmark omit?** HTTP, session checks, end-user latency, independent replication and sustained load. See scripts/lab.py benchmark.
30. **Does a restricted login authenticate a human?** No. runtime.sql limits SQL capabilities. A compromised service can still assert valid actor metadata. Independent approval attestations would require a stronger trust boundary.

## Fifteen independent programming exercises

Use a new lab branch. Write the expected failing test before each change.

1. Format the same minor units for JPY and KWD and verify a round trip.
2. Write a read-only SQL query showing both sides of one reversal.
3. Compute net backing by currency and compare with total wallet balances.
4. Add a test that a whitespace-only note cannot produce an event.
5. Assert an unrelated user cannot fetch either side of a linked receipt.
6. Test lost execution confirmation followed by a page reload.
7. Test that closing a case preserves replay and event order.
8. Build a UTC midnight boundary test using deterministic timestamps in isolated fixtures.
9. Add per-issuer utilization with exact string serialization.
10. Add stable cursor pagination to the approval queue and test concurrent creation.
11. Show a stale checker cannot execute after a revision change with the same role.
12. Add an isolated discrepancy fixture and assert its exact category and referenced journal.
13. Reproduce two policy writers and a funding call with barriers. Enumerate legal serial orders.
14. Extend the seed runner to shrink failing prefixes and print a replayable command list.
15. Prototype a rebuildable balance projection. Compare each state against committed postings under rollback and measure scaling before recommending adoption.

## Five system design interviews

1. Design partial compensation. Specify aggregate locking, rounding, authorization and a counterexample involving two simultaneous partial requests.
2. Design checker reassignment after revocation. Preserve prior evidence, prevent stale execution and define dual approval for withdrawal.
3. Scale scheduled scans to multiple nodes. Handle pool exhaustion, coordinator loss, fencing and consistent cutoffs.
4. Add an independently trusted audit archive. Specify outage behavior, privacy, retention and reconciliation against local events.
5. Design a synthetic velocity-risk service. Compare inline rules and asynchronous detection, quantify false positives and explain why retries cannot multiply alerts.
