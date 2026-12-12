# Engineering decisions

## 001 · Modular monolith — accepted

One deployable Spring Boot process and one database keep posting, deduplication and auditing inside a local transaction. Modules share scaling and release cycles. Revisit service separation only with measured operational needs.

## 002 · Exact amounts — accepted

Store integer minor units with currency metadata. BIGINT bounds the range, so use checked Java arithmetic and reject overflow. JavaScript BigInt preserves values past 2^53. Rates and rounding policy require a separate decision before FX support.

## 003 · PostgreSQL coordination — planned

Unique constraints and row locks serialize conflicting writes. A busy account can limit throughput. Benchmark contention before adding projections or caching. Redis introduces invalidation and lock expiry risks. Kafka adds delivery and ordering concerns. Consider an outbox and broker when independent consumers require durable asynchronous delivery.

## 004 · Direct JDBC and Flyway — accepted

Explicit SQL makes constraints and future locking queries reviewable. The cost is manual mapping and PostgreSQL-specific tests. CI uses PostgreSQL to exercise the same constraints as local development.
