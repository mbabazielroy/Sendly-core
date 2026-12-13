package io.sendly.access;

import static io.sendly.access.Ledger.Operation.*;
import static io.sendly.ledger.Money.Unit.*;

import static org.assertj.core.api.Assertions.*;

import static java.util.UUID.randomUUID;

import io.sendly.ledger.Money;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.IntFunction;

@SpringBootTest
@ActiveProfiles("test")
class LedgerTest {
    @Autowired JdbcTemplate db;
    @Autowired Ledger ledger;
    @Autowired Wallets wallets;
    @Autowired PlatformTransactionManager manager;
    static final String HASH = new BCryptPasswordEncoder(12).encode(randomUUID().toString());
    Actor admin, a, b;
    UUID x, y;

    Actor member(String role) {
        String email = randomUUID() + "@example.test";
        var id =
                db.queryForObject(
                        "insert into member(email,password_hash,role) values(?,?,?) returning id",
                        UUID.class,
                        email,
                        HASH,
                        role);
        return new Actor(id, email, role, 0);
    }

    UUID wallet(Actor actor, String currency) {
        return db.queryForObject(
                "insert into wallet(owner_id,currency_code) values(?,?) returning id",
                UUID.class,
                actor.id(),
                currency);
    }

    @BeforeEach
    void prepare() {
        admin = member("ADMIN");
        a = member("USER");
        b = member("USER");
        x = wallet(a, "USD");
        y = wallet(b, "USD");
    }

    UUID fund(UUID dst, long n, UUID key) {
        return ledger.post(admin, FUND, key, randomUUID(), null, dst, new Money(USD, n));
    }

    UUID send(Actor actor, UUID src, UUID dst, long n, UUID key) {
        return ledger.post(actor, TRANSFER, key, randomUUID(), src, dst, new Money(USD, n));
    }

    long balance(UUID id) {
        return db.queryForObject("select balance from wallet_balance where id=?", Long.class, id);
    }

    int count(String sql, Object... params) {
        return db.queryForObject("select count(*) from " + sql, Integer.class, params);
    }

    @AfterEach
    void reconcile() {
        assertThat(
                        count(
                                """
(select j.id from journal j left join posting p on j.id=p.journal_id
 group by j.id,p.currency having count(p.id)<>2 or sum(signed_minor)<>0) bad
"""))
                .isZero();
        assertThat(count("wallet_balance where balance<0")).isZero();
        assertThat(
                        count(
                                "journal j where not exists(select from security_event e where"
                                    + " e.target=j.id and e.request_id=j.request_id and"
                                    + " e.action=j.category)"))
                .isZero();
    }

    @Test
    void economicsReplayAndOwnership() {
        UUID key = randomUUID();
        UUID journal = fund(x, 10_000_000, key);
        assertThat(fund(x, 10_000_000, key)).isEqualTo(journal);
        assertThatThrownBy(() -> fund(x, 1, key)).hasMessage("KEY_CONFLICT");
        assertThatThrownBy(() -> fund(y, 10_000_000, key)).hasMessage("KEY_CONFLICT");
        assertThat(
                        count(
                                "posting p join ledger_account l on l.id=p.account_id where"
                                    + " journal_id=? and classification='ASSET' and"
                                    + " signed_minor=10000000",
                                journal))
                .isOne();
        assertThat(
                        count(
                                "posting p join ledger_account l on l.id=p.account_id where"
                                    + " journal_id=? and classification='LIABILITY' and"
                                    + " signed_minor=-10000000",
                                journal))
                .isOne();
        UUID transfer = send(a, x, y, 321, key);
        assertThat(send(a, x, y, 321, key)).isEqualTo(transfer);
        assertThat(ledger.detail(b, transfer).amountMinor()).isEqualTo("321");
        assertThatThrownBy(() -> ledger.detail(b, journal)).hasMessage("NOT_FOUND");
        assertThat(wallets.get(b, y).balanceMinor()).isEqualTo("321");
        assertThat(balance(x)).isEqualTo(9999679);
        assertThatThrownBy(() -> send(b, x, y, 1, randomUUID())).hasMessage("WALLET_UNAVAILABLE");
        assertThatThrownBy(() -> send(a, x, randomUUID(), 1, randomUUID()))
                .hasMessage("WALLET_UNAVAILABLE");
        assertThatThrownBy(
                        () -> ledger.post(a, FUND, key, randomUUID(), null, x, new Money(USD, 1)))
                .hasMessage("FORBIDDEN");
        assertThatThrownBy(() -> fund(y, 10000001, randomUUID())).hasMessage("INVALID_OPERATION");
        assertThatThrownBy(() -> send(a, x, wallet(b, "JPY"), 1, randomUUID()))
                .hasMessage("INVALID_OPERATION");
        for (long n : new long[] {-1, 0, 1000000001})
            assertThatThrownBy(() -> send(a, x, y, n, randomUUID()))
                    .hasMessage("INVALID_OPERATION");
        assertThatThrownBy(() -> send(a, x, y, 1000000000, randomUUID()))
                .hasMessage("INSUFFICIENT_FUNDS");
    }

