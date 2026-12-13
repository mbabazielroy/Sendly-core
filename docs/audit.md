# Foundation review · 2026-12-12

Scope: all 30 tracked files at 06cc5f9 and history back to ca39d0d. Reviewed Java, SQL, React, TypeScript, dependency metadata, scripts, images, workflows and documentation. This is a code and build review. It gives no assurance against unknown vulnerabilities.

## Evidence before changes

A detached worktree with no build outputs, a fresh auditdb on PostgreSQL 17 and npm ci used the existing host JDK 21, Maven cache and Docker service. Maven clean verify passed 3 tests. Vitest passed 4, tsc and Vite built, health returned UP on port 8091 and a new Playwright Chromium test saw KWD 0.001 from the packaged API. Hosted run 49033283278 also built from a fresh runner. No cold-cache or bit-for-bit reproducibility claim.

| Severity | Evidence and consequence | Disposition |
|---|---|---|
| Critical dependency alerts | OSV Scanner 2.2.4 java/archive on extracted BOOT-INF/lib found 15 advisory matches across five packages (2 critical, 5 high, 8 medium). Spring MVC 6.2.19 matched GHSA-j9f9-w8pj-32f8 and GHSA-pc63-qcmh-9cmg. Jackson 2.21.4, Log4j API 2.24.3 and Spring Web also matched. Version matches do not establish reachability. | Upgraded Boot BOM and MVC test modules to 4.1.3 before adding private endpoints. See rescan below. |
| High if shared | Compose grants the API the PostgreSQL bootstrap identity. Loopback binding limits external exposure. | Local lab only. Separate runtime grants required for identity rollout. |
| Medium | No owner FK or authenticated principal. Arbitrary UUIDs can be inserted by a DB writer. | No write API in V1. Require a forward migration before wallet writes. |
| Medium | Currency FK test caught any integrity violation. Future owner failures could mask regressions. No browser coverage. | Check exact constraint and add Chromium in CI. |
| Medium | Mutable action and image tags permit unreviewed drift. | Pinned action SHAs and PostgreSQL/JRE digests. Review updates regularly. |
| Low | Smoke script checks HTTP only. Malformed JSON could break rendering. | Browser assertion added. Add negative interaction coverage in Phase 2. |

## Dependencies and credentials

The Google HTTPS mirror maps only central. Its availability workaround follows an observed 429. It adds trust in Google and can lag Central. Maven -C fails on checksum mismatch but provider-hosted checksums cannot authenticate a compromised provider. npm ci checks lock integrity. All 99 original package entries had public registry URLs and integrity fields. npm audit returned zero findings. Maven plugins, base OS and build infrastructure were outside the Java archive scan. Tool patch versions and hosted images still drift. Prefer an independently verified repository snapshot for release builds.

History keyword review and inspection found no live passwords, keys or committed .env. The literal ephemeral-ci-only configures a disposable service on the runner. Never reuse it. A manual history review cannot rule out arbitrary encoded secrets.

## Financial review

V1 enforces uppercase three-letter codes, scales 0–4, FK and owner/currency uniqueness. BigInt formatting handles signed values above the JS safe range. There are no stored balances, writes or floating-point transfers. Future posting code still needs checked arithmetic, immutable precision, per-currency conservation and concurrency tests.

## Retest

Boot 4.1.3 passed Maven -C clean verify (3 tests). The same OSV command reported no issues after 54 archive extraction calls. Vitest passed 4 tests and npm audit reported zero findings after adding Playwright.

## Phase 2 remediation evidence

PR #1 CI run 49035065438 passed. V2 adds the ownership FK. The test profile targets sendly_test, and migration mode exits before serving requests. The web runtime uses sendly_app. PostgreSQL privilege checks returned false for event UPDATE, event DELETE and member.role UPDATE. Playwright passed against this restricted login. The migration owner remains an elevated local bootstrap account. Archive scans cover packaged Java dependencies only. Rerun with OSV Scanner 2.2.4 from the repository root after building.

```sh
dir=$(mktemp -d)
unzip -q backend/target/core-*.jar 'BOOT-INF/lib/*' -d "$dir"
osv-scanner scan source --experimental-plugins java/archive -r "$dir"
```
