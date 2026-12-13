"""PostgreSQL lab. Local isolated cluster only. Requires psycopg[binary] 3.3.10."""

import os, sys, pathlib, psycopg, uuid, time, random, statistics, platform, threading, concurrent.futures as cf, json
from uuid import uuid4 as uid

root = pathlib.Path(__file__).resolve().parents[1]
db = "lab_" + uid().hex


def connect(name=None):
    return psycopg.connect(
        host="127.0.0.1",
        user="sendly",
        password=os.environ["DB_PASSWORD"],
        dbname=name or db,
        autocommit=True,
    )


def query(c, sql, *params):
    return c.execute(sql, params).fetchone()[0]


def setup():
    with connect("postgres") as owner:
        owner.execute("create database " + db)
    return connect()


def migrate(c, lo, hi):
    for p in sorted((root / "backend/src/main/resources/db/migration").glob("V*.sql"),key=lambda f:int(f.name.split("__")[0][1:])):
        if lo <= int(p.name.split("__")[0][1:]) <= hi:
            with c.transaction():
                c.execute(p.read_text())


modern = False


def actor(c, admin=False):
    if modern and admin:
        return query(
            c,
            "insert into member(email,role,password_hash,scopes) values(%s,'ADMIN',%s,'{CONTROL,RISK,ISSUE,RECOVERY}') returning id",
            str(uid()) + "@example.test",
            "$2a$12$" + "x" * 53,
        )
    return query(
        c,
        "insert into member(email,role,password_hash) values(%s,%s,%s) returning id",
        str(uid()) + "@example.test",
        "ADMIN" if admin else "USER",
        "$2a$12$" + "x" * 53,
    )


def wallet(c, a, cur="USD"):
    return query(
        c,
        "insert into wallet(owner_id,currency_code) values(%s,%s) returning id",
        a,
        cur,
    )


def post(c, a, x, y, n, k=None, cur="USD", rev=0):
    return query(
        c,
        "select post_simulation(%s,%s,%s,%s,%s,%s,%s,%s,%s)",
        a,
        rev,
        "TRANSFER" if x else "FUND",
        k or uid(),
        uid(),
        x,
        y,
        cur,
        n,
    )


def balance(c, x):
    return query(c, "select balance from wallet_balance where id=%s", x)


def race(*jobs):
    gate = threading.Barrier(len(jobs))

    def task(fn):
        with connect() as conn:
            gate.wait(timeout=10)
            try:
                return fn(conn)
            except psycopg.Error as e:
                return e.sqlstate

    with cf.ThreadPoolExecutor(len(jobs)) as pool:
        return list(pool.map(task, jobs))


def reject(state, fn):
    try:
        fn()
    except psycopg.Error as e:
        assert e.sqlstate == state, (e.sqlstate, state)
        return
    raise AssertionError("expected " + state)


def phase3(c):
    global a, b, u, v, x, y, original
    a, b, u, v = [actor(c, i < 2) for i in range(4)]
    x, y = wallet(c, u), wallet(c, v)
    k = uid()
    original = post(c, a, None, x, 100, k)
    results = race(lambda d: post(d, a, None, x, 30), lambda d: post(d, u, x, y, 40))
    assert (
        all(isinstance(r, uuid.UUID) for r in results)
        and balance(c, x) == 90
        and balance(c, y) == 40
    )
    results = race(
        lambda d: post(d, a, None, x, 100, k),
        lambda d: d.execute(
            "update wallet set status='SUSPENDED' where id=%s", (x,)
        ).rowcount,
    )
    assert results == [original, 1] and post(c, a, None, x, 100, k) == original
    c.execute("update wallet set status='ACTIVE' where id=%s", (x,))
    with cf.ThreadPoolExecutor(1) as pool:
        with c.transaction():
            c.execute("update member set revision=1 where id=%s", (a,))

            def pending():
                with connect() as worker:
                    reject("P3002", lambda: post(worker, a, None, x, 11))

            f = pool.submit(pending)
            wait_block(c)
        f.result()
    assert balance(c, x) == 90
    reject("P3002", lambda: post(c, a, None, x, 100, k))
    c.execute(
        "grant execute on function post_simulation(uuid,bigint,text,uuid,uuid,uuid,uuid,text,bigint) to sendly_app"
    )
    c.execute("set role sendly_app")
    reject("P3002", lambda: post(c, u, None, x, 10))
    reject("42501", lambda: c.execute("delete from posting where false"))
    # A role is asserted by the trusted application. A valid admin actor is accepted.
    for i in range(3):
        post(c, b, None, y, 10000000)
    c.execute("reset role")
    assert balance(c, y) == 30000040
    print(
        "V4 audit passed: concurrent funding/spend, duplicate vs suspension, stale revision, direct role and 30,000,000 gross issuance"
    )


