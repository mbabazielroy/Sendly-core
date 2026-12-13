package io.sendly.access;

import static io.sendly.access.Problems.Failure;

import io.sendly.ledger.Money;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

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
            UUID requestId,
            UUID original,
            UUID reversedBy) {}

    private final JdbcTemplate db;
    private final FinancialWork work;

    Ledger(JdbcTemplate db, FinancialWork work) {
        this.db = db;
        this.work = work;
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

        UUID result =
                work.post(
                        kind.name(),
                        request,
                        () ->
                                db.queryForObject(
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
                                        amount.minor()));
        if (result == null) {
            String state =
                    db.queryForObject(
                            "select state from risk_status where actor=? and kind=? and"
                                    + " client_key=?",
                            String.class,
                            actor.id(),
                            kind.name(),
                            key);
            throw new Failure(
                    409,
                    switch (state) {
                        case "PENDING", "ASSIGNED" -> "RISK_REVIEW";
                        case "CONSUME" -> "RETRY_SAME_KEY";
                        default -> "RISK_REJECTED";
                    });
        }
        return result;
    }

    List<Receipt> history(Actor actor, UUID id, int page, int size) {
        if (page < 0 || size < 1 || size > 50) throw new Failure(400, "INVALID_PAGE");
        return db.query(
                """
select j.id,category,source,destination,currency,amount,posted_at,request_id,original,reversed_by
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
                                r.getObject(8, UUID.class),
                                r.getObject(9, UUID.class),
                                r.getObject(10, UUID.class)),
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

    List<Map<String, Object>> instructions(Actor actor, UUID before, boolean pending) {
        return db.queryForList(
                """
select id,kind,currency,amount::text,state,expires,journal_id,destination,evaluated
from risk_status where actor=? and (not ? or state in ('PENDING','ASSIGNED'))
and (?::uuid is null or (evaluated,id)<(select evaluated,id from risk_status where id=? and actor=?))
order by evaluated desc,id desc limit 50
""",
                actor.id(),
                pending,
                before,
                before,
                actor.id());
    }
}
