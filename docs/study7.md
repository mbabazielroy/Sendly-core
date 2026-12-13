# Sendly engineering studio

Work in a private clone with synthetic fixtures. Keep the solution file closed. Start each task with a prediction, write a failing test, record the observed failure, then fix and explain the result. No shared DB changes. Deliver a patch, test command and a one-paragraph trade-off analysis. The question bank curates prior project guides and adds ten release questions. Use the filename beside each question to trace its chapter.

## Thirty days

Budget 75 minutes per day. Use 15 minutes to read, 40 to implement and 20 to test and teach back. Each day also answer the next three questions without notes, then finish the last ten on day 30.

1. Java records and equality in Actor.java. Implement P1–2.
2. Checked arithmetic in Money.java. P3–4.
3. Collections, maps and sets in recovery6.py. P5–6.
4. Sorting, ranks and Big O in summary6.py. P7–8.
5. Trace dependency injection and controller validation in Transactions.java. P9–10.
6. Cookies, CSRF and revocation in SecurityConfig.java. D1–3.
7. API status codes and replay in docs/openapi.yaml. Mock 1.
8. TypeScript narrowing and currency formatting in frontend/src/api.ts. P11–12.
9. React state and stale responses in Risk.tsx. P13–14.
10. Vitest and Playwright in frontend/e2e. D4–6.
11. SQL constraints and foreign keys in V1–V3. B1–3.
12. Ledger signs, compensation and exact sums. P15–16 and B4.
13. PostgreSQL MVCC and isolation in V8. B5–6.
14. Row locks, retries and deadlocks in FinancialWork.java. Mock 2.
15. Recovery evidence in Operations.java. P17–18 and D7–8.
16. Reservations and expiry in V8 and V9. P19–20 and D9.
17. Threshold authority in V10. B7–8 and P21.
18. Property testing and the reference models in lab.py. P22–23.
19. Threat modelling with SECURITY.md. D10–12 and S1–3.
20. Docker layers and local networking in compose.demo.yaml. P24–25.
21. CI checks and digest verification in ci.yml. Mock 3.
22. EXPLAIN, statistics and JIT in jit7.py. B9–11 and P26.
23. Index trade-offs in scale6.py. P27–29 and D13.
24. Pool saturation and routing in nodes6.py. P30–31 and S4–6.
25. Leases and protocol replay in provider_lab.py. P32–33 and D14–16.
26. Backups and failure recovery in release7.py. B12–15 and S7–9.
27. ML evaluation and dataset leakage in risk_ml.py. P34–35 and D17.
28. Service ownership and observability. S10–12 and mock 4.
29. Implement P36–40, D18–20 and S13–15 as written test plans plus one working prototype.
30. Mock 5. Finish remaining questions, rerun tests and demonstrate a change you authored.

## 100 technical interviews