    @Test
    void rejectsUnbalancedCommitAndLaterMutation() {
        UUID id = fund(x, 20, randomUUID());
        assertThatThrownBy(
                        () ->
                                new TransactionTemplate(manager)
                                        .executeWithoutResult(
                                                tx -> {
                                                    UUID bad =
                                                            db.queryForObject(
                                                                    """
insert into journal(actor,category,client_key,request_id,source,destination,currency,amount)
values(?,'TRANSFER',gen_random_uuid(),gen_random_uuid(),?,?,'USD',5) returning id
""",
                                                                    UUID.class,
                                                                    a.id(),
                                                                    x,
                                                                    y);
                                                    db.update(
                                                            """
insert into posting(journal_id,account_id,currency,signed_minor)
select ?,id,'USD',case when wallet_id=? then 5 else -4 end
from ledger_account where wallet_id in (?,?)
""",
                                                            bad,
                                                            x,
                                                            x,
                                                            y);
                                                }))
                .hasStackTraceContaining("Invalid journal");
        assertThat(balance(x)).isEqualTo(20);
        assertThatThrownBy(() -> db.update("delete from posting where journal_id=?", id))
                .hasStackTraceContaining("Immutable ledger");
        assertThatThrownBy(() -> db.update("update journal set amount=1 where id=?", id))
                .hasStackTraceContaining("Immutable ledger");
    }

    @Test
    void rollsBackEveryWriteStage() {
        for (String table : List.of("journal", "posting", "security_event")) {
            db.execute(
                    "create trigger inject_failure before insert on "
                            + table
                            + " for each row execute function reject_change()");
            try {
                assertThatThrownBy(() -> fund(x, 10, randomUUID()))
                        .hasStackTraceContaining("Immutable ledger");
                assertThat(balance(x)).isZero();
                assertThat(count("journal where actor=?", admin.id())).isZero();
                assertThat(count("security_event where actor=?", admin.id())).isZero();
            } finally {
                db.execute("drop trigger inject_failure on " + table);
            }
        }
    }