def run():
    c = setup()
    try:
        migrate(c, 1, 4)
        phase3(c)
        if len(sys.argv) > 1 and sys.argv[1] == "audit":
            return
        phase4(c)
    finally:
        c.close()
        with connect("postgres") as owner:
            owner.execute("drop database " + db)


def step(c, who, ref, op, rev=0):
    return query(
        c,
        "select case_step(%s,%s,%s,%s,%s,'OTHER','synthetic review')",
        who,
        rev,
        uid(),
        ref,
        op,
    )


def execute(c, who, ref, k):
    return query(c, "select execute_recovery(%s,0,%s,%s,%s)", who, uid(), ref, k)


def phase4(c):
    before = c.execute("select * from journal order by id").fetchall()
    global modern, b
    migrate(c, 5, 6)
    snapshot = c.execute("select * from journal order by id").fetchall()
    migrate(c, 7, int(os.getenv("LAB_VERSION","999")))
    assert snapshot == c.execute("select * from journal order by id").fetchall()
    modern = True
    b = actor(c, True)
    assert before == [
        r[: len(before[0])] for r in c.execute("select * from journal order by id")
    ]
    print("preserved", len(before), "journals")
    maker = actor(c, True)
    ref = step(c, maker, original, "OPEN")
    step(c, b, ref, "REVIEW")
    step(c, b, ref, "APPROVE")
    assert execute(c, b, ref, uid()) is None
    print("blocked OK")
    if "benchmark" in sys.argv:
        return benchmark(c)
    if "kill" in sys.argv or "api" in sys.argv:
        return kill_app(c, ref)
    reject("P4002", lambda: step(c, maker, uid(), "OPEN"))
    reject("P3002", lambda: step(c, u, original, "OPEN"))
    target = post(c, b, None, y, 2)
    case = step(c, maker, target, "OPEN")
    other = actor(c, True)
    choices = race(
        lambda d: step(d, b, case, "REVIEW"), lambda d: step(d, other, case, "REVIEW")
    )
    assert choices.count(case) == 1 and choices.count("P4002") == 1, choices
    reviewer = query(c, "select checker from recovery_case where id=%s", case)
    step(c, reviewer, case, "REJECT")
    reject("P4002", lambda: execute(c, reviewer, case, uid()))
    assert query(c, "select count(*) from journal where original=%s", target) == 0
    print(
        "revocation while waiting, invalid references, competing reviewers and terminal rejection passed"
    )
    combinations(c, maker)
    for seed in [42, 780301, 20261213]:
        model(c, maker, seed)
    risk_checks(c, maker)
    signals(c)
    failures(c)
    assert scan(c) == 0
    print("clean after experiments")
    with c.transaction(force_rollback=True):
        c.execute(
            "insert into security_event(request_id,action,target) values(gen_random_uuid(),'FUND',%s)",
            (original,),
        )
        assert scan(c) == 1
        assert query(c, "select mode from financial_gate") == "READ_ONLY"
    assert query(c, "select mode from financial_gate") == "NORMAL"
    print(
        "isolated duplicate audit identified, automatic READ_ONLY, fixture rolled back"
    )


def approved(c, owner, id):
    ref = step(c, owner, id, "OPEN")
    step(c, b, ref, "REVIEW")
    return step(c, b, ref, "APPROVE")


def scan(c):
    r = query(c, "select begin_scan(null,null)")
    return query(c, "select finish_scan(%s,false)", r)


def budget(c, cur, *limits):
    p = query(
        c,
        "select propose(%s,0,%s,'BUDGET','lab',null,%s,%s::bigint[])",
        b,
        uid(),
        cur,
        list(limits),
    )
    return query(
        c,
        "select decide_proposal(%s,0,%s,%s,'APPROVE','independent')",
        actor(c, True),
        uid(),
        p,
    )


