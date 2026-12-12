# Phase 2 acceptance

| Criterion | Actual evidence | State |
|---|---|---|
| Valid registration, normalization, duplicate response and bcrypt | AccessTest compares the saved hash and login profile | Passed |
| Invalid credentials, bad email, oversized password, role injection, throttling | AccessTest exercises filters and PostgreSQL, preloads count at threshold | Passed |
| CSRF and CORS | Missing token rejected, foreign origin receives no grant, normal browser writes pass | Passed for tested routes |
| Logout, password change, disabled account, stale sessions | Two sessions and an expired sign-in timestamp in AccessTest | Passed. Idle timeout configured, no 15-minute wall-clock test |
| No foreign access or forged value | Owner-filtered 404, user denied admin operations, unknown money property rejected | Passed |
| Wallet lifecycle and concurrency | Suspension, resumption, invalid transitions, duplicate insert and two concurrent requests producing 201 and 409 | Passed |
| PostgreSQL integrity | V1 and V2 constraints tested for foreign keys, unsupported currency, uniqueness, status and role | Passed |
| Audit | Correlated failed login and denied wallet event asserted. Reviewed event counts and restricted grants | Passed for sampled events. External integrity pending |
| Dashboard | Playwright registration, failed and valid login, four currencies, refresh, password change, logout and 390px width | Passed in Chromium |
| Accessibility | Axe WCAG 2.0/2.1 A and AA tags on login and desktop/mobile wallet views | Automated subset passed. Manual assistive technology review pending |
| Contract | Swagger Parser schema validation and CSRF declarations in Vitest | Passed. Full runtime contract diff pending |
| Financial scope | Zero literal in Wallets, no amount input, no postings | Simulation only. Ledger planned |
