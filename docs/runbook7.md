# Local deployment and recovery

## Start a private demo

Use Linux with current Docker and Compose 2.24.4 or later, JDK 21, Maven 3.9, Node 24, npm, OpenSSL, curl and a POSIX shell. Allow several GiB of spare disk for images and intermediate layers, especially with Docker VFS. Run scripts/demo.sh up from a trusted checkout. It packages with tests skipped for startup only. Full verification is separate. The command creates private .demo.env with two generated credentials, builds pinned-base images, starts PostgreSQL on an internal network, runs a separate migration container, provisions sendly_app with psql and starts the restricted app on http://127.0.0.1:8180. The app filesystem is read-only except temporary storage. It has one CPU, 512 MiB memory and eight pool slots. Do not forward the port or expose Docker access.

Run scripts/demo.sh down to stop and remove the demo containers. The named volume and credentials persist. Keep .demo.env private, out of backups of source and version control. To reset safely, use a separate disposable machine or Docker context with a clean checkout. Archive the old volume before any separately authorized removal. Never delete the development database to reset the demo. The demo uses project sendly-demo. The normal development project on ports 8080 and 5432 remains separate.

For local synthetic administrators, replace the Compose invocation in SECURITY.md with the following command and use its audited promotion SQL. Create separate ISSUE, RISK and two RECOVERY identities. Keep CONTROL identities separate. A single scope does not remove every coarse ADMIN permission. No operator credentials are distributed.

```sh
docker compose --env-file .demo.env -p sendly-demo -f compose.yaml -f compose.demo.yaml exec db psql -U sendly
```