def combinations(c, maker):
    w = wallet(c, actor(c), "EUR")
    for i in range(4):
        limits = [99999] * 4
        limits[i] = 10 * (i + 1)
        budget(c, "EUR", *limits)
        if i > 0:
            # Bring lifetime gross for this wallet and issuer to the next boundary.
            post(c, b, None, w, 4, cur="EUR")
        results = race(*[lambda d: post(d, b, None, w, 6, cur="EUR") for n in range(2)])
        assert results.count("P4001") == 1, results
    latest = query(
        c,
        "select id from journal where destination=%s order by posted_at desc limit 1",
        w,
    )
    execute(c, b, approved(c, maker, latest), uid())
    reject("P4001", lambda: post(c, b, None, w, 5, cur="EUR"))
    print(
        "gross, UTC daily, wallet and issuer contention and non-refundable usage passed"
    )
    z = wallet(c, u, "JPY")
    other = wallet(c, v, "JPY")
    case = approved(c, maker, post(c, b, None, z, 20, cur="JPY"))
    res = race(
        lambda d: execute(d, b, case, uid()),
        lambda d: post(d, u, z, other, 20, cur="JPY"),
    )
    assert balance(c, z) == 0 and (balance(c, other) == 20) == (None in res), res
    posted = post(c, b, None, z, 10, cur="JPY")
    case = approved(c, maker, posted)
    res = race(
        lambda d: execute(d, b, case, uid()),
        lambda d: d.execute(
            "update wallet set status='SUSPENDED' where id=%s", (z,)
        ).rowcount,
    )
    assert balance(c, z) == (10 if None in res else 0), res
    who = actor(c, True)
    ref = step(c, who, post(c, b, None, y, 1), "OPEN")
    step(c, b, ref, "REVIEW")
    c.execute(
        "update member set status='DISABLED',revision=revision+1 where id=%s", (who,)
    )
    reject("P3002", lambda: step(c, b, ref, "APPROVE"))
    print("reversal vs spending, suspension, disabled maker passed")
    # Hold the real gate and observe the waiting posting before committing a restriction.
    with cf.ThreadPoolExecutor(1) as pool:
        with c.transaction():
            c.execute(
                "select propose(%s,0,%s,'RESTRICTED','lab',null,null,null)",
                (b, uid()),
            )

            def waiter():
                with connect() as conn:
                    reject("P4003", lambda: post(conn, b, None, y, 1))

            f = pool.submit(waiter)
            wait_block(c)
        f.result()
    assert scan(c) == 0
    proposal = query(
        c, "select propose(%s,0,%s,'NORMAL','restore',null,null,null)", b, uid()
    )
    query(
        c,
        "select decide_proposal(%s,0,%s,%s,'APPROVE','verified')",
        maker,
        uid(),
        proposal,
    )
    print("restriction serialized with posting")


def wait_block(c):
    for _ in range(250):
        if query(
            c,
            "select exists(select from pg_stat_activity where pg_backend_pid()=any(pg_blocking_pids(pid)))",
        ):
            return
        c.execute("select pg_stat_clear_snapshot()")
        time.sleep(0.01)
    raise AssertionError("worker did not block")


def model(c, maker, seed):
    rng = random.Random(seed)
    ids = [actor(c) for _ in range(3)]
    for cur in ["USD", "KWD"]:
        ws = [wallet(c, i, cur) for i in ids]
        expected = [0] * 3
        history = []
        already = query(
            c,
            "select coalesce(sum(amount),0) from journal where category='FUND' and currency=%s",
            cur,
        )
        remaining = 230
        budget(c, cur, int(already) + remaining, 10**12, 10**12, 10**12)
        for n in range(80):
            src, dst = rng.sample(range(3), 2)
            amt = rng.randint(1, 45)
            kind = rng.randrange(3)
            try:
                if kind == 0:
                    f = lambda: post(c, b, None, ws[dst], amt, cur=cur)
                    if amt > remaining:
                        reject("P4001", f)
                    else:
                        history.append((f(), None, dst, amt))
                        expected[dst] += amt
                        remaining -= amt
                elif kind == 1:
                    f = lambda: post(c, ids[src], ws[src], ws[dst], amt, cur=cur)
                    if expected[src] < amt:
                        reject("P3005", f)
                    else:
                        history.append((f(), src, dst, amt))
                        expected[src] -= amt
                        expected[dst] += amt
                elif history:
                    orig, left, right, amt = history.pop(rng.randrange(len(history)))
                    r = execute(c, b, approved(c, maker, orig), uid())
                    if expected[right] < amt:
                        assert r is None
                    else:
                        assert r is not None
                        expected[right] -= amt
                        if left is not None:
                            expected[left] += amt
                assert [balance(c, w) for w in ws] == expected and min(expected) >= 0
                assert query(
                    c,
                    "select sum(amount) from journal where currency=%s and category='FUND'",
                    cur,
                ) in (None, already + 230 - remaining)
            except Exception as err:
                raise AssertionError(
                    (seed, cur, n, kind, src, dst, amt, expected)
                ) from err
        budget(c, cur, *([10**12] * 4))
    assert scan(c) == 0
    print("reference model", seed, "passed")


