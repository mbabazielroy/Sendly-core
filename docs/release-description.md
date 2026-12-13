# Sendly Core v1.0.0 — Local simulation portfolio

**Proposed release text. Unpublished.** The reviewed build identifies itself as 1.0.0-rc.1. Confirm the final version and reverify any changed build before publication.

Sendly Core demonstrates how a wallet system can handle concurrent requests, ambiguous network outcomes and financial corrections. It uses synthetic identities and balances throughout.

## Highlights

- Multi-currency wallets, exact minor units, double-entry postings, same-currency transfers and durable retry keys.
- Controlled simulated funding, gross issuance limits, risk decisions, reservations and independently approved recovery.
- Automated reconciliation, restricted financial modes and private operational metrics.
- Local Compose demonstration with a private PostgreSQL network, migration step and restricted web credentials.

## Verification

The reviewed build passed 37 Java tests, six frontend tests and four Chromium workflows. A separate [clean runner](https://github.com/mbabazielroy/Sendly-core/actions/runs/49123232359) built, started and stopped the local demonstration. See [performance and recovery evidence](https://github.com/mbabazielroy/Sendly-core/blob/6f47817/docs/phase7.md) for experimental boundaries and missed performance targets.

## Before starting

Use the repository README and run scripts/demo.sh up. Open http://127.0.0.1:8180 and use synthetic credentials only. Stop with scripts/demo.sh down. Back up any existing development volume before upgrading. V10 preserves existing instructions and adds dual-control currency threshold configuration. Review the runbook before migrating.

Keep access local. No public administrator sandbox, real funds, external settlement or foreign exchange execution. Provider, projection, two-node and ML labs are separate experiments. AI-assisted portfolio work. No production or compliance claims.