1. Why sessions? (interview.md)
2. Why obtain CSRF before login? (interview.md)
3. How is fixation handled? (interview.md)
4. Why enforce bytes for bcrypt? (interview.md)
5. How do you reduce account discovery? (interview.md)
6. Why check revision on every request? (interview.md)
7. Can simultaneous login attempts exceed the counter? (interview.md)
8. Where is wallet ownership enforced? (interview.md)
9. What prevents duplicate wallets? (interview.md)
10. Why return 404 for foreign IDs? (interview.md)
11. How does suspension differ from disabling? (interview.md)
12. Can registration assign administrator privileges? (interview.md)
13. What if audit insertion fails? (interview.md)
14. Why expose zero as a string? (interview.md)
15. What is still unproven? (interview.md)
16. Why is a wallet a liability? (ledger-interview.md)
17. What backs simulated issuance? (ledger-interview.md)
18. Why does sending money debit the sender? (ledger-interview.md)
19. Why balance by currency? (ledger-interview.md)
20. Where does precision live? (ledger-interview.md)
21. Why use long over BigInteger? (ledger-interview.md)
22. Why strings for amounts? (ledger-interview.md)
23. Can a row CHECK prove a journal balances? (ledger-interview.md)
24. Why attach triggers to both insertion points? (ledger-interview.md)
25. What makes a posting immutable? (ledger-interview.md)
26. When is success safe to display? (ledger-interview.md)
27. How do you prevent concurrent overspending? (ledger-interview.md)
28. Why lock in UUID order? (ledger-interview.md)
29. Why READ COMMITTED? (ledger-interview.md)
30. When would serializable isolation help? (ledger-interview.md)
31. What if an administrator disables a member during a transfer? (ledger-interview.md)
32. Why recheck the actor revision? (ledger-interview.md)
33. What identifies the same request? (ledger-interview.md)
34. What if two keys hash to the same advisory lock? (ledger-interview.md)
35. Why keep successful keys forever? (ledger-interview.md)
36. Why preserve the original? (recovery-guide.md)
37. How does funding reversal affect backing? (recovery-guide.md)
38. How does a transfer reversal differ? (recovery-guide.md)
39. Why avoid partial reversal? (recovery-guide.md)
40. Can a reversal be reversed? (recovery-guide.md)
41. Why store BLOCKED? (recovery-guide.md)
42. Is approval a reservation? (recovery-guide.md)
43. How is self-approval rejected? (recovery-guide.md)
44. Can two reviewers claim the same case? (recovery-guide.md)
45. What if a password changes? (recovery-guide.md)
46. What identifies equivalent execution? (recovery-guide.md)
47. What if two keys target one case? (recovery-guide.md)
48. Why keep holds outside the journal? (risk-guide.md)
49. What happens when two holds need the same funds? (risk-guide.md)
50. How can a hold outlive the browser? (risk-guide.md)
51. What prevents repeated consumption? (risk-guide.md)
52. Why record CONSUME before posting? (risk-guide.md)
53. How does a release affect accounting? (risk-guide.md)
54. Does expiry need a background job? (risk-guide.md)
55. How can a reversal conflict with a hold? (risk-guide.md)
56. What if the sender is disabled after review starts? (risk-guide.md)
57. What changes when a risk policy changes? (risk-guide.md)
58. Why take an actor lock as well as wallet locks? (risk-guide.md)
59. Can an advisory hash collision cause a duplicate? (risk-guide.md)
60. How is payload substitution detected? (risk-guide.md)
61. Why is READ COMMITTED deliberate? (risk-guide.md)
62. What if the issuer exceeds the current ceiling during review? (risk-guide.md)
63. What is the comparison unit? (guide6.md)
64. Why stop migrations at V8? (guide6.md)
65. What is measured by throughput? (guide6.md)
66. Why warm up? (guide6.md)
67. How is p99 obtained? (guide6.md)
68. Why no scan p99? (guide6.md)
69. What is the repeat interval assumption? (guide6.md)
70. What is coordinated omission? (guide6.md)
71. Why separate mixed throughput? (guide6.md)
72. Why keep failed targets? (guide6.md)
73. How did you identify JIT overhead? (guide6.md)
74. Does planner cost mean milliseconds? (guide6.md)
75. Why limit jit=off to finish_scan? (guide6.md)
76. Why retain full scans? (guide6.md)
77. Can isolated rule times be added? (guide6.md)
78. What does a shared buffer hit indicate? (guide6.md)
79. Why reject the covering index? (guide6.md)
80. When can index-only scans avoid heap reads? (guide6.md)
81. Why avoid partitioning now? (guide6.md)
82. How does cursor paging handle ties? (guide6.md)
83. What stops cursor disclosure? (guide6.md)
84. Can a pending page change? (guide6.md)
85. What is a positive debit here? (guide6.md)
86. Why negative signed liability totals? (guide6.md)
87. When does a hold post? (guide6.md)
88. How do reversals affect projections? (guide6.md)
89. What prevents duplicate application? (guide6.md)
90. Why numeric for the sum? (guide6.md)
91. Why guard revision in PostgreSQL?
92. Why does V10 retain null applies_to?
93. How does approval avoid concurrent price policy overwrite?
94. Who can approve a threshold?
95. Why is a checksum insufficient for backup security?
96. Can a removed binary still exist in an image?
97. Does turning JIT on force compilation?
98. What would make a published demonstration unsafe?
99. Why test a clean installation in addition to an upgrade?
100. Why is the release local only?

## Programming

- **P1 · Foundation** Parse a minor-unit string. Reject whitespace.
- **P2 · Foundation** Implement a currency record. Compare identical values.
- **P3 · Foundation** Add two amounts safely. Fail on overflow.
- **P4 · Foundation** Format 1050 KWD minor units. Expect 1.050.
- **P5 · Foundation** Group postings by journal. Keep currencies distinct.
- **P6 · Foundation** Detect repeated event IDs in one pass. Return only duplicates.
- **P7 · Foundation** Compute p95 on 20 ordered samples 1–20. Expect 19.
- **P8 · Foundation** Merge two sorted time series without re-sorting. Preserve ties.
- **P9 · Foundation** Validate a UUID cursor. Malformed input fails before SQL.
- **P10 · Foundation** Reject a numeric JSON amount. Accept the equivalent string.
- **P11 · Foundation** Decode a ledger amount larger than 2^53. Preserve every digit.
- **P12 · Foundation** Map server codes to helpful fallback text. No raw error echoed.
- **P13 · Foundation** Build a pending-only filter. Exclude terminal states.
- **P14 · Foundation** Prevent late requests replacing the latest results.
- **P15 · Intermediate** Compute signed net per currency. Expect zero on valid journals.
- **P16 · Intermediate** Build an inverse-leg generator. Preserve account identity.
- **P17 · Intermediate** Reject self-approval in an in-memory recovery model.
- **P18 · Intermediate** Emit a case timeline. Preserve simultaneous events.
- **P19 · Intermediate** Derive available balance for posted 800 and held 550.
- **P20 · Intermediate** Expire a hold at its exact deadline. Avoid double release.
- **P21 · Intermediate** Select a current policy. Other currencies must stay unaffected.
- **P22 · Intermediate** Generate reproducible balanced pairs.
- **P23 · Intermediate** Shrink a failing operation sequence.
- **P24 · Intermediate** Validate a Compose port allowlist. Reject wildcard bindings.
- **P25 · Intermediate** Check graceful shutdown in a local script.
- **P26 · Intermediate** Parse an EXPLAIN plan with missing JIT section.
- **P27 · Intermediate** Compare raw read medians with and without INCLUDE.
- **P28 · Advanced** Calculate index bytes per fixture row.
- **P29 · Advanced** Estimate no-op request overhead in an isolated harness.
- **P30 · Advanced** Make a bounded concurrent client. Enforce a timeout.
- **P31 · Advanced** Recover a held request after losing one cookie jar.
- **P32 · Advanced** Fence an acknowledgement. Reject the correct owner with an old token.
- **P33 · Advanced** Compute exponential backoff with a cap.
- **P34 · Advanced** Calculate precision when no positives were predicted.
- **P35 · Advanced** Compute recall change for one missed positive among 71.
- **P36 · Advanced** Write a transfer-versus-restriction race test.
- **P37 · Advanced** Verify idempotency after a restore.
- **P38 · Advanced** Test an expired policy proposal without sleeping.
- **P39 · Advanced** Implement an independent journal validator.
- **P40 · Advanced** Build a release evidence checker.

