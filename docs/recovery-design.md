# Recovery contract before implementation

PR #3 merged into feature/identity-and-wallets after PR #2 had reached main. Base 35aaff9 therefore lacked the reviewed tree. The first commit on feature/financial-recovery carries the exact 88bc0ed tree onto main. Review the recovery changes after that commit. Never apply the old branch again on top of the result.

## Accounting and eligibility

A case never posts. The only financial action is explicit execution of an approved full reversal. Keep the original source and destination fields as historical coordinates. Reference the unique original and negate its two signed postings on exactly the same accounts and currency. For simulated funding of USD 50, debit the recipient liability 5000 and credit SIM_RESERVE 5000. For a USD 12 transfer from A to B, debit B liability 1200 and credit A liability 1200. The original never changes. No partial amounts, fees, FX, reversal of a reversal or replacement credit. Partial recovery would need a serialized remaining-amount calculation, ordering and per-part authorization, so it is deferred.

The original must exist and be unreversed. Require active participants and wallets, sufficient funds in the original destination, room in the original sender wallet and active independent administrators. If the economic checks fail, retain a BLOCKED case and structured explanation without a journal. Resolve the cause independently, then retry with the same key. Never bypass restrictions.

## Case and approval protocol

OPEN → UNDER_REVIEW → APPROVED → EXECUTED → CLOSED. UNDER_REVIEW can instead reach REJECTED, a terminal decision. APPROVED can reach BLOCKED and retry. There is no withdrawal or automatic retry. Maker opens with a reason. A different administrator takes review and alone may approve or reject. The service executes only on explicit signed-in checker command, after verifying both current authorities. Record role evidence via member references, revisions and append-only events. Changes to approval authority fail closed. Notes are structured by action, timestamp and author. The unique original link prevents multiple full recoveries even with competing keys. Permanent fingerprint is actor, REVERSAL, key and case ID with immutable original, amount and currency.

Use the existing ADMIN role plus distinct identities for reversals. A single administrator may still issue within budget, manage policy, control the mode and review findings. This simulation does not verify real identities. A shared operator or duplicate synthetic identities can defeat organizational independence.

## Lock order

Serialize financial keys, then take the shared global financial gate, recovery case including its approval, sorted members, wallets and ledger accounts. Original journals are immutable references. No mutable original-row lock is needed. Serialize per-currency issuance last. Mode transitions acquire the exclusive gate first. Recheck authority under the member locks. Never acquire case locks from an ordinary posting. READ COMMITTED plus fresh reads after waits protects balances. Use the existing bounded abort policy. Successful retries return stored references without a new mutation.
