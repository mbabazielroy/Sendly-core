> Historical review of 1.0.0-rc.1. Superseded for release decisions by the separate owner approval record.

# Sendly Core local portfolio release review

Review date 13 December 2026. The stable version is proposed. This document grants no authority to publish.

## Source and verification

- [x] [PR 7](https://github.com/mbabazielroy/Sendly-core/pull/7) was already merged at 6f47817 when this review started. Its candidate 8550f85 and main have identical Git trees. Zero review threads, review submissions or conversation comments were reported. An empty review history does not establish independent approval.
- [x] Compared all seven PR heads with their recorded merge trees. Each pair matched. PRs 1, 2 and 4–7 are ancestors of main. Phase 3 head 88bc0ed was carried forward by 9f7e643 with the identical tree 5475a53a1f5c7bd8bcf79bfdf825dffc99f0d5f1. The reviewed source includes migrations V1–V10.
- [x] [Candidate checks](https://github.com/mbabazielroy/Sendly-core/actions/runs/49073921687) and [merged build](https://github.com/mbabazielroy/Sendly-core/actions/runs/49122523671) passed. No application code, financial procedures, grants or deployment scripts changed during final review.
- [x] [Fresh demonstration](https://github.com/mbabazielroy/Sendly-core/actions/runs/49123232359) ran scripts/demo.sh up and down against the merged tree. It verified the homepage, healthy app, loopback binding, unpublished database port, anonymous metrics denial, zero accounting findings and retained volume after shutdown. The [first developer setup](https://github.com/mbabazielroy/Sendly-core/actions/runs/49123466362) stopped at a Maven Central 429. The [development guide](developer-setup.md) and clean-runner verification use the documented mirror with strict checksums.
- [x] Original evidence ZIP SHA-256 is `b8388293c96ea89d5cffd208c947be71dad7e61fbfe3d52678886afb908320f1`. ZIP CRC, all 489 manifest entries, 473 archived Git blobs and both embedded CI head SHAs verified. Portfolio, two-page brief, study workbook, solutions, plans, screenshots and raw samples are present. This verifies internal integrity and consistency with Git. It is not a signature.
- [x] Inventory scope disclosed. The original CI artifact download failed again. The package contains its metadata, workflow summaries, local SBOMs and scan results. Do not claim it contains the original hosted artifact. Keep the historic ZIP unchanged and supply this review separately.

## Résumé claim checks

|Safe project-level statement|Evidence and qualification|
|---|---|
|AI-assisted Java, PostgreSQL and React simulator with 37 Java tests, six frontend tests and four Chromium workflows passing|[Candidate summary](verification7/candidate.txt), backend/pom.xml and frontend/package.json. Keep model steps separate.|
|Compared full scans at 2,516 journals and separately profiled a 10,000-journal query|Recomputed medians from [V8](evidence/release8/reconcile.json) and [V9](evidence/release9/reconcile.json) as 151.833 and 24.688 ms. The 83.7% reduction is one local pair. The [larger query probe](verification7/10000.json) excludes scan bookkeeping.|
|Demonstrated one journal under duplicate funding across two JVMs and restored 41 synthetic journals|[Two-node trace](verification7/nodes.txt), [restore trace](verification7/restore.txt), scripts/nodes6.py and scripts/restore7.py. These were separate same-host experiments.|
|Implemented scoped controls, deterministic review and atomic hold consumption|V7–V10, [model and rollback checks](verification7/model.txt). The reservation reference model ran 100 steps.|
|Compared four classifiers with a deterministic proxy on 24,000 generated profiles|[ML report](risk-ml.json) contains 12,000 training and 4,000 each for validation, testing and shift. No real-world detection claim.|
|Recovered an isolated mock provider command after worker termination|[Worker evidence](verification7/worker.txt) and scripts/provider_lab.py. No customer settlement or network delivery guarantee.|

Use [portfolio copy](portfolio7.md) and retain AI attribution. Personal authorship, employment, revenue, customers and commercial performance do not follow from these results.

## Safety and disclosure

- [x] Enabled scope covers simulated wallets, balanced journals, authorized same-currency operations, permanent retry keys, reservations, independent recovery and reconciliation. SQL currency overrides require separate mapped operators.
- [x] Keep provider, ML, projection and two-JVM experiments separate. Shared sessions, live external monitoring, continuous disaster recovery, integrated settlement and executable FX remain deferred. Terraform contains a design contract only.
- [x] Reviewed [security findings](audit7.md). A stolen web database credential still has significant trusted authority. Scheduler isolation is incomplete. Privileged operators can affect identity mappings. The removed helper remains in upstream image layers. Keep demonstrations private on trusted machines. Never forward the HTTP port.
- [x] Gitleaks reported no leaks. Tracked files, synthetic screenshots and configuration were reviewed. The CI test password is disposable. No live payment credentials, raw dumps, private customer records or proprietary customer contracts were identified. Automated scans and OCR have limits. Dependabot alerts are disabled, so no conclusion about an empty alert queue is possible.
- [ ] Owner to accept or address the personal author email already visible in Git history before wider promotion. A source-only archive avoids distributing Git history. Do not rewrite shared history without explicit approval.
- [ ] Owner to review the public disclosure of architecture, thresholds, operational controls and roadmap. Public source visibility grants no general reuse license. No license decision has been made.
- [ ] Confirm the final commit, README and proposed [release text](release-description.md) and [changelog](../CHANGELOG.md). The build and API still identify 1.0.0-rc.1. Resolve the stable version identity explicitly and verify the chosen artifact before calling it v1.0.0.
- [ ] Require green checks and matching hashes on the exact approved revision. Obtain explicit authorization separately for merging review changes, tagging and publication. Public hosting and paid infrastructure remain excluded.

**Decision.** The candidate is suitable for private local demonstration. Hold stable publication pending the unchecked owner decisions.
