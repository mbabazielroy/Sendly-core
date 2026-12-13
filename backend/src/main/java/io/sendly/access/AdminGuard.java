package io.sendly.access;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

final class AdminGuard {
    private AdminGuard() {}

    // Caller owns the transaction. Sort both members before either can be updated.
    static void lock(JdbcTemplate db, Actor actor, UUID target) {
        db.queryForList(
                "select id from member where id in (?,?) order by id for update",
                UUID.class,
                actor.id(),
                target);
        if (!db.queryForObject(
                """
select exists(select from member where id=? and role='ADMIN' and status='ACTIVE' and revision=?)
""",
                Boolean.class,
                actor.id(),
                actor.revision())) throw new Problems.Failure(403, "FORBIDDEN");
    }
}