If local Maven or npm access is proxied, install trusted organizational CAs through supported tooling. Keep signature checks on. This workspace ran out of disk while creating a second project. The GitHub runner successfully exercised scripts/verify-demo.sh using clean images, private networking, anonymous metrics denial, zero accounting faults and graceful stop. The [final clean-install check](https://github.com/mbabazielroy/Sendly-core/actions/runs/49123232359) subsequently ran the complete up and down commands on the merged candidate. Two-process behavior is tested separately with scripts/nodes6.py.

## Operational controls

- Rotate the application password with the service stopped. Update the private APP_PASSWORD value, rerun provisioning against the correct project, restart and check grants. The owner password requires a coordinated PostgreSQL password change and private environment update. Editing initialization variables alone does not rotate a persistent role. Revoke active connections separately during compromise.
- Preserve DIRECT grants for migration separately from the web user. The local migration identity is also the database owner. A privileged DBA provisions two dedicated non-owner SQL logins outside Git, maps each to one independently authorized CONTROL member through policy_operator and grants USAGE on public, SELECT on threshold_request, threshold_decision and risk_policy plus EXECUTE on request_threshold and approve_threshold. Do not grant INSERT or UPDATE. Keep mappings fixed while approvals are outstanding. Revoke credentials and increment member revision to invalidate pending authority. Do not use SET ROLE to impersonate the session_user.
- One operator calls SELECT request_threshold('EUR',100000,9000000,'Synthetic exercise') in their own database session. The checker verifies issuer, reason, currency, prior version and exact integer thresholds before SELECT approve_threshold with the returned UUID. Stale proposals require a fresh request. Verify the new linkage in threshold_decision. Roll forward through another approved version if needed. No public configuration endpoint exists.
- Admin-only GET /actuator/metrics allows inspection of sendly.financial.operations, sendly.financial.latency, sendly.reconciliation.runs, sendly.reconciliation.discrepancies, jvm.memory.used and hikaricp.connections.active. Never export session cookies or member identifiers. A stopped app loses in-memory counters. Use database reconciliation as the durable signal.
- On an uncertain transfer, inspect own instructions and receipts, retry only the original key and payload. On a critical finding retain READ_ONLY, preserve run and finding evidence, investigate under separate authority and require the existing dual-control recovery flow before reopening.

## Verification and recovery

Use README developer setup in a private disposable clone. Install Python 3.12 and a virtual environment with pip install --only-binary=:all: --require-hashes -r scripts/lab-requirements.txt. DB_PASSWORD is the local database owner secret. APP_PASSWORD is the restricted web login secret. Keep assertions enabled. Use disposable databases. The lab scripts can create temporary SQL roles and terminate their own child processes.

```sh
python scripts/lab.py
python scripts/recovery6.py
python scripts/release7.py
python scripts/provider_lab.py
python scripts/nodes6.py
python scripts/lab.py kill
sh scripts/measure.sh check-v8 8
sh scripts/measure.sh check-v9 9
python scripts/jit7.py
python scripts/load6.py --sustained
```

Use a new checkout because some output filenames are fixed. The exact historic Phase 6 load script is at 1e71841. Run node release-chart.mjs inside frontend with Chromium installed to regenerate the chart. The ML lab has separate dependencies in docs/models.md. Run the GitHub verification workflow on all review commits. Each result archive contains minimal SBOMs and SHA-256 manifests. Verify hashes against the corresponding build outputs. A checksum alone is not a provenance signature.

For **development Compose only**, quiesce writers and run scripts/backup7.sh. It writes a custom-format logical dump and digest into a new private directory under HOME/.local/state/sendly or BACKUP_DIR. Schedule only with a separate restricted service environment and explicit retention policy. Access is controlled by umask 077, without encryption. Keep on encrypted local storage. For offsite copies require authenticated encryption, independent key custody and verified recovery. No scheduled job or external upload was enabled.

Run python scripts/restore7.py with the source quiescent. It creates a new backup, validates its checksum, restores into a randomly named separate database in one transaction, compares history and policies, checks independent balances and runs reconciliation, then drops only the generated test copy. Do not restore an untrusted archive. For an incident preserve the original, isolate an independently controlled recovery cluster, restore roles separately, verify the approved archive hash, compare journal and event history and re-evaluate expiry before permitting writes. Do not use the rehearsal script as a live cutover tool.

Rollback uses a known compatible image and additive schema. V10 changed financial admission semantics. Never blindly roll back functions or replay migrations out of order. Freeze writes on incompatibility and use a reviewed forward migration. A pre-upgrade restore would omit later commits. Obtain explicit approval for data recovery decisions. A logical dump captures a snapshot. PITR additionally requires a compatible base backup and uninterrupted archived WAL. No PITR test, offsite resiliency, continuous backup or RPO/RTO guarantee.

## CAD 0 cloud assessment

No cloud account or billing action was needed. The [AWS official free plan](https://aws.amazon.com/free/) reviewed on 13 December 2026 advertised up to USD 200 in credits for eligible new customers and an end after six months or earlier credit exhaustion. Eligibility, regional rates and exchange rates for the owner were not established. Free access is temporary. No durable hosted CAD 0 configuration was verified. Budget alarms cannot enforce a hard cap.

The provider-free proposal in infra/main.tf was formatted and validated with Terraform 1.13.5. No provider resources exist and no apply operation was performed. Network, TLS, private compute, managed PostgreSQL, rotation boundaries, backup durations and ownership tags are configuration requirements only. The private load balancer would accept approved VPN traffic. Maintain two zones and keep database ingress limited to the application and migrations. Deny unapproved egress. Require per-instance health and connection headroom, a signed artifact and short-lived CI credentials before staging. Kubernetes was unnecessary for this lab.

Before paid approval estimate compute hours, database class and storage, IOPS, outbound traffic, load-balancer hours, public addresses, NAT, secrets, logging ingestion and retention, snapshots and backup replication using the [provider calculator](https://calculator.aws/). Convert to CAD including tax and contingency. Require written ceiling and expiry. On teardown first export approved evidence, stop writers and remove access. Delete approved compute, load balancers, addresses, storage, snapshots and logs according to retention obligations. Verify inventory and subsequent invoices. No teardown or resource creation was performed in a cloud account.