## Debugging

- **D1 · Foundation** Login returns 403 after a successful prior login.
- **D2 · Foundation** An old session remains valid after scope changes.
- **D3 · Foundation** Local cookie is absent over HTTP.
- **D4 · Foundation** The pending page briefly shows stale results.
- **D5 · Foundation** A currency amount loses digits.
- **D6 · Foundation** A mobile wallet ID overflows the viewport.
- **D7 · Foundation** Approved case cannot execute.
- **D8 · Intermediate** Duplicate refund creates a second request.
- **D9 · Intermediate** Hold disappears after a policy edit.
- **D10 · Intermediate** A new user can access an administrative route.
- **D11 · Intermediate** An operator whose authority changed can reuse a proposal.
- **D12 · Intermediate** Metrics include excessive series.
- **D13 · Intermediate** An index adds storage without speeding reads.
- **D14 · Intermediate** Worker marks a reassigned lease complete.
- **D15 · Advanced** An accepted provider intent is dispatched again.
- **D16 · Advanced** A terminal event arrives before authorization.
- **D17 · Advanced** Classifier F1 collapses on later cohorts.
- **D18 · Advanced** V10 runs before V2 in a test.
- **D19 · Advanced** A longer workload fails during cooldown.
- **D20 · Advanced** A container exits with no space left.

## Database engineering

- **B1 · Foundation** Identify orphan wallets. Expect no rows.
- **B2 · Foundation** Find duplicate wallet currencies.
- **B3 · Foundation** Explain deferred constraints.
- **B4 · Foundation** Find unbalanced journal currencies.
- **B5 · Foundation** Compare two reads around another commit.
- **B6 · Intermediate** Reproduce a stable diagnostic snapshot.
- **B7 · Intermediate** Show USD policy changes do not affect EUR.
- **B8 · Intermediate** Serialize competing threshold requests.
- **B9 · Intermediate** Compare JIT plans for both sizes.
- **B10 · Intermediate** Find the largest sampled lock wait count.
- **B11 · Advanced** Explain a bitmap heap scan.
- **B12 · Advanced** Validate a logical archive.
- **B13 · Advanced** Prove a pending reservation survives restore.
- **B14 · Advanced** Rebuild candidate totals under maintenance.
- **B15 · Advanced** Test migration with a populated case.

## System design

- **S1 · Foundation** Isolate administrative permissions.
- **S2 · Foundation** Prevent policy approval collusion.
- **S3 · Foundation** Plan independent backup access.
- **S4 · Foundation** Design shared sessions.
- **S5 · Foundation** Scale pools across replicas.
- **S6 · Intermediate** Design proxy failover.
- **S7 · Intermediate** Plan PITR rehearsal.
- **S8 · Intermediate** Model recovery of worker state.
- **S9 · Intermediate** Handle a post-restore expired hold.
- **S10 · Intermediate** Build private observability.
- **S11 · Advanced** Evaluate a broker.
- **S12 · Advanced** Design public portfolio access.
- **S13 · Advanced** Design multi-currency pricing.
- **S14 · Advanced** Design online projection replacement.
- **S15 · Advanced** Design an approval-gated release pipeline.

## Five timed mock interviews

For each, spend five minutes clarifying assumptions, twenty implementing or diagramming, ten testing failure paths and five defending trade-offs. Score correctness, tests, explanation and honesty from zero to five each.

1. Implement exact money parsing and explain the CSRF lifecycle.
2. Design concurrent transfers between two wallets and show a counterexample to a naive balance check.
3. Walk through a populated V9 upgrade and diagnose a stale authority revision.
4. Defend the JIT change and propose a falsification experiment for the projection.
5. Demonstrate recovery after a lost response, a worker crash and an instance failure.
