# 25 ledger interview questions with answers

Use these source references when defending an answer.

- [Money](../backend/src/main/java/io/sendly/ledger/Money.java), [Ledger](../backend/src/main/java/io/sendly/access/Ledger.java), [Transactions](../backend/src/main/java/io/sendly/access/Transactions.java) and [AdminGuard](../backend/src/main/java/io/sendly/access/AdminGuard.java)
- [V3](../backend/src/main/resources/db/migration/V3__ledger.sql), [V4](../backend/src/main/resources/db/migration/V4__receipt_projection.sql), [runtime grants](../scripts/runtime.sql) and [reconciliation](../scripts/reconcile.sql)
- [LedgerTest](../backend/src/test/java/io/sendly/access/LedgerTest.java), [MoneyTest](../backend/src/test/java/io/sendly/access/MoneyTest.java), [AccessTest](../backend/src/test/java/io/sendly/AccessTest.java) and [browser workflow](../frontend/e2e/ledger.spec.ts)
- [Activity](../frontend/src/Activity.tsx) and [format](../frontend/src/format.ts)

1. **Why is a wallet a liability?** The reporting entity owes its customer the available amount. A credit increases that obligation. V3 assigns exactly one liability to each wallet.
2. **What backs simulated issuance?** Each currency has a fictional SIM_RESERVE asset. post_simulation debits that account and credits the recipient liability. This does not verify real assets.
3. **Why does sending money debit the sender?** A debit reduces a liability. Credit the destination by the same amount to preserve total obligations. Inspect economicsReplayAndOwnership.
4. **Why balance by currency?** Equal counts of USD and JPY minor units have no common economic meaning. V3 constrains both account and journal currency via composite keys.
5. **Where does precision live?** Money.Unit defines the application scale, currency.minor_digits drives display, and the posting contract transports canonical integer text. Currency changes need coordinated changes to all three.
6. **Why use long over BigInteger?** A bounded value maps directly to PostgreSQL BIGINT. Checked operations reject overflow. SQL aggregates widen to NUMERIC. See Money and the range tests.
7. **Why strings for amounts?** JavaScript Number loses integer precision above 2^53−1. Transactions rejects numeric JSON amounts. format uses BigInt without a floating-point intermediate.
8. **Can a row CHECK prove a journal balances?** It can validate one amount, not the set. V3 deferred constraint triggers inspect the completed journal at commit.
9. **Why attach triggers to both insertion points?** A journal trigger catches an empty header. A posting trigger catches a later append. LedgerTest exercises both.
10. **What makes a posting immutable?** The runtime lacks direct DML grants. Triggers also reject ordinary updates and deletes by privileged writers. Owners can alter DDL, so this is not tamper-proof.
11. **When is success safe to display?** After TransactionTemplate returns and the server reads the committed receipt. A callback result alone can precede a failed deferred constraint. See Ledger and Activity.
12. **How do you prevent concurrent overspending?** Serialize access to the affected wallets and accounts, then read the sum in a later statement. The next writer sees the first committed debit.
13. **Why lock in UUID order?** A→B and B→A acquire the same two rows in the same order regardless of payment direction. LedgerTest.oppositeDirections verifies both effects.
14. **Why READ COMMITTED?** A fresh statement sees changes made by the preceding lock holder. A fixed earlier snapshot could be stale. V3 rejects unreviewed isolation modes.
15. **When would serializable isolation help?** When an invariant spans predicates without stable rows to lock. It introduces aborts requiring fresh transaction retries. Current posting touches known participants.
16. **What if an administrator disables a member during a transfer?** Member share locks conflict with status updates. The winner can commit first. The waiter sees the resulting state. LedgerTest observes actual blocking.
17. **Why recheck the actor revision?** SecurityConfig checks at request entry. A revocation might occur later. post_simulation rechecks the locked member. AdminGuard protects administrator status actions similarly.
18. **What identifies the same request?** Actor, category and UUID key identify the intent. Source, destination, currency and units form a lossless typed fingerprint. Order of JSON fields has no effect.
19. **What if two keys hash to the same advisory lock?** They wait unnecessarily. The full unique tuple and fingerprint still distinguish requests. See V3.
20. **Why keep successful keys forever?** Forgetting a committed key could turn a late retry into another posting. The journal itself is the durable record.
21. **What if the response is lost?** Activity stores the pending command in sessionStorage. The browser test drops an acknowledged response, reloads, resubmits and verifies one debit.
22. **Which failures are automatically retried?** Ledger handles deadlock, serialization and lock timeout SQLSTATEs with at most three attempts in fresh transactions. Unknown commit outcomes require same-key client recovery.
23. **How do you test rollback after partial work?** LedgerTest injects errors separately at journal, posting and audit insertion. It checks the persisted balance, header and event counts.
24. **Can an administrator read any transaction?** Ledger.history requires the issuer or an owner of a participating wallet. Administrative status alone supplies no global read permission. AccessTest checks an unrelated viewer.
25. **What will become slow first?** Summing all historical lines per wallet and serializing reserve access are plausible bottlenecks. Measure before changing the model. A transactional projection would need drift checks against immutable entries.
