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
                        "insert into member(email,password_hash,role,scopes)"
                            + " values(?,?,?,?::text[]) returning id",
                        UUID.class,
                        email,
                        HASH,
                        role,
                        role.equals("ADMIN") ? "{CONTROL,ISSUE,RECOVERY,RISK}" : "{}");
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
        assertThatThrownBy(() -> fund(x, 10_000_000, key)).hasMessage("RISK_REJECTED");
        keyForAllowedFunding();
    }

    void keyForAllowedFunding() {
        UUID key = randomUUID();
        UUID journal = fund(x, 99_999, key);
        assertThat(fund(x, 99_999, key)).isEqualTo(journal);
        assertThatThrownBy(() -> fund(x, 1, key)).hasMessage("KEY_CONFLICT");
        assertThatThrownBy(() -> fund(y, 99_999, key)).hasMessage("KEY_CONFLICT");
        assertThat(
                        count(
                                "posting p join ledger_account l on l.id=p.account_id where"
                                        + " journal_id=? and classification='ASSET' and"
                                        + " signed_minor=99999",
                                journal))
                .isOne();
        assertThat(
                        count(
                                "posting p join ledger_account l on l.id=p.account_id where"
                                        + " journal_id=? and classification='LIABILITY' and"
                                        + " signed_minor=-99999",
                                journal))
                .isOne();
        UUID transfer = send(a, x, y, 321, key);
        assertThat(send(a, x, y, 321, key)).isEqualTo(transfer);
        assertThat(ledger.detail(b, transfer).amountMinor()).isEqualTo("321");
        assertThatThrownBy(() -> ledger.detail(b, journal)).hasMessage("NOT_FOUND");
        assertThat(wallets.get(b, y).balanceMinor()).isEqualTo("321");
        assertThat(balance(x)).isEqualTo(99_999 - 321);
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

    @Autowired Operations ops;
    @Autowired Reconciler scans;

    UUID step(Actor person, UUID id, String action) {
        return ops.step(
                person,
                randomUUID(),
                new Operations.Step(id, action, "OTHER", "Synthetic investigation"));
    }

    UUID approve(Actor checker, UUID id) {
        UUID ref = step(admin, id, "OPEN");
        step(checker, ref, "REVIEW");
        return step(checker, ref, "APPROVE");
    }

    UUID reverse(Actor checker, UUID ref, UUID key) {
        return ops.execute(checker, randomUUID(), ref, key).resolution();
    }

    @Test
    void fundingCompensationIsPermanentAndKeyed() throws Exception {
        Actor checker = member("ADMIN");
        UUID original = fund(x, 125, randomUUID()),
                ref = approve(checker, original),
                key = randomUUID();
        var results = race(4, i -> reverse(checker, ref, key));
        assertThat(new HashSet<>(results)).hasSize(1);
        UUID id = UUID.fromString(results.getFirst());
        assertThat(balance(x)).isZero();
        assertThat(ledger.detail(a, id).original()).isEqualTo(original);
        assertThat(ledger.detail(a, original).reversedBy()).isEqualTo(id);
        assertThatThrownBy(() -> step(admin, id, "OPEN")).hasMessage("INVALID_TRANSITION");
        assertThatThrownBy(() -> step(admin, original, "OPEN")).hasMessage("INVALID_TRANSITION");
        UUID next = approve(checker, fund(x, 25, randomUUID()));
        assertThatThrownBy(() -> reverse(checker, next, key)).hasMessage("KEY_CONFLICT");
        step(admin, ref, "CLOSE");
        assertThat(reverse(checker, ref, key)).isEqualTo(id);
        assertThat(count("accounting_fault")).isZero();
    }

    @Test
    void blockedTransferSurvivesAndCannotExecuteTwice() throws Exception {
        Actor checker = member("ADMIN");
        fund(x, 100, randomUUID());
        UUID id = send(a, x, y, 90, randomUUID()), ref = approve(checker, id);
        send(b, y, x, 50, randomUUID());
        UUID key = randomUUID();
        assertThat(reverse(checker, ref, key)).isNull();
        assertThat(count("recovery_case where id=? and state='BLOCKED'", ref)).isOne();
        assertThat(balance(y)).isEqualTo(40);
        fund(y, 50, randomUUID());
        assertThat(reverse(checker, ref, key)).isNotNull();
        assertThat(balance(x)).isEqualTo(150);
        assertThat(balance(y)).isZero();
        var other = approve(checker, send(a, x, y, 20, randomUUID()));
        var entries = race(4, i -> reverse(checker, other, randomUUID()));
        assertThat(Collections.frequency(entries, "INVALID_TRANSITION")).isEqualTo(3);
        assertThat(balance(y)).isZero();
        assertThat(count("accounting_fault")).isZero();
    }

    @Test
    void decisionsAreIndependentAndCurrent() throws Exception {
        UUID id = fund(x, 50, randomUUID());
        Actor checker = member("ADMIN");
        assertThatThrownBy(() -> step(a, id, "OPEN")).hasMessage("FORBIDDEN");
        assertThatThrownBy(() -> step(admin, randomUUID(), "OPEN"))
                .hasMessage("INVALID_TRANSITION");
        UUID ref = step(admin, id, "OPEN");
        assertThatThrownBy(() -> step(admin, ref, "REVIEW")).hasMessage("FORBIDDEN");
        assertThatThrownBy(() -> step(checker, ref, "APPROVE")).hasMessage("INVALID_TRANSITION");
        step(checker, ref, "REVIEW");
        assertThatThrownBy(() -> step(admin, ref, "APPROVE")).hasMessage("FORBIDDEN");
        var results = race(3, i -> step(checker, ref, "APPROVE"));
        assertThat(Collections.frequency(results, "INVALID_TRANSITION")).isEqualTo(2);
        db.update(
                "update member set status='DISABLED',revision=revision+1 where id=?", checker.id());
        assertThatThrownBy(() -> reverse(checker, ref, randomUUID())).hasMessage("FORBIDDEN");
        assertThat(balance(x)).isEqualTo(50);
    }

    @Test
    void reversalFailureDoesNotConsumeApproval() {
        Actor checker = member("ADMIN");
        var ref = approve(checker, fund(x, 15, randomUUID()));
        UUID key = randomUUID();
        for (String table : List.of("posting", "security_event", "case_event")) {
            db.execute(
                    "create trigger forced_abort before insert on "
                            + table
                            + " for each row execute function reject_change()");
            try {
                assertThatThrownBy(() -> reverse(checker, ref, key))
                        .hasStackTraceContaining("Immutable ledger");
                assertThat(count("journal where recovery=?", ref)).isZero();
                assertThat(
                                count(
                                        "recovery_case where id=? and state='APPROVED' and"
                                                + " execution_key is null",
                                        ref))
                        .isOne();
                assertThat(balance(x)).isEqualTo(15);
            } finally {
                db.execute("drop trigger forced_abort on " + table);
            }
        }
        assertThat(reverse(checker, ref, key)).isNotNull();
    }

    @Test
    void modeAndScanCoordination() {
        var id = fund(x, 50, randomUUID());
        var checker = member("ADMIN");
        var ref = approve(checker, id);
        ops.mode(admin, randomUUID(), new Operations.Control("READ_ONLY", null, "maintenance"));
        try {
            assertThatThrownBy(() -> fund(y, 10, randomUUID())).hasMessage("RESTRICTED");
            assertThatThrownBy(() -> reverse(checker, ref, randomUUID())).hasMessage("RESTRICTED");
            assertThat(ledger.detail(a, id).amountMinor()).isEqualTo("50");
            assertThatThrownBy(
                            () ->
                                    ops.mode(
                                            admin,
                                            randomUUID(),
                                            new Operations.Control("NORMAL", null, "early")))
                    .hasMessage("RESTRICTED");
            var scan = scans.scan(admin);
            assertThat(count("reconciliation_run where id=? and status='CLEAN'", scan)).isOne();
            ops.mode(admin, randomUUID(), new Operations.Control("NORMAL", null, "verified"));
            verifyRestore(checker);
        } finally {
            db.update("update financial_gate set mode='NORMAL'");
        }
    }

    void verifyRestore(Actor checker) {
        var ref =
                db.queryForObject("select id from proposal where maker=?", UUID.class, admin.id());
        Operations.Decision approval = new Operations.Decision(ref, "APPROVE", "verified");
        assertThatThrownBy(() -> ops.decide(admin, randomUUID(), approval)).hasMessage("FORBIDDEN");
        assertThat(count("financial_gate where mode='READ_ONLY'")).isOne();
        ops.decide(checker, randomUUID(), approval);
        assertThat(count("financial_gate where mode='NORMAL'")).isOne();
    }

    @Test
    void reserveAndConsumeOnce() throws Exception {
        Actor checker = member("ADMIN");
        UUID original = fund(x, 75000, randomUUID()), key = randomUUID();
        assertThatThrownBy(() -> send(a, x, y, 60000, key)).hasMessage("RISK_REVIEW");
        assertThatThrownBy(() -> send(a, x, y, 60000, key)).hasMessage("RISK_REVIEW");
        assertThatThrownBy(() -> send(a, x, y, 60001, key)).hasMessage("KEY_CONFLICT");
        assertThat(count("spendable where id=? and reserved=60000 and available=15000", x)).isOne();
        assertThatThrownBy(() -> send(a, x, y, 15001, randomUUID()))
                .hasMessage("INSUFFICIENT_FUNDS");
        assertThat(reverse(checker, approve(checker, original), randomUUID())).isNull();
        var ref =
                db.queryForObject(
                        "select id from instruction where actor=? and client_key=?",
                        UUID.class,
                        a.id(),
                        key);
        ops.review(checker, randomUUID(), new Operations.Decision(ref, "CLAIM", "evidence"));
        var decision = new Operations.Decision(ref, "CONSUME", "verified");
        db.update("update wallet set status='SUSPENDED' where id=?", y);
        assertThatThrownBy(() -> ops.review(checker, randomUUID(), decision))
                .hasMessage("WALLET_UNAVAILABLE");
        db.update("update wallet set status='ACTIVE' where id=?", y);
        var results = race(4, i -> ops.review(checker, randomUUID(), decision).resolution());
        assertThat(new HashSet<>(results)).hasSize(1);
        assertThat(send(a, x, y, 60000, key).toString()).isEqualTo(results.getFirst());
        assertThat(balance(x)).isEqualTo(15000);
        assertThat(balance(y)).isEqualTo(60000);
        assertThat(count("spendable where id=? and reserved=0", x)).isOne();
    }

    @Test
    void recoveryApprovalWithdrawalAndExpiry() {
        Actor checker = member("ADMIN");
        UUID ref = approve(checker, fund(x, 10, randomUUID()));
        step(checker, ref, "WITHDRAW");
        assertThatThrownBy(() -> reverse(checker, ref, randomUUID()))
                .hasMessage("INVALID_TRANSITION");
        step(checker, ref, "REVIEW");
        step(checker, ref, "APPROVE");
        db.update("update recovery_case set approval_until=now() where id=?", ref);
        assertThatThrownBy(() -> reverse(checker, ref, randomUUID()))
                .hasMessage("INVALID_TRANSITION");
        step(admin, ref, "REASSIGN");
        var next = member("ADMIN");
        step(next, ref, "REVIEW");
        step(next, ref, "APPROVE");
        db.update("update member set scopes='{}' where id=?", next.id());
        assertThatThrownBy(() -> reverse(next, ref, randomUUID())).hasMessage("FORBIDDEN");
        assertThat(balance(x)).isEqualTo(10);
    }
}
