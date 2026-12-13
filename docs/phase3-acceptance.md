# Phase 3 evidence and coverage matrix

Local run on PostgreSQL 17.12, Java 21, Node 24 and Chromium. Tests use simulated fixtures. The integration profile owns sendly_test. The running web container uses sendly_app.

| Area | Evidence | Result |
|---|---|---|
| Earlier security, catalog and new API | FoundationTest 3, AuthorityTest 1, AccessTest 12 | Passed. Includes stale administrator, CSRF, missing key, amount type, unauthorized funding and receipt disclosure checks. |
| Money | MoneyTest 2 | Passed. 8000 generated signed arithmetic and formatting cases. Seed 780301. Explicit overflow, underflow, mismatches and precision. |
| Posting, retry and race protocols | LedgerTest 11 | Passed. Final state and aggregate reconciliation after each test. |
| Economic interpretation | economicsReplayAndOwnership | Reserve debit and liability credit asserted. Funding maximum accepted and next unit rejected. |
| Integrity and rollback | rejectsUnbalancedCommitAndLaterMutation, rejectsEmptyJournalExtraLinesAndOverdraftAtCommit, rollsBackEveryWriteStage | Unbalanced, empty, append and overdraw rejected. Separate forced journal, posting and audit errors left no committed operation. |
| Contention | contendedKeysAndFunds | Six funding duplicates produced one effect, six transfer duplicates produced one effect. Eight concurrent debits of 30 against 90 yielded three successful debits and five insufficient-funds errors. |
| Opposite directions | oppositeDirections | Four sends each direction. Eight committed references and final balances of 100 each. |
| Suspension and disablement | suspensionWait, disableWait | Independent connections observed blocked postings before status commits. Rejected payment. Balances 100 and 0. |
| Retry | retriesOnlyAbortedTransactionsAndStopsAtThree | Injected SQLSTATE 40P01 with a sequence. Success at attempt three, exhaustion on the next three. No actual deadlock induced. |
| Reference model | randomizedReferenceModel | 80 generated USD sends compared with two-wallet model. No negative balances or change to total 1000. This is finite randomized evidence. |
| Frontend | Vitest 6 | Amount conversion, precision, OpenAPI schema and declared CSRF checks passed. |
| Real HTTP | Playwright 2 | Existing authentication journey and administrator funding, overdraw, successful transfer, dropped committed response, reload, replay and second-user receipt passed. Automated axe subset only. |
| Runtime privileges | scripts/runtime.sql | Provisioning checks ledger DML and role membership. SET LOCAL ROLE probes reject posting UPDATE and DELETE. |
| Independent verification | scripts/reconcile.sql | Zero listed discrepancies on local sendly and sendly_test after the workflows. |
| Tooling | Maven clean verify, SpotBugs, npm ci, audit, TypeScript, Vite, OSV java/archive, Docker Compose and smoke | Passed locally. Packaged library scan and npm audit reported no findings. |

Not verified by this matrix are distributed operation, failover, long-duration load, malicious database owners, external reserves, all possible schedules, OS image vulnerabilities or production controls. No throughput measurement is claimed.
