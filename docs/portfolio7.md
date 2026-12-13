# Sendly Core 1.0.0 · AI-assisted local simulation project

## Recruiter description

Sendly Core is an AI-assisted, simulation-only portfolio project about protecting financial records when requests race or responses disappear. It combines a Java and PostgreSQL ledger with a React dashboard, synthetic risk review and repeatable experiments. The engineering report shows both the reconciliation improvement and a missed transfer-throughput target.

## Website project description

**What happens if a transfer commits and the browser never hears back?** Sendly Core lets you examine that failure in a local wallet simulator. Follow one instruction from an authenticated request through a financial hold, double-entry posting, receipt and compensating reversal. Inspect execution plans, concurrency experiments and a checksummed restore. All activity is synthetic. The implementation and experiments were produced with Codex assistance.

## GitHub description

Local-only v1.0.0 Java and PostgreSQL wallet ledger with exact money, idempotent transfers, dual-control recovery, risk holds and reproducible reliability experiments. AI-assisted portfolio.

## LinkedIn draft for owner review

I’m sharing Sendly Core, an AI-assisted financial infrastructure simulator and learning project. One question guided the performance investigation. Why did reconciliation slow down after risk checks were added? In a local 2,516-journal comparison, the median full scan took 151.83 ms before a function-scoped JIT change and 24.69 ms afterward. The same project also documents a throughput target it missed. The source includes reproducible experiments, a private demonstration and a study programme. All funds and identities are simulated. Codex assisted with implementation, testing and documentation. No real payment processing is involved.

## Evidence-based résumé language

Use these as project results. Add first-person coding claims only for work you personally implemented and can explain.

- AI-assisted portfolio simulator using Spring Boot, PostgreSQL and React, with 37 Java test cases, six frontend tests and four Chromium workflows passing on the archived candidate.
- Reproducible local benchmark comparing full accounting diagnostics across 2,516 journals, with a follow-up 10,000-journal query-plan experiment.
- Demonstrated one durable journal across duplicate requests to two JVMs and verified an isolated logical restore against 41 synthetic journals.

## Five-minute demonstration

1. **0–1 minute.** Introduce the simulated-only label, sign in with a disposable identity and show two currency wallets. Explain currency scale.
2. **1–2 minutes.** Show an authorized USD 125.75 issue and a USD 25.25 transfer. Open the sender and recipient receipts. Show the recorded Playwright lost-response test and explain the same-key replay.
3. **2–3 minutes.** Use a new scenario with USD 750 funded and USD 600 held. Point to USD 150 available and the separate RISK investigator. Show release and the absence of a new transfer journal.
4. **3–4 minutes.** Show independent reversal review, a rejected self-approval and the original plus compensating receipt. Open reconciliation history and explain what a discrepancy would block.
5. **4–5 minutes.** Compare the scan times, the missing JIT block at smaller analyzed scale and the failed throughput target. Finish with authorship and limitations.

## Fifteen-minute technical walkthrough

- **0–3 minutes.** Follow AuthController, SecurityConfig and Ledger. Show CSRF, actor-derived ownership and the difference between a route cookie and authority.
- **3–6 minutes.** Read the V10 financial functions. Identify the policy epoch, deterministic locks, permanent key, reservation and deferred checks. Predict the result of two overlapping requests.
- **6–9 minutes.** Walk scripts/release7.py. Show stale authority, independent control, competing versions and why a failed consumption leaves a hold intact.
- **9–12 minutes.** Trace nodes6.py, the isolated provider lab and restore7.py. Compare a real killed process with an injected timeout. Explain the difference between durable effects and delivery.
- **12–15 minutes.** Walk the before and after plans and the rejected index. Show the 16,050-request workload, scope boundaries, unsolved service compromise risk and the limits of the local demonstration.

Use screenshots or prior logs when live setup is unavailable. Identify them as recorded evidence. Do not screen-share secrets, shell environment variables or raw database dumps.

## Rights and attribution

Codex implemented and tested these changes and drafted this material. This repository is a portfolio and learning exercise. The owner can add personal notes and independently authored patches after completing the study exercises. There is no claim of employment, customers, revenue or real transaction volume.

No public license has been selected. Public GitHub visibility does not confer a general license to reuse the work. Platform terms and existing third-party licenses still apply. Retaining rights preserves licensing options. MIT and Apache-2.0 permit broad reuse, with express patent provisions in Apache-2.0. Copyleft may impose source-sharing obligations. A proprietary or dual-licensing strategy requires an ownership and dependency review before commercialization. Obtain legal advice on contributor rights, AI-assisted material and trademarks before deciding.
