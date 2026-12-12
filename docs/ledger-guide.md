# Learn the ledger by tracing one payment

## 1. Think like the platform

Imagine a teaching bank with a mock vault. The bank owes each customer their balance. When the vault receives a simulated USD 50, the platform has a USD 50 asset and owes USD 50 more. A debit increases an asset and a credit increases a liability. For a transfer of USD 12.34, the bank owes the sender less and the recipient more. Debit the sender 1234, credit the recipient 1234. The bank still owes 5000 in total. Sender and recipient now see 3766 and 1234. Compare the signed entries to [the chart](accounting.md).

## 2. Follow the number

Read [Money.java](../backend/src/main/java/io/sendly/ledger/Money.java). A Java record gives immutable components and structural equality. Unit carries the scale. Decimal parsing starts with text, checks the scale, moves the point and calls longValueExact. Exact addition and subtraction trap overflow. For USD the largest signed long represents 92233720368547758.07. PostgreSQL sum(bigint) widens to NUMERIC. Per-wallet results are bounded; lifetime reserve sums can exceed a Java long. The browser uses [BigInt](../frontend/src/format.ts).

The HTTP endpoint accepts a positive canonical minor-unit string. A JSON number can already have been rounded by an intermediary. A decimal string in the UI is converted once into integer text. Money is capable of signed arithmetic, while a payment command accepts only positive amounts. The posting procedure decides which side gets the negative sign.

## 3. Trace the request

Open [Activity.tsx](../frontend/src/Activity.tsx). Compare review, confirm and recovery. Generate the key once before submission and preserve the exact request on uncertainty. [Transactions.java](../backend/src/main/java/io/sendly/access/Transactions.java) binds a narrow DTO. The principal and request ID come from the server. The command cannot set actor, directions, account classification, balance or posting timestamp.

Read [Ledger.java](../backend/src/main/java/io/sendly/access/Ledger.java). TransactionTemplate executes a callback, then attempts the database commit. A deferred trigger can fail after the callback returns a UUID. Only the completed template call is a success. Catching retryable aborts outside the template creates a new transaction. Writing a retry loop inside the aborted transaction would keep getting errors. The separate receipt query explains why a lost response needs recovery even when accounting succeeded.

## 4. Read PostgreSQL in execution order

In [V3](../backend/src/main/resources/db/migration/V3__ledger.sql), locate post_simulation first. Walk from the advisory lock to member verification, replay lookup, wallet locks, ledger locks, fresh reads, inserts and return. Then inspect validate_journal. A CHECK sees one row. A deferred constraint trigger can inspect the finished set. A trigger only on posting would miss an empty journal. A trigger only on journal would miss a later posting appended to an old reference. [V4](../backend/src/main/resources/db/migration/V4__receipt_projection.sql) limits what the runtime can read when deferred validation runs.

Imagine two transfers each spending 80 out of 100. With an unlocked read both can see 100. With the shared protocol one waits. At READ COMMITTED a later SQL statement sees the first commit and the second sees 20. Locks establish ordering. Isolation defines visibility. Both are needed. Run [LedgerTest](../backend/src/test/java/io/sendly/access/LedgerTest.java) and find pg_blocking_pids. It witnesses an actual database wait before allowing the status change to commit.

## 5. Inspect your own simulated records

Use the disposable lab and database owner shell only for inspection. Sign in as a synthetic administrator and fund an existing wallet. Transfer a smaller amount to another active wallet with the same currency. Run the following in the owner shell.

```sql
SELECT j.id,j.category,p.currency,a.classification,p.signed_minor
FROM journal j JOIN posting p ON p.journal_id=j.id
JOIN ledger_account a ON a.id=p.account_id
ORDER BY j.posted_at DESC,j.id,p.signed_minor DESC LIMIT 8;

SELECT id,currency_code,balance FROM wallet_balance ORDER BY id;
```

Predict the rows before running each query. Compare every journal with the corresponding security event. Use [reconciliation](../scripts/reconcile.sql) to check the whole book. To reproduce the randomized sequence run Maven with `-Dledger.seed=780301 -Dtest=MoneyTest,LedgerTest test` in backend after test DB setup. Keep the seed and step with a regression.

## Ten independent programming exercises

Work on a practice branch and use sendly_test. Write failing tests before implementing each change.

1. **Scale table.** Add parameterized formatting tests for 0, 1 and 12345 in all four currencies. Assert exact output strings.
2. **Validation.** Extend decimal rejection cases for leading zeros, exponent notation, whitespace, extra precision and values outside signed long range. Explain which layer rejects each.
3. **Journal reader.** Write a read-only SQL report grouping debit totals and credit totals by currency. Verify a transfer changes neither net reserve nor aggregate customer liabilities.
4. **Wallet statement.** Produce a running balance using a SQL window function. Include a deterministic tie-breaker and compare the final row with wallet_balance.
5. **User interface.** Add a currency filter to history. Maintain pagination and empty states, keyboard usability and owner scoping. Update OpenAPI.
6. **Retry UX.** Add a browser test for a second lost response on the same intent. Assert one debit, one credit and one financial audit event.
7. **Independent model.** Extend the seeded test to five users across three currencies. Compare every wallet with an in-memory reference model after each step.
8. **Lock laboratory.** Arrange two independent JDBC transactions that hold conflicting rows in a disposable schema. Observe PostgreSQL's deadlock victim and verify a fresh retry. Keep the live ledger lock order intact.
9. **Reconciliation alert.** Create synthetic inconsistent rows in isolated test fixtures. Extend the diagnostic to report missing actors and duplicate audit references without editing history.
10. **Design a full reversal.** Specify eligibility, insufficient recipient funds, authorization, duplicate prevention and deterministic locks. Implement a unique link to the original and compensating postings with a concurrent reversal test. Do not expose a route until those tests pass.
