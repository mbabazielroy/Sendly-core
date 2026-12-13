> Phase 2 historical walkthrough. For the current transaction implementation see [the ledger guide](ledger-guide.md).

# Engineering walkthrough

Start with [the client](../frontend/src/main.tsx). Follow the submit handler into [api.ts](../frontend/src/api.ts). The client gets a fresh CSRF token for each mutation and lets the browser manage cookies. Nothing persists a password or session token in local storage. Reload restores the UI from /me, /currencies and /wallets.

In [the access package](../backend/src/main/java/io/sendly/access/), read SecurityConfig first. Request correlation, freshness and the rate window run before CSRF. Route rules control which principal can invoke a controller. AuthController accepts narrow DTOs and calls Identity, which applies hashing and account rules. Login replaces the anonymous session and explicitly saves the new Spring context. Spring resolves Actor for protected controller arguments. Only a subset of that principal reaches /me.

Trace POST /wallets into Wallets.create. The service checks currency support and locks the active member row under the expected revision. PostgreSQL decides ownership uniqueness. An insert returning no row means another wallet already exists. For a successful insert, Audit appends an event in the same transaction. If it fails, the wallet insert rolls back. The response uses an exact zero string. No economic activity occurred.

To change a rule, begin with a rejection test in [AccessTest](../backend/src/test/java/io/sendly/AccessTest.java). Update the use case, append a Flyway migration if a stored invariant changes and adjust the [contract](openapi.yaml). Update React and the [browser journey](../frontend/e2e/workflow.spec.ts). Verify with the README commands. A new currency also requires the display name, symbol and contract enum. The original ordered catalog test intentionally makes currency additions explicit.

## Fifteen practice questions

1. **Why sessions?** Same-origin cookies avoid a refresh-token workflow. In-memory sessions trade restart persistence and multi-node simplicity for direct logout. See SecurityConfig.java and decision 005.
2. **Why obtain CSRF before login?** Login changes browser authority. A forced login could put a victim in another account. Spring checks the masked session token. See api.ts and AuthController.java.
3. **How is fixation handled?** AuthController invalidates the previous session, saves a new context and records the sign-in time. AccessTest verifies invalidation.
4. **Why enforce bytes for bcrypt?** Unicode characters take varying space. Identity.java rejects more than 72 UTF-8 bytes to avoid silently treating different passwords as equivalent.
5. **How do you reduce account discovery?** Identity.java hashes before the conflict-aware insert and verifies unknown accounts against a dummy hash. Equal response shapes reduce disclosure. Verified email would address registration probing more completely.
6. **Why check revision on every request?** SecurityConfig.java rejects an old revision even after an account is reactivated. A request already in flight can still finish. Wallet creation rechecks under a lock.
7. **Can simultaneous login attempts exceed the counter?** The upsert in SecurityConfig.java updates one source row atomically. A fixed window still permits bursts across boundaries and affects shared addresses.
8. **Where is wallet ownership enforced?** Wallets.java gets the actor from Spring and includes owner_id in both read queries. UUID unpredictability is incidental.
9. **What prevents duplicate wallets?** V1__catalog_and_wallets.sql enforces the composite unique constraint. Wallets.java maps the losing insert to 409. AccessTest coordinates two requests with a barrier.
10. **Why return 404 for foreign IDs?** The owner-scoped query gives the same result for foreign and absent records. Wallets.java logs the denial internally.
11. **How does suspension differ from disabling?** V2 and the two status services distinguish wallet state from member access. A suspended wallet stays visible. Disabling the member revokes sign-in and sessions.
12. **Can registration assign administrator privileges?** The credentials DTO omits role, unknown fields fail validation, V2 defaults to USER and runtime.sql grants no role writes.
13. **What if audit insertion fails?** Database mutations and their success events share Spring transactions. Session changes and database events cannot be committed atomically. See Audit.java, Identity.java and AuthController.java.
14. **Why expose zero as a string?** Future BIGINT values could exceed JS safe integers. Wallets.java returns a string and format.ts renders BigInt using currency scale. Phase 3 now projects balances from signed postings.
15. **What is still unproven?** AccessTest simulates absolute expiry. The browser journey verifies Chromium behavior, not cross-browser compatibility. There is no load test, immutable external log or verified mailbox flow. See acceptance.md.
