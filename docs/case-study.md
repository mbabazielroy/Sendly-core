# Sendly Core 1.0.0
Local simulation · AI-assisted engineering portfolio

## 01 / When a receipt disappears

A browser sends a transfer and loses the response. The customer sees a timeout. PostgreSQL may already have committed the transfer. Retrying with a new instruction could debit the wallet twice.

Sendly Core gives the instruction a durable identity. The authenticated actor, operation and client key identify the request. A matching retry recovers its outcome. A changed payload conflicts. This works across application processes because PostgreSQL owns the record.

### Follow the money

Start with a synthetic USD 750 posted balance. Reserving USD 600 leaves USD 150 available. The reservation changes spending authority without changing the ledger. If approved and consumed, the journal debits the sender liability and credits the recipient liability by 60,000 cents each. An eligible reversal adds compensating entries under independent control. The original stays visible.

### What to inspect

- [Ledger design](accounting.md) explains why both postings must commit together.
- [Two-process experiment](verification7/nodes.txt) records one journal from duplicate funding requests.
- [Recovery exercise](verification7/restore.txt) verified 41 synthetic journals after logical restoration.

## 02 / Why a full check slowed down

Adding diagnostics increased the cost of reconciliation. Removing checks would make the benchmark easier while weakening the control. The investigation compared query plans and compilation cost before limiting PostgreSQL JIT suppression to the scan.

### The measured result

Across 2,516 journals the archived local median fell from [151.83 ms](evidence/release8/result.json) to [24.69 ms](evidence/release9/result.json). That is an 83.7% reduction for this pair. It measures a database diagnostic. It says little about an authenticated transfer through a browser.

The contended transfer workload missed its 200 writes per second target. A faster projection lookup remained experimental because a cached balance would need atomic maintenance, drift detection and recovery before it could safely authorize spending.

### Where the demonstration ends

Java 21 and Spring Boot serve a React and TypeScript interface. PostgreSQL coordinates financial effects. Sessions remain node-local. Operational credentials are trusted and the application stays on loopback. Mock providers and synthetic classifiers cannot move funds. The archived measurements predate the version change.

Codex assisted implementation, testing and writing. This personal portfolio demonstrates engineering decisions using synthetic activity. It makes no employment, independent authorship, customer or production claims.