def risk_checks(c, checker):
    user = actor(c)
    src, dst = wallet(c, user), wallet(c, actor(c))
    assert post(c, actor(c, True), None, src, 80000) is not None

    def review(conn, ref, action):
        return query(
            conn,
            "select review_risk(%s,0,%s,%s,%s,'synthetic evidence')",
            checker,
            uid(),
            ref,
            action,
        )

    def available():
        return c.execute(
            "select balance,reserved,available from spendable where id=%s", (src,)
        ).fetchone()

    def hold(conn):
        return post(conn, user, src, dst, 55000)

    pair = race(hold, hold)
    assert (
        pair.count(None) == 1
        and pair.count("P3005") == 1
        and available() == (80000, 55000, 25000)
    ), pair
    ref = query(c, "select id from instruction where source=%s", src)
    review(c, ref, "CLAIM")
    with c.transaction(force_rollback=True):
        c.execute(
            "insert into risk_policy(review_minor,reject_minor,velocity,lifetime) values(100000,9000000,10,'1 minute')"
        )
        # savepoint keeps the fixture visible until rollback
        try:
            with c.transaction():
                review(c, ref, "CONSUME")
        except psycopg.Error as e:
            assert e.sqlstate == "P4002"
        else:
            raise AssertionError("stale policy")
    c.execute(
        "create trigger fail_review before insert on posting for each row execute function reject_change()"
    )
    try:
        try:
            review(c, ref, "CONSUME")
        except psycopg.Error as err:
            assert "Immutable ledger" in str(err)
        else:
            raise AssertionError("posting fault missed")
    finally:
        c.execute("drop trigger fail_review on posting")
    assert available() == (80000, 55000, 25000)
    assert not query(
        c, "select count(*) from risk_event where decision=%s and action='CONSUME'", ref
    )
    r = race(lambda d: review(d, ref, "CONSUME"), lambda d: review(d, ref, "RELEASE"))
    assert r.count("P4002") == 1 and available() in [
        (25000, 0, 25000),
        (80000, 0, 80000),
    ], r
    assert available()[0] + balance(c, dst) == 80000
    assert query(c, "select count(*) from journal where source=%s", src) == int(
        available()[0] == 25000
    )
    c.execute(
        "insert into risk_policy(review_minor,reject_minor,velocity,lifetime) values(10000,9000000,10,'100 milliseconds')"
    )
    assert post(c, user, src, dst, 10000) is None
    exp = query(c, "select id from instruction where source=%s and amount=10000", src)
    review(c, exp, "CLAIM")
    time.sleep(0.15)
    reject("P4002", lambda: review(c, exp, "CONSUME"))
    assert available()[1] == 0
    c.execute(
        "insert into risk_policy(review_minor,reject_minor,velocity,lifetime) values(100000,9000000,10,'15 minutes')"
    )
    print(
        "competing holds, policy change, posting rollback, consume/release and expiry passed"
    )
    for mode in ["WITHDRAW", "REASSIGN", "REVOKE"]:
        checker = actor(c, True)
        journal = post(c, b, None, dst, 7)
        case = step(c, b, journal, "OPEN")
        step(c, checker, case, "REVIEW")
        step(c, checker, case, "APPROVE")

        def change(d):
            if mode == "REVOKE":
                return d.execute(
                    "update member set scopes='{}' where id=%s", (checker,)
                ).rowcount
            return step(d, b, case, mode)

        before = balance(c, dst)
        outcomes = race(lambda d: execute(d, checker, case, uid()), change)
        n = query(c, "select count(*) from journal where original=%s", journal)
        assert n in [0, 1] and balance(c, dst) == before - 7 * n
        assert (
            isinstance(outcomes[0], uuid.UUID)
            if n
            else outcomes[0] in ["P3002", "P4002"]
        ), outcomes
        if mode != "REVOKE":
            assert outcomes[1] == ("P4002" if n else case), outcomes
    print("recovery execution vs withdrawal, reassignment and scope revocation passed")
    checker = actor(c, True)
    p = query(
        c,
        "select propose(%s,0,%s,'BUDGET','test',null,'USD',ARRAY[1000000000000,100000000000,1000000000,10000000000])",
        b,
        uid(),
    )

    def decide(d, who, action):
        query(
            d, "select decide_proposal(%s,0,%s,%s,%s,'verified')", who, uid(), p, action
        )
        return "done"

    reject("P3002", lambda: decide(c, b, "APPROVE"))
    r = race(
        lambda d: decide(d, b, "WITHDRAW"), lambda d: decide(d, checker, "APPROVE")
    )
    assert sorted(r) == ["P4002", "done"], r
    assert query(c, "select count(*) from proposal_result where proposal_id=%s", p) == 1
    print("policy maker denial and concurrent decision passed")
    # Independent model under a small review threshold. All accepted transfers reserve first.
    c.execute(
        "insert into risk_policy(review_minor,reject_minor,velocity,lifetime) values(1,9000000,10,'15 minutes')"
    )
    rng = random.Random(50071)
    posted = int(available()[0])
    available_before_model = posted
    held = {}
    for index in range(100):
        if held and rng.random() < 0.55:
            ref = rng.choice(list(held))
            amount = held.pop(ref)
            consume = rng.choice([True, False])
            action = "CONSUME" if consume else "RELEASE"
            result = review(c, ref, action)
            assert review(c, ref, action) == result
            if consume:
                posted -= amount
        else:
            amount = rng.randint(1, 4000)
            key = uid()
            attempt = lambda: post(c, user, src, dst, amount, key)
            if posted - sum(held.values()) >= amount:
                assert attempt() is None
                ref = query(
                    c,
                    "select id from instruction where actor=%s and client_key=%s",
                    user,
                    key,
                )
                review(c, ref, "CLAIM")
                held[ref] = amount
            else:
                reject("P3005", attempt)
        assert available() == (
            posted,
            sum(held.values()),
            posted - sum(held.values()),
        ), (50071, index)
        assert balance(c, dst) + posted == before - 7 * n + available_before_model, (
            50071,
            index,
        )
    c.execute(
        "insert into risk_policy(review_minor,reject_minor,velocity,lifetime) values(100000,9000000,10,'15 minutes')"
    )
    print("reservation model 50071 passed 100 steps")


