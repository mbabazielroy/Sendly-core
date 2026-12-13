package io.sendly.access;

import io.micrometer.core.instrument.MeterRegistry;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;

@Service
class Reconciler {
    private final JdbcTemplate db;
    private final MeterRegistry metrics;
    private final TransactionTemplate coordinator;
    private final FinancialWork work;

    Reconciler(
            JdbcTemplate db,
            MeterRegistry metrics,
            PlatformTransactionManager manager,
            FinancialWork work) {
        this.db = db;
        this.metrics = metrics;
        this.work = work;
        coordinator = new TransactionTemplate(manager);
    }

    @Scheduled(
            fixedDelayString = "${sendly.scan.interval:PT15M}",
            initialDelayString = "${sendly.scan.delay:PT2M}")
    void scheduled() {
        try {
            scan(null);
        } catch (RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger(Reconciler.class)
                    .warn("Scheduled scan incomplete: {}", e.getClass().getSimpleName());
        }
    }

    UUID scan(Actor actor) {
        return coordinator.execute(
                status -> {
                    // This transaction holds only the coordinator lock. Independent commits
                    // make RUNNING visible and preserve the run ID across worker failures.
                    if (!Boolean.TRUE.equals(
                            db.queryForObject(
                                    "select pg_try_advisory_xact_lock(712,404)", Boolean.class)))
                        throw new Problems.Failure(409, "SCAN_BUSY");
                    UUID id =
                            work.run(
                                    "SCAN",
                                    () ->
                                            db.queryForObject(
                                                    "select begin_scan(?,?)",
                                                    UUID.class,
                                                    actor == null ? null : actor.id(),
                                                    actor == null ? null : actor.revision()));
                    try {
                        long n =
                                work.run(
                                        "SCAN",
                                        () ->
                                                db.queryForObject(
                                                        "select finish_scan(?,false)",
                                                        Long.class,
                                                        id));
                        metrics.counter(
                                        "sendly.reconciliation.runs",
                                        "outcome",
                                        n == 0 ? "clean" : "discrepancy")
                                .increment();
                        metrics.counter("sendly.reconciliation.discrepancies").increment(n);
                        return id;
                    } catch (RuntimeException e) {
                        metrics.counter("sendly.reconciliation.runs", "outcome", "failed")
                                .increment();
                        work.run(
                                "SCAN",
                                () ->
                                        db.queryForObject(
                                                "select finish_scan(?,true)", Long.class, id));
                        throw e;
                    }
                });
    }
}
