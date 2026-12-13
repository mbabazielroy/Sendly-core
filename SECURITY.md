# Security policy for the simulator

Use synthetic identities and unique test passwords on a trusted local machine. Never enter financial credentials or connect payment systems. Report suspected vulnerabilities privately to the repository owner through GitHub private vulnerability reporting if enabled. Exclude secrets, cookies, tokens, hashes and personal data from issues and screenshots.

## Boundary

The browser receives a host-only HttpOnly SameSite=Strict JSESSIONID. Secure defaults to true. Compose disables Secure only on loopback HTTP. Always use TLS and Secure cookies for any shared environment. No cross-origin API access is granted. Keep the default CSP and synchronizer token on every mutation, including registration and login. Sessions end after 15 minutes idle or eight hours absolute. Password changes and account transitions increment revision, checked before the next authenticated request.

BCrypt cost 12 hashes the exact password. Policy requires 12 code points and at most 72 UTF-8 bytes. No email verification, recovery or MFA is implemented. Never reuse passwords. The server applies a shared fixed window of 20 attempts per source IP per minute on login, registration and password change. It ignores untrusted forwarding headers. A reverse proxy or a shared network can group legitimate users under one address. Add trusted edge policy before shared use.

## Local administrator bootstrap

Registration always assigns USER. For controlled local testing only, create a separate synthetic user and take its UUID from settings. As the database owner, open `docker compose exec db psql -U sendly` and run the following. Confirm exactly one inserted event. Sign in again. There is no public role assignment endpoint.

```sql
\prompt 'Synthetic member UUID: ' member_id
WITH promoted AS (
  UPDATE member SET role='ADMIN',scopes='{RISK}',revision=revision+1
  WHERE id=:'member_id'::uuid AND role='USER' AND status='ACTIVE'
  RETURNING id
)
INSERT INTO security_event(request_id,action,target)
SELECT gen_random_uuid(),'LOCAL_ADMIN_GRANTED',id FROM promoted;
```

Administrators can suspend or resume wallets and disable or reactivate other accounts through the API. They have no general read access to another member's wallet. Member and wallet status controls are API-only. Disabling access does not delete records. Use an independent privileged operator process for recovery before any shared deployment.

## Logs and data

Security events hold request UUID, timestamp, action and optional actor and target UUIDs. Credentials, cookies, tokens, email, body and query strings have no event fields. Treat UUIDs as pseudonymous. Keep SQL parameter logging and request-body tracing off. Correlate failures using X-Request-Id. Only the database owner should inspect events. The restricted application identity can insert events and cannot read, change or delete them. The owner can tamper with them. There is no external immutable sink.

Proposed lab retention for nonfinancial events is 30 days. Never purge FUND, TRANSFER or REVERSAL events separately from the permanent journals. A database owner must review and purge expired events manually, including any backup copies. No automated audit expiry is claimed. Authentication source addresses reside separately in auth_window, with cleanup every ten minutes for rows older than one hour while running. Browser tests leave synthetic records. Use disposable volumes. On suspected leakage rotate both database credentials, restart the service to clear sessions, preserve minimum incident evidence and review administrative actions.

Before broader deployment require TLS, managed secrets, monitored backups, verified identities, request-size limits, MFA for administrators, hardened migrations, redacted central logging and a reviewed retention policy. See [threat model](docs/threat-model.md).

## Financial boundary

Treat the simulator as private. The local and hosted test setups explicitly enable the controller after integration checks. Only the signed-in owner may send. ADMIN with ISSUE may simulate issuance to an active wallet. Setting a role requires the independent operator procedure. Never put the database owner login into the API container.

The restricted runtime receives EXECUTE on post_simulation and SELECT on wallet_balance and receipt. The dedicated function owner sendly_poster is a cluster-wide NOLOGIN role. Use an isolated PostgreSQL cluster with a trusted owner. Do not reuse this role for another application. Migration checks reject elevated flags and inherited membership. Definer functions pin pg_catalog and public with pg_temp last, revoke PUBLIC execution and rely on a protected public schema. Verify no unrelated schema creator grants before use. Existing member and wallet grants remain sensitive. A compromised runtime can assert actor IDs to the procedure or tamper with credentials. This design trusts the authenticated web layer and does not defend against arbitrary execution as that login.

Treat idempotency keys, receipt identifiers and counterparty wallet IDs as private. Keep the pending draft only in per-tab session storage. After uncertain outcomes use the same key. Do not reset a database to clear a conflict. Inspect history, retain evidence and reconcile before creating new instructions. Monitor repeated issuance, rate-limit at a trusted edge and require stronger operator controls before any wider exposure.

## Recovery operations

Use distinct synthetic administrator accounts in separate browser profiles. Only the assigned independent checker can approve and execute. Budget changes and financial reopening require independent CONTROL approval. Restricting operations and manual scans remain single-operator actions. Retain case events, control reasons and linked audit evidence with financial history. Notes must contain only synthetic facts. Avoid logging case bodies, keys or operational snapshots. ADMIN metrics are private. Restrict access to the app login because it can assert service actors and call coordination functions. Preserve findings and follow the [recovery runbook](docs/phase4.md) after an anomaly. Do not weaken the gate to resolve an incident.

## Phase 5 boundaries

The example grants RISK only. Use separate users for ISSUE, RECOVERY and CONTROL by substituting the appropriate scope during owner provisioning. Two distinct CONTROL principals are needed for a budget or relaxation, and two RECOVERY principals for reversals. To update an existing administrator use the same audited CTE, filtering on role ADMIN and changing only scopes for the selected synthetic ID. Reauthenticate after the revision changes. Never grant scope writes to sendly_app. A single ADMIN still has status, metrics, overview and manual scan privileges. No synthetic identity assurance prevents collusion.

The application role cannot execute internal posting, compensation or unilateral control helpers. It still asserts actor data and reads operational projections. Protect it as service authority. Provider keys are random lab-only values held in process memory. No webhook route is permitted on the application. Keep provider and ML experiments isolated. See [incident response and package inventory](docs/phase5.md).

## Phase 6

Use UID 70 only for the pinned Alpine database image. Validate volume permissions before switching images. Do not restore root startup for convenience. Keep the lab router loopback-only. Treat JFR files and database dumps as sensitive. The normal request credential is trusted for actor identity. See [advisory evidence](docs/audit6.md).

## Phase 7

The private candidate uses distinct database and app credentials. SQL policy operators are opt-in. Member revision cannot rewind, but a stolen service login can change credentials and access trusted actor operations. The scheduler shares this trust boundary. Restrict the service to a trusted local machine. Do not expose Actuator, the demo or administrative tools publicly. Follow [rotation and response steps](docs/runbook7.md).