def signals(c):
    issuer, reviewer = actor(c, True), actor(c, True)
    customer = actor(c)
    src = wallet(c, customer)
    dest = wallet(c, actor(c))

    def recorded(who, key):
        return c.execute(
            "select id,outcome,rules from instruction where actor=%s and client_key=%s",
            (who, key),
        ).fetchone()

    def investigate(ref, action):
        return query(
            c,
            "select review_risk(%s,0,%s,%s,%s,'synthetic')",
            reviewer,
            uid(),
            ref,
            action,
        )

    assert post(c, issuer, None, src, 95000)
    # Two ordinary reversals aimed at the same destination give a deterministic R10 feature.
    for _ in range(2):
        j = post(c, issuer, None, dest, 7)
        assert execute(c, b, approved(c, reviewer, j), uid())
    tests = race(*[lambda d: post(d, customer, src, dest, 1) for _ in range(10)])
    assert all(isinstance(r, uuid.UUID) for r in tests)
    assert sorted(
        int(row[0])
        for row in c.execute(
            "select features->>'minute' from instruction where actor=%s", (customer,)
        )
    ) == list(range(10))
    key = uid()
    assert post(c, customer, src, dest, 50000, key) is None
    ref, outcome, rules = recorded(customer, key)
    assert outcome == "REVIEW" and set(rules) == {
        "R04",
        "R05",
        "R06",
        "R08",
        "R09",
        "R10",
    }, rules
    investigate(ref, "CLAIM")
    with c.transaction(force_rollback=True):
        query(
            c,
            "select propose(%s,0,%s,'READ_ONLY','drill',null,null,null)",
            issuer,
            uid(),
        )
        try:
            with c.transaction():
                investigate(ref, "CONSUME")
        except psycopg.Error as e:
            assert e.sqlstate == "P4003"
        else:
            raise AssertionError("restricted consumption")
    c.execute(
        "update member set status='DISABLED',revision=revision+1 where id=%s",
        (customer,),
    )
    reject("P3002", lambda: investigate(ref, "CONSUME"))
    investigate(ref, "FALSE_POSITIVE")
    investigate(ref, "RELEASE")
    assert query(c, "select reserved from spendable where id=%s", src) == 0
    for _ in range(7):
        assert post(c, issuer, None, dest, 1)
    key = uid()
    assert post(c, issuer, None, dest, 100000, key) is None
    ref, outcome, rules = recorded(issuer, key)
    assert outcome == "REVIEW" and {"R02", "R03"}.issubset(rules)
    reject(
        "P3002",
        lambda: query(
            c, "select review_risk(%s,0,%s,%s,'CLAIM','self')", issuer, uid(), ref
        ),
    )
    investigate(ref, "CLAIM")
    assert investigate(ref, "CONSUME") == post(c, issuer, None, dest, 100000, key)
    for _ in range(3):
        key = uid()
        assert post(c, issuer, None, dest, 9000000, key) is None
        assert "R01" in recorded(issuer, key)[2]
    key = uid()
    assert post(c, issuer, None, dest, 1, key) is None
    assert "R07" in recorded(issuer, key)[2]
    print(
        "R01-R10, serialized velocity, scope, revoked participant, false positive and gate regression passed"
    )