    List<String> race(int threads, IntFunction<UUID> operation) throws Exception {
        var gate = new CyclicBarrier(threads);
        try (var workers = Executors.newFixedThreadPool(threads)) {
            List<Future<String>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                int n = i;
                futures.add(
                        workers.submit(
                                () -> {
                                    gate.await(10, TimeUnit.SECONDS);
                                    try {
                                        return operation.apply(n).toString();
                                    } catch (Problems.Failure e) {
                                        return e.getMessage();
                                    }
                                }));
            }
            List<String> output = new ArrayList<>();
            for (var f : futures) output.add(f.get(20, TimeUnit.SECONDS));
            return output;
        }
    }

    @Test
    void contendedKeysAndFunds() throws Exception {
        UUID k = randomUUID(), other = randomUUID();
        assertThat(race(6, i -> fund(x, 100, k)).stream().distinct().count()).isOne();
        assertThat(balance(x)).isEqualTo(100);
        assertThat(race(6, i -> send(a, x, y, 10, other)).stream().distinct().count()).isOne();
        assertThat(balance(x)).isEqualTo(90);
        var results = race(8, i -> send(a, x, y, 30, randomUUID()));
        assertThat(Collections.frequency(results, "INSUFFICIENT_FUNDS")).isEqualTo(5);
        assertThat(balance(x)).isZero();
        assertThat(balance(y)).isEqualTo(100);
        assertThat(count("journal where destination in (?,?)", x, y)).isEqualTo(5);
    }

    @Test
    void oppositeDirections() throws Exception {
        fund(x, 100, randomUUID());
        fund(y, 100, randomUUID());
        var results =
                race(
                        8,
                        i ->
                                i % 2 == 0
                                        ? send(a, x, y, 10, randomUUID())
                                        : send(b, y, x, 10, randomUUID()));
        results.forEach(UUID::fromString);
        assertThat(balance(x)).isEqualTo(100);
        assertThat(balance(y)).isEqualTo(100);
        assertThat(count("journal where category='TRANSFER' and destination in (?,?)", x, y))
                .isEqualTo(8);
    }

    @Test
    void suspensionWait() throws Exception {
        changeDuringPosting(false);
    }

    @Test
    void disableWait() throws Exception {
        changeDuringPosting(true);
    }

    void changeDuringPosting(boolean member) throws Exception {
        fund(x, 100, randomUUID());
        try (var worker = Executors.newSingleThreadExecutor()) {
            var result =
                    new TransactionTemplate(manager)
                            .execute(
                                    tx -> {
                                        if (member)
                                            db.update(
                                                    "update member set"
                                                        + " status='DISABLED',revision=revision+1"
                                                        + " where id=?",
                                                    a.id());
                                        else
                                            db.update(
                                                    "update wallet set status='SUSPENDED' where"
                                                        + " id=?",
                                                    y);
                                        Future<String> pending =
                                                worker.submit(
                                                        () -> {
                                                            try {
                                                                return send(
                                                                                a,
                                                                                x,
                                                                                y,
                                                                                20,
                                                                                randomUUID())
                                                                        .toString();
                                                            } catch (Problems.Failure e) {
                                                                return e.getMessage();
                                                            }
                                                        });
                                        long until =
                                                System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
                                        while (System.nanoTime() < until) {
                                            if (db.queryForObject(
                                                    """
select exists(select from pg_stat_activity where pg_backend_pid()=any(pg_blocking_pids(pid))
  and query like '%post_simulation%')
""",
                                                    Boolean.class)) return pending;
                                            db.execute("select pg_stat_clear_snapshot()");
                                        }
                                        throw new AssertionError(
                                                "Posting never waited on status lock");
                                    });
            assertThat(result.get(10, TimeUnit.SECONDS))
                    .isEqualTo(member ? "FORBIDDEN" : "WALLET_UNAVAILABLE");
            assertThat(balance(x)).isEqualTo(100);
            assertThat(balance(y)).isZero();
        }
    }

    @Test
    void randomizedReferenceModel() {
        long seed = Long.getLong("ledger.seed", 780301);
        var gen = new Random(seed);
        long left = 500, right = 500;
        fund(x, left, randomUUID());
        fund(y, right, randomUUID());
        for (int i = 0; i < 80; i++) {
            boolean forward = gen.nextBoolean();
            long n = 1 + gen.nextInt(400);
            try {
                if (forward) send(a, x, y, n, randomUUID());
                else send(b, y, x, n, randomUUID());
                left += forward ? -n : n;
                right += forward ? n : -n;
            } catch (Problems.Failure e) {
                assertThat(e.getMessage()).isEqualTo("INSUFFICIENT_FUNDS");
                assertThat(forward ? left : right).as("seed %s step %s", seed, i).isLessThan(n);
            }
            assertThat(balance(x)).as("seed %s step %s", seed, i).isEqualTo(left).isNotNegative();
            assertThat(balance(y)).isEqualTo(right).isNotNegative();
            assertThat(left + right).isEqualTo(1000);
        }
    }

    @Test
    void retriesOnlyAbortedTransactionsAndStopsAtThree() {
        // Sequence increments survive rollback. Inject PostgreSQL's deadlock SQLSTATE
        // before journal insert and count attempts independently of transaction outcome.
        db.execute("create sequence test_attempt");
        try {
            db.execute(
                    """
                    create function force_retry() returns trigger language plpgsql as $$
                    begin
                      if nextval('test_attempt') <> 3 then
                        raise exception 'Injected abort' using errcode='40P01';
                      end if;
                      return new;
                    end $$
                    """);
            db.execute("grant usage on sequence test_attempt to sendly_poster");
            db.execute(
                    "create trigger simulate_abort before insert on journal for each row execute"
                        + " function force_retry()");
            fund(x, 10, randomUUID());
            assertThat(balance(x)).isEqualTo(10);
            assertThatThrownBy(() -> fund(x, 10, randomUUID())).hasMessage("RETRY_SAME_KEY");
            assertThat(db.queryForObject("select last_value from test_attempt", Long.class))
                    .isEqualTo(6);
            assertThat(balance(x)).isEqualTo(10);
        } finally {
            db.execute("drop trigger if exists simulate_abort on journal");
            db.execute("drop function if exists force_retry()");
            db.execute("drop sequence test_attempt");
        }
    }

    @Test
    void rejectsEmptyJournalExtraLinesAndOverdraftAtCommit() {
        var funded = fund(y, 20, randomUUID());
        assertThatThrownBy(
                        () ->
                                db.update(
                                        """
insert into journal(actor,category,client_key,request_id,destination,currency,amount)
values(?,'FUND',gen_random_uuid(),gen_random_uuid(),?,'USD',1)
""",
                                        admin.id(),
                                        x))
                .hasStackTraceContaining("Invalid journal");
        assertThatThrownBy(
                        () ->
                                db.update(
                                        """
insert into posting(journal_id,account_id,currency,signed_minor)
select ?,id,'USD',1 from ledger_account where wallet_id=?
""",
                                        funded,
                                        x))
                .hasStackTraceContaining("Invalid journal");
        assertThatThrownBy(
                        () ->
                                new TransactionTemplate(manager)
                                        .executeWithoutResult(
                                                tx -> {
                                                    var id =
                                                            db.queryForObject(
                                                                    """
insert into journal(actor,category,client_key,request_id,source,destination,currency,amount)
values(?,'TRANSFER',gen_random_uuid(),gen_random_uuid(),?,?,'USD',1) returning id
""",
                                                                    UUID.class,
                                                                    a.id(),
                                                                    x,
                                                                    y);
                                                    db.update(
                                                            """
insert into posting(journal_id,account_id,currency,signed_minor)
select ?,id,'USD',case when wallet_id=? then 1 else -1 end
from ledger_account where wallet_id in (?,?)
""",
                                                            id,
                                                            x,
                                                            x,
                                                            y);
                                                }))
                .hasStackTraceContaining("Invalid journal");
        assertThat(balance(x)).isZero();
        assertThat(balance(y)).isEqualTo(20);
    }

    @Test
    void databaseRejectsForgedAdministratorAndRevision() {
        Actor forged = new Actor(a.id(), a.email(), "ADMIN", a.revision());
        assertThatThrownBy(
                        () ->
                                ledger.post(
                                        forged,
                                        FUND,
                                        randomUUID(),
                                        randomUUID(),
                                        null,
                                        x,
                                        new Money(USD, 1)))
                .hasMessage("FORBIDDEN");
        db.update("update member set revision=revision+1 where id=?", admin.id());
        assertThatThrownBy(() -> fund(x, 100, randomUUID())).hasMessage("FORBIDDEN");
        assertThat(balance(x)).isZero();
    }
}
