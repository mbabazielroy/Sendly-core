package io.sendly.access;

import static io.sendly.access.Problems.Failure;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
class Wallets {
    record Wallet(
            UUID id,
            String currency,
            String status,
            String balanceMinor,
            String reservedMinor,
            String availableMinor) {}

    // Existing wallets use the ledger projection. A newly inserted wallet has no postings.
    private static final RowMapper<Wallet> ROW =
            (r, n) ->
                    new Wallet(
                            r.getObject("id", UUID.class),
                            r.getString("currency_code"),
                            r.getString("status"),
                            r.getString("balance"),
                            r.getString("reserved"),
                            r.getString("available"));
    private final JdbcTemplate db;
    private final Audit audit;

    Wallets(JdbcTemplate db, Audit audit) {
        this.db = db;
        this.audit = audit;
    }

    @Transactional
    public Wallet create(Actor owner, String currency) {
        if (!db.queryForObject(
                "select exists(select from currency where code=?)", Boolean.class, currency))
            throw new Failure(400, "UNSUPPORTED_CURRENCY");
        if (db.queryForList(
                        """
select id from member where id=? and revision=? and status='ACTIVE' for share
""",
                        UUID.class,
                        owner.id(),
                        owner.revision())
                .isEmpty()) throw new Failure(401, "AUTH_REQUIRED");
        var wallet =
                db
                        .query(
                                """
insert into wallet(owner_id,currency_code) values (?,?)
on conflict(owner_id,currency_code) do nothing returning *, 0 as balance,0 as reserved,0 as available
""",
                                ROW,
                                owner.id(),
                                currency)
                        .stream()
                        .findFirst()
                        .orElseThrow(() -> new Failure(409, "WALLET_EXISTS"));
        audit.log("WALLET_CREATED", owner.id(), wallet.id());
        return wallet;
    }

    List<Wallet> list(Actor owner, int page, int size) {
        if (page < 0 || size < 1 || size > 50) throw new Failure(400, "INVALID_PAGE");
        return db.query(
                """
                select * from spendable where owner_id=? order by created_at,id limit ? offset ?
                """,
                ROW,
                owner.id(),
                size,
                (long) page * size);
    }

    Wallet get(Actor owner, UUID id) {
        return db
                .query("select * from spendable where owner_id=? and id=?", ROW, owner.id(), id)
                .stream()
                .findFirst()
                .orElseThrow(
                        () -> {
                            audit.log("WALLET_ACCESS_DENIED", owner.id(), id);
                            return new Failure(404, "WALLET_NOT_FOUND");
                        });
    }

    @Transactional
    public void status(Actor actor, UUID id, String status) {
        AdminGuard.lock(db, actor, actor.id());
        if (db.update("update wallet set status=? where id=? and status<>?", status, id, status)
                != 1) throw new Failure(409, "INVALID_TRANSITION");
        audit.log("WALLET_" + status, actor.id(), id);
    }
}