def failures(c):
    c.execute("create table deadlock_lab(id int primary key, n int)")
    c.execute("insert into deadlock_lab values (1,0),(2,0)")
    barrier = threading.Barrier(2)

    def lock(conn, i):
        with conn.transaction():
            conn.execute("set local deadlock_timeout='100ms'")
            conn.execute("update deadlock_lab set n=n+1 where id=%s", (i,))
            barrier.wait(timeout=5)
            conn.execute("update deadlock_lab set n=n+1 where id=%s", (3 - i,))
        return "commit"

    results = race(lambda d: lock(d, 1), lambda d: lock(d, 2))
    assert (
        sorted(results) == ["40P01", "commit"]
        and query(c, "select sum(n) from deadlock_lab") == 2
    )
    before = balance(c, y)
    with connect() as d:
        d.execute("begin")
        post(d, b, None, y, 10)
        c.execute("select pg_terminate_backend(%s,3000)", (d.info.backend_pid,))
        try:
            d.execute("commit")
        except psycopg.OperationalError:
            pass
        else:
            raise AssertionError("connection survived")

    def timeout():
        with c.transaction():
            post(c, b, None, y, 10)
            c.execute("set local statement_timeout='50ms'")
            c.execute("select pg_sleep(1)")

    reject("57014", timeout)
    assert balance(c, y) == before
    print("real deadlock 40P01, terminated backend, statement timeout 57014 passed")


