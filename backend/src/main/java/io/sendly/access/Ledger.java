package io.sendly.access;

import static io.sendly.access.Problems.Failure;

import io.sendly.ledger.Money;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.time.Instant;
import java.util.*;

@Service
class Ledger {
    enum Operation {
        FUND,
        TRANSFER
    }

    record Receipt(
            UUID id,
            String category,
            UUID source,
            UUID destination,
            String currency,
            String amountMinor,
            Instant postedAt,
            UUID requestId) {}

    private final JdbcTemplate db;
    private final TransactionTemplate tx;

    Ledger(JdbcTemplate db, PlatformTransactionManager manager) {
        this.db = db;
        tx = new TransactionTemplate(manager);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    UUID post(
            Actor actor,
            Operation kind,
            UUID key,
            UUID request,
            UUID source,
            UUID destination,
            Money amount) {
        if (kind == Operation.FUND && !"ADMIN".equals(actor.role()))
            throw new Failure(403, "FORBIDDEN");
        if (key == null
                || destination == null
                || destination.equals(source)
                || (kind == Operation.FUND) != (source == null)
                || amount.minor() < 1
                || amount.minor() > (kind == Operation.FUND ? 10_000_000L : 1_000_000_000L))
            throw new Failure(400, "INVALID_OPERATION");

        for (int attempt = 1; ; attempt++) {
            try {
                return tx.execute(
                        status -> {
                            db.execute("set local lock_timeout='3s'");
                            return db.queryForObject(
                                    "select post_simulation(?,?,?,?,?,?,?,?,?)",
                                    UUID.class,
                                    actor.id(),
                                    actor.revision(),
                                    kind.name(),
                                    key,
                                    request,
                                    source,
                                    destination,
                                    amount.currency().name(),
                                    amount.minor());
                        });
            } catch (RuntimeException error) {
                SQLException sql = sqlCause(error);
                if (sql == null || sql.getSQLState() == null) throw error;
                switch (sql.getSQLState()) {
                    case "P3001" -> throw new Failure(400, "INVALID_OPERATION");
                    case "P3002" -> throw new Failure(403, "FORBIDDEN");
                    case "P3003" -> throw new Failure(409, "KEY_CONFLICT");
                    case "P3004" -> throw new Failure(404, "WALLET_UNAVAILABLE");
                    case "P3005" -> throw new Failure(409, "INSUFFICIENT_FUNDS");
                    case "40001", "40P01", "55P03" -> {
                        if (attempt >= 3) throw new Failure(503, "RETRY_SAME_KEY");
                    }
                    default -> throw error;
                }
            }
        }
    }

    private static SQLException sqlCause(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause())
            if (t instanceof SQLException sql) return sql;
        return null;
    }

    List<Receipt> history(Actor actor, UUID id, int page, int size) {
        if (page < 0 || size < 1 || size > 50) throw new Failure(400, "INVALID_PAGE");
        return db.query(
                """
                select j.id,category,source,destination,currency,amount,posted_at,request_id
                from receipt j where (j.actor=? or exists(
                  select from wallet w where w.id in(j.source,j.destination) and w.owner_id=?))
                  and (?::uuid is null or j.id=?)
                order by posted_at desc,j.id limit ? offset ?
                """,
                (r, n) ->
                        new Receipt(
                                r.getObject(1, UUID.class),
                                r.getString(2),
                                r.getObject(3, UUID.class),
                                r.getObject(4, UUID.class),
                                r.getString(5),
                                r.getString(6),
                                r.getTimestamp(7).toInstant(),
                                r.getObject(8, UUID.class)),
                actor.id(),
                actor.id(),
                id,
                id,
                size,
                (long) page * size);
    }

    Receipt detail(Actor actor, UUID id) {
        return history(actor, id, 0, 1).stream()
                .findFirst()
                .orElseThrow(() -> new Failure(404, "NOT_FOUND"));
    }
}
