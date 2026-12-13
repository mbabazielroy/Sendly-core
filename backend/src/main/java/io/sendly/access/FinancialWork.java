package io.sendly.access;

import static io.sendly.access.Problems.Failure;

import io.micrometer.core.instrument.MeterRegistry;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.util.UUID;
import java.util.function.Supplier;

@Component
class FinancialWork {
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final MeterRegistry metrics;

    FinancialWork(JdbcTemplate db, PlatformTransactionManager manager, MeterRegistry metrics) {
        this.db = db;
        this.metrics = metrics;
        tx = new TransactionTemplate(manager);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    private void count(String kind, String result) {
        metrics.counter("sendly.financial.operations", "operation", kind, "outcome", result)
                .increment();
    }

    UUID post(String kind, UUID request, Supplier<UUID> operation) {
        count(kind, "attempt");
        long start = System.nanoTime();
        try {
            record Result(UUID id, boolean replay) {}
            var result =
                    run(
                            kind,
                            () -> {
                                var id = operation.get();
                                return new Result(
                                        id,
                                        id != null
                                                && !request.equals(
                                                        db.queryForObject(
                                                                "select request_id from receipt"
                                                                    + " where id=?",
                                                                UUID.class,
                                                                id)));
                            });
            count(kind, result.id() == null ? "blocked" : result.replay() ? "replay" : "commit");
            return result.id();
        } catch (Failure e) {
            count(
                    kind,
                    switch (e.getMessage()) {
                        case "KEY_CONFLICT" -> "conflict";
                        case "INSUFFICIENT_FUNDS" -> "insufficient";
                        default -> "rejected";
                    });
            throw e;
        } catch (RuntimeException e) {
            count(kind, "error");
            throw e;
        } finally {
            metrics.timer("sendly.financial.latency", "operation", kind)
                    .record(System.nanoTime() - start, java.util.concurrent.TimeUnit.NANOSECONDS);
        }
    }

    <T> T run(String kind, Supplier<T> work) {
        for (int attempt = 1; ; attempt++) {
            try {
                return tx.execute(
                        status -> {
                            db.execute("set local lock_timeout='3s'");
                            return work.get();
                        });
            } catch (RuntimeException error) {
                SQLException sql = null;
                for (Throwable t = error; t != null; t = t.getCause())
                    if (t instanceof SQLException cause) {
                        sql = cause;
                        break;
                    }
                if (sql == null || sql.getSQLState() == null) throw error;
                switch (sql.getSQLState()) {
                    case "P3001" -> throw new Failure(400, "INVALID_OPERATION");
                    case "P3002" -> throw new Failure(403, "FORBIDDEN");
                    case "P3003" -> throw new Failure(409, "KEY_CONFLICT");
                    case "P3004" -> throw new Failure(404, "WALLET_UNAVAILABLE");
                    case "P3005" -> throw new Failure(409, "INSUFFICIENT_FUNDS");
                    case "P4001" -> throw new Failure(409, "ISSUANCE_LIMIT");
                    case "P4002" -> throw new Failure(409, "INVALID_TRANSITION");
                    case "P4003" -> throw new Failure(409, "RESTRICTED");
                    case "40001", "40P01", "55P03" -> {
                        if (attempt >= 3) throw new Failure(503, "RETRY_SAME_KEY");
                        count(kind, "retry");
                    }
                    default -> throw error;
                }
            }
        }
    }
}