def kill_app(c, ref):
    """Terminate only a child JVM connected to this throwaway database."""
    import subprocess, urllib.request as http, urllib.error, http.cookiejar as cookies, socket

    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    for line in (
        (root / "scripts/runtime.sql")
        .read_text()
        .replace(
            "issuance_policy,\n reconciliation_run",
            "issuance_policy, reconciliation_run",
        )
        .splitlines()
    ):
        if line.startswith("GRANT "):
            c.execute(line)
    base = f"http://127.0.0.1:{port}"
    session = http.build_opener(
        http.ProxyHandler({}), http.HTTPCookieProcessor(cookies.CookieJar())
    )

    def get(path):
        with session.open(base + path, timeout=10) as response:
            return json.load(response)

    def submit(path, data):
        headers = {
            "X-CSRF-TOKEN": get("/api/v1/auth/csrf")["token"],
            "Content-Type": "application/json",
            "Idempotency-Key": str(uid()),
        }
        with session.open(
            http.Request(base + "/api/v1/" + path, json.dumps(data).encode(), headers),
            timeout=12,
        ) as response:
            return response.status

    def start(delay):
        env = dict(
            os.environ,
            DB_NAME=db,
            DB_PASSWORD=os.environ["APP_PASSWORD"],
            COOKIE_SECURE="false",
            SENDLY_LEDGER_ENABLED="true",
        )
        env.pop("APP_PASSWORD")
        p = subprocess.Popen(
            [
                "java",
                "-jar",
                str(next((root / "backend/target").glob("core-*.jar"))),
                "--server.address=127.0.0.1",
                "--server.port=" + str(port),
                "--sendly.scan.delay=" + delay,
            ],
            env=env,
            stdout=subprocess.DEVNULL,
        )
        for _ in range(160):
            try:
                if get("/actuator/health")["status"] == "UP":
                    return p
            except OSError:
                pass
            time.sleep(0.15)
        p.kill()
        p.wait()
        raise RuntimeError("JVM startup failed")

    def drain(count):
        for _ in range(250):
            if (
                query(
                    c,
                    "select count(*) from pg_stat_activity where pg_backend_pid()=any(pg_blocking_pids(pid))",
                )
                >= count
            ):
                return
            time.sleep(0.03)
        raise AssertionError("no overlap")

    p = start("PT1H")
    try:
        creds = {"email": str(uid()) + "@example.test", "password": str(uid())}
        assert submit("auth/register", creds) == 202
        c.execute(
            "update member set role='ADMIN',scopes='{ISSUE}' where email=%s",
            (creds["email"],),
        )
        assert submit("auth/login", creds) == 204
        if "api" in sys.argv:
            customer = query(c, "select id from member where email=%s", creds["email"])
            src = wallet(c, customer)
            assert (
                submit(
                    "admin/funding",
                    dict(destination=str(src), currency="USD", amountMinor="90000"),
                )
                == 200
            )
            data = dict(
                source=str(src), destination=str(y), currency="USD", amountMinor="1"
            )

            def transfer():
                assert submit("transfers", data) == 200

            def hold():
                try:
                    submit("transfers", data)
                except urllib.error.HTTPError as e:
                    assert e.code == 409 and json.load(e)["code"] == "RISK_REVIEW"
                else:
                    raise AssertionError("review required")

            def measure(fn):
                for _ in range(10):
                    fn()
                samples = []
                for _ in range(100):
                    start = time.perf_counter_ns()
                    fn()
                    samples.append((time.perf_counter_ns() - start) / 1e6)
                return dict(
                    samples_ms=samples,
                    median=statistics.median(samples),
                    p95=sorted(samples)[94],
                    p99=sorted(samples)[98],
                    seconds=sum(samples) / 1000,
                    errors=0,
                )

            report = {"transfer": measure(transfer)}
            c.execute(
                "insert into risk_policy(review_minor,reject_minor,velocity,lifetime) values(1,9000000,10,'15 minutes')"
            )
            report["hold"] = measure(hold)
            assert c.execute(
                "select balance,reserved,available from spendable where id=%s", (src,)
            ).fetchone() == (89890, 110, 89780)
            assert scan(c) == 0
            (root / "docs/evidence/api-timing.json").write_text(
                json.dumps(report, indent=2) + "\n"
            )
            print("API balance, reservation and reconciliation verified")
            return
        c.execute("""create function hold_write() returns trigger language plpgsql as $$
          begin perform pg_advisory_xact_lock(733102); return new; end $$""")
        c.execute(
            "create trigger wait_post before insert on security_event for each row when (new.action='FUND') execute function hold_write()"
        )
        c.execute(
            "create trigger wait_scan before update on reconciliation_run for each row execute function hold_write()"
        )
        c.execute("select pg_advisory_lock(733102)")
        before = balance(c, y)
        with cf.ThreadPoolExecutor(2) as pool:
            posting = pool.submit(
                submit,
                "admin/funding",
                dict(destination=str(y), currency="USD", amountMinor="500"),
            )
            drain(1)
            checking = pool.submit(submit, "admin/operations/scan", {})
            drain(2)
            try:
                submit("admin/operations/scan", {})
            except urllib.error.HTTPError as e:
                assert e.code == 409
            else:
                raise AssertionError("overlapping scan")
            p.kill()
            p.wait()
            c.execute("select pg_advisory_unlock(733102)")
            assert posting.exception() and checking.exception()
        c.execute("drop trigger wait_post on security_event")
        c.execute("drop trigger wait_scan on reconciliation_run")
        assert (
            balance(c, y) == before
            and query(
                c, "select count(*) from reconciliation_run where status='RUNNING'"
            )
            == 1
        )
        assert query(c, "select count(*) from journal where amount=500") == 0
        p = start("PT1S")
        for _ in range(100):
            if (
                query(c, "select count(*) from reconciliation_run where status='CLEAN'")
                == 1
            ):
                break
            time.sleep(0.15)
        assert (
            query(
                c, "select count(*) from reconciliation_run where status='INTERRUPTED'"
            )
            == 1
        )
        assert (
            query(c, "select count(*) from reconciliation_run where status='CLEAN'")
            == 1
        )
        assert query(c, "select state from recovery_case where id=%s", ref) == "BLOCKED"
        print(
            "two blocked connections, overlap HTTP 409, JVM SIGKILL rollback, orphan INTERRUPTED, scheduled CLEAN and blocked case retained"
        )
    finally:
        if p.poll() is None:
            p.kill()
            p.wait()


