package io.sendly.access;

import static io.sendly.access.Problems.Failure;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.*;

@Service
class Identity {
    private final JdbcTemplate db;
    private final BCryptPasswordEncoder passwords;
    private final Audit audit;
    private final String dummy;

    Identity(JdbcTemplate db, BCryptPasswordEncoder passwords, Audit audit) {
        this.db = db;
        this.passwords = passwords;
        this.audit = audit;
        this.dummy = passwords.encode(UUID.randomUUID().toString());
    }

    private String hash(String password) {
        if (!StandardCharsets.UTF_8.newEncoder().canEncode(password)
                || password.isBlank()
                || password.codePointCount(0, password.length()) < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new Failure(400, "PASSWORD_POLICY");
        }
        return passwords.encode(password);
    }

    @Transactional
    public void register(String email, String password) {
        var ids =
                db.queryForList(
                        """
                        insert into member(email,password_hash) values (?,?)
                        on conflict(email) do nothing returning id
                        """,
                        UUID.class,
                        email,
                        hash(password));
        if (!ids.isEmpty()) audit.log("REGISTERED", ids.getFirst(), null);
        else audit.log("REGISTRATION_IGNORED", null, null);
    }

    private record Credential(Actor actor, String hash, boolean active) {
        @Override
        public String toString() {
            return "Credential[redacted]";
        }
    }

    Actor authenticate(String email, String password) {
        var match =
                db
                        .query(
                                "select * from member where email=?",
                                (r, n) ->
                                        new Credential(
                                                new Actor(
                                                        r.getObject("id", UUID.class),
                                                        email,
                                                        r.getString("role"),
                                                        r.getLong("revision")),
                                                r.getString("password_hash"),
                                                "ACTIVE".equals(r.getString("status"))),
                                email)
                        .stream()
                        .findFirst();
        boolean valid = matches(password, match.map(Credential::hash).orElse(dummy));
        if (!valid || match.isEmpty() || !match.get().active()) {
            audit.log("LOGIN_FAILED", null, null);
            throw new Failure(401, "INVALID_CREDENTIALS");
        }
        return match.get().actor();
    }

    private boolean matches(String password, String encoded) {
        return StandardCharsets.UTF_8.newEncoder().canEncode(password)
                && password.getBytes(StandardCharsets.UTF_8).length <= 72
                && passwords.matches(password, encoded);
    }

    @Transactional(noRollbackFor = Failure.class)
    public void change(Actor actor, String current, String replacement) {
        String saved =
                db.queryForObject(
                        "select password_hash from member where id=? for update",
                        String.class,
                        actor.id());
        if (!matches(current, saved)) {
            audit.log("PASSWORD_REJECTED", actor.id(), null);
            throw new Failure(403, "INVALID_CREDENTIALS");
        }
        if (current.equals(replacement)) throw new Failure(400, "PASSWORD_REUSE");
        if (db.update(
                        """
                        update member set password_hash=?, revision=revision+1
                        where id=? and revision=? and status='ACTIVE'
                        """,
                        hash(replacement),
                        actor.id(),
                        actor.revision())
                != 1) throw new Failure(409, "STALE_ACCOUNT");
        audit.log("PASSWORD_CHANGED", actor.id(), null);
    }

    @Transactional
    public void status(Actor actor, UUID target, String status) {
        AdminGuard.lock(db,actor,target);
        if (target.equals(actor.id())) throw new Failure(409, "SELF_CHANGE");
        if (db.update(
                        "update member set status=?,revision=revision+1 where id=? and status<>?",
                        status,
                        target,
                        status)
                != 1) throw new Failure(409, "INVALID_TRANSITION");
        audit.log("ACCOUNT_" + status, actor.id(), target);
    }
}
