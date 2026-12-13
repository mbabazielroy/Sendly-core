# Release notes

## 1.0.0 · Proposed stable portfolio release (unpublished)

Reviewed candidate 1.0.0-rc.1 at 8550f85. Version 1.0.0 aligns Maven, the API contract, frontend and application image metadata. Financial logic and migrations are unchanged. See [draft announcement](docs/release-description.md).

### Candidate changes

- Added V10 monotonic member revisions and two-operator currency review and rejection thresholds.
- Preserved V1–V9 and historical instruction compatibility. Back up before migration. A global policy remains applicable until a newer matching threshold version is approved.
- Added a private Compose overlay, separate migration execution, non-root database image without the active gosu helper and CI scans.
- Added logical restore verification, larger JIT probes, stress evidence, mobile and desktop screenshots and an independent-learning workbook.
- Local simulator only. Shared hosting, settlement, executable FX, live external monitoring and production recovery are excluded. See [limitations](docs/phase7.md) and [upgrade procedure](docs/runbook7.md).

No release tag, publication, license selection or deployment is implied by this file.