def benchmark(c):
    maker = actor(c, True)
    owner = actor(c)
    src = wallet(c, owner, "EUR")
    dest = wallet(c, actor(c), "EUR")
    post(c, b, None, src, 1000000, cur="EUR")
    held = query(c, "select id from instruction where destination=%s", src)
    for action in ("CLAIM", "CONSUME"):
        query(
            c,
            "select review_risk(%s,0,%s,%s,%s,'benchmark')",
            maker,
            uid(),
            held,
            action,
        )

    out=root/"docs"/"evidence"/os.environ.get("RUN","latest")
    out.mkdir(parents=True, exist_ok=True)
    def transfer(conn=c):
        result=post(conn, owner, src, dest, 1, cur="EUR")
        assert result is not None
        return result

    def sample(label, fn, n, workers=1):
        def batch(conn, reps):
            measurements = []
            for _ in range(reps):
                start = time.perf_counter_ns()
                fn(conn)
                measurements.append((time.perf_counter_ns() - start) / 1e6)
            return measurements

        start = time.perf_counter()
        if workers == 1:
            times = batch(c, n)
        else:
            gate = threading.Barrier(workers)

            def thread_job(i):
                with connect() as conn:
                    gate.wait(timeout=10)
                    return batch(conn, n // workers)

            with cf.ThreadPoolExecutor(workers) as pool:
                times = sum(pool.map(thread_job, range(workers)), [])
        sec = time.perf_counter() - start
        assert len(times) == n
        (out/(label+".json")).write_text(json.dumps(times)+"\n")
        times.sort()
        pct = lambda q: round(times[(n * q - 1) // 100], 3) if n >= 100 else None
        return dict(
            label=label,
            samples=n,
            threads=workers,
            seconds=round(sec, 4),
            completed=n,
            errors=0,
            median_ms=round(statistics.median(times), 3),
            p95_ms=pct(95),
            p99_ms=pct(99),
            per_second=round(n / sec, 2),
        )

    records = []
    warm=time.perf_counter()
    for _ in range(12):
        transfer()
        balance(c, src)
    warm=time.perf_counter()-warm
    for target in [100, 500, 2000]:
        size = query(
            c,
            "select count(*) from posting p join ledger_account l on l.id=p.account_id where wallet_id=%s",
            src,
        )
        for _ in range(target - size):
            transfer()
        c.execute("analyze posting")
        plan = c.execute(
            "explain (analyze,buffers) select balance from wallet_balance where id=%s",
            (src,),
        ).fetchall()
        (out / f"risk-plan-{target}.txt").write_text(
            "\n".join(line[0] for line in plan) + "\n"
        )
        records.append(sample("balance-" + str(target), lambda d: balance(d, src), 200))
        records.append(sample("transfer-" + str(target), transfer, 100))
    records.append(sample("concurrent transfers", transfer, 200, 4))
    ready = [approved(c, maker, transfer()) for _ in range(105)]
    for i in range(5):
        execute(c, b, ready.pop(), uid())

    def reverse(conn):
        assert execute(conn, b, ready.pop(), uid()) is not None

    records.append(sample("reverse", reverse, 100))
    assert scan(c) == 0
    records.append(sample("reconcile", lambda d: scan(d), 10))
    assert scan(c) == 0

    for label,sql in [("full","select * from accounting_fault"),("legacy","select * from ledger_fault"),("risk","select * from risk_status where (journal_id is not null)<>(state in ('POSTED','CONSUME'))"),("reserve","select * from spendable where available<0")]:
        for jit in ("on","off"):
            c.execute("set jit="+jit)
            plan=c.execute("explain(analyze,buffers,settings) "+sql).fetchall()
            (out/(label+jit+".txt")).write_text("\n".join(row[0].rstrip() for row in plan)+"\n")
    c.execute("reset jit")
    if os.getenv("PROFILE_RULES"):
        from rules6 import profile
        profile(c,out)
    def assess_reject(conn):
        assert post(conn, b, None, dest, 9000000, cur="EUR") is None

    def reserve(conn):
        assert post(conn, owner, src, dest, 100, cur="EUR") is None

    for _ in range(5):
        assess_reject(c)
    records.append(sample("risk-reject", assess_reject, 100))
    c.execute(
        "insert into risk_policy(review_minor,reject_minor,velocity,lifetime) values(100,9000000,10,'15 minutes')"
    )
    for _ in range(5):
        reserve(c)
    records.append(sample("risk-and-reserve", reserve, 100))
    assert query(c, "select reserved from spendable where id=%s", src) == 10500
    assert scan(c) == 0
    output = dict(
        postgres=query(c, "show server_version"),
        python=platform.python_version(),
        psycopg=psycopg.__version__,
        machine=platform.machine(),
        journals=query(c, "select count(*) from journal"),
        warm_seconds=warm, measurements=records,
    )
    (out / "result.json").write_text(
        json.dumps(output, indent=2) + "\n"
    )
    print(json.dumps(output))


if __name__ == "__main__":
    run()
