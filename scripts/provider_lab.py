"""Isolated protocol simulator. No member, wallet or ledger access. No network provider."""

from pathlib import Path
import hmac, json, time, secrets, statistics, sys, subprocess
from uuid import uuid4, UUID
import lab

ddl = """
create table intent(id uuid primary key, amount bigint check(amount>0), currency text check(currency in ('USD','EUR')),
 state text default 'PENDING', sequence int default 0);
create table outbox(id uuid primary key references intent, attempts int default 0, owner_id uuid,
 due timestamptz default now(), status text default 'READY');
create table provider(id uuid primary key, reference uuid unique default gen_random_uuid(),amount bigint,currency text,state text, sequence int);
create table statement(reference uuid,amount bigint,currency text);
create table inbox(id uuid primary key, body bytea not null, status text default 'READY',
 attempts int default 0, due timestamptz default now());
create table incident(id uuid,reason text,created timestamptz default now());
create view discrepancy as
select coalesce(i.id,p.id) id,case
when i.id is null then 'MISSING_INTERNAL' when p.id is null then 'MISSING_PROVIDER'
when i.amount<>p.amount then 'AMOUNT' when i.currency<>p.currency then 'CURRENCY'
when p.state='FAILED' then 'FAILURE'
when i.state<>p.state then 'STATE'
when i.state='AUTHORIZED' then 'AWAITING_SETTLEMENT'
when n>1 then 'DUPLICATE'
when i.state='SETTLED' and n=0 then 'MISSING_STATEMENT'
when i.state<>'SETTLED' and n>0 then 'UNEXPECTED_STATEMENT'
when n=1 and paid<>i.amount then 'AMOUNT'
when n=1 and unit<>i.currency then 'CURRENCY' end problem
from intent i full join provider p using(id)
cross join lateral(select count(*) n,max(amount) paid,max(currency) unit from statement s where s.reference=p.reference) t
union all select null,'ORPHAN_STATEMENT' from statement s where not exists(select from provider where reference=s.reference);
"""
keys = {"current": secrets.token_bytes(32), "previous": secrets.token_bytes(32)}


def initiate(c, key, amount, cur):
    if type(amount) != int or not 0 < amount <= 10000000 or cur not in ("USD", "EUR"):
        raise ValueError()
    with c.transaction():
        c.execute(
            "insert into intent(id,amount,currency) values(%s,%s,%s) on conflict do nothing",
            (key, amount, cur),
        )
        if c.execute(
            "select amount,currency from intent where id=%s", (key,)
        ).fetchone() != (amount, cur):
            raise ValueError("conflict")
        c.execute("insert into outbox(id) values(%s) on conflict do nothing", (key,))
    return key


class MockGateway:
    def submit(self, c, key, amount, cur):
        # Provider has its own durable request identity and commit.
        c.execute(
            "insert into provider(id,amount,currency,state,sequence) values(%s,%s,%s,'AUTHORIZED',1) on conflict do nothing",
            (key, amount, cur),
        )
        row = self.query(c, key)
        if row[1:3] != (amount, cur):
            raise ValueError("changed instruction")
        return row

    def query(self, c, key):
        return c.execute(
            "select reference,amount,currency,state,sequence from provider where id=%s",
            (key,),
        ).fetchone()

    def complete(self, c, key, status):
        if status not in ["SETTLED", "FAILED", "CANCELLED"]:
            raise ValueError()
        with c.transaction():
            p = c.execute(
                "update provider set state=%s,sequence=2 where id=%s and state='AUTHORIZED' returning reference,amount,currency",
                (status, key),
            ).fetchone()
            if p and status == "SETTLED":
                c.execute("insert into statement values(%s,%s,%s)", p)
            if not p and self.query(c, key)[3] != status:
                raise ValueError("terminal")
        return self.query(c, key)


gateway = MockGateway()


def lease(c, worker, ms=5000):
    with c.transaction():
        row = c.execute(
            """update outbox set attempts=attempts+1,owner_id=%s,
         due=clock_timestamp()+interval '1 millisecond'*%s*power(2,attempts)
         where id=(select id from outbox where status='READY' and due<=clock_timestamp()
         order by due for update skip locked limit 1) returning id,attempts""",
            (worker, ms),
        ).fetchone()
        if row and row[1] > 3:
            c.execute("update outbox set status='FAILED' where id=%s", (row[0],))
            c.execute("insert into incident values(%s,'RETRY_LIMIT')", (row[0],))
            return None
        return row


def acknowledge(c, worker, key, token):
    return (
        c.execute(
            """update outbox set status='DONE' where id=%s and attempts=%s and owner_id=%s
        and status='READY' and due>clock_timestamp()""",
            (key, token, worker),
        ).rowcount
        == 1
    )


def dispatch(c, fault=None, worker=None):
    worker = worker or uuid4()
    row = lease(c, worker, 100 if fault else 5000)
    if not row:
        return None
    key, n = row
    if fault == "timeout":
        return None
    amount, cur = c.execute(
        "select amount,currency from intent where id=%s", (key,)
    ).fetchone()
    result = gateway.submit(c, key, amount, cur)
    if fault == "stop":
        print("accepted", flush=True)
        time.sleep(60)
    if fault == "lost":
        return None
    if not acknowledge(c, worker, key, n):
        return None
    return key, result


def envelope(key, row, kid="current", offset=0, event=None):
    ref, amount, cur, state, seq = row
    raw = json.dumps(
        dict(
            event=str(event or uuid4()),
            key=str(key),
            reference=str(ref),
            amount=str(amount),
            currency=cur,
            state=state,
            seq=seq,
        ),
        sort_keys=True,
    ).encode()
    stamp = int(time.time()) + offset
    sig = hmac.digest(keys[kid], str(stamp).encode() + b"." + raw, "sha256")
    return kid, stamp, raw, sig


def receive(c, kid, stamp, raw, sig):
    if len(raw) > 4096 or kid not in keys or abs(time.time() - stamp) > 300:
        raise ValueError("invalid delivery")
    expected = hmac.digest(keys[kid], str(stamp).encode() + b"." + raw, "sha256")
    if not hmac.compare_digest(expected, sig):
        raise ValueError("invalid signature")
    obj = json.loads(raw)
    if (
        not isinstance(obj, dict)
        or set(obj)
        != {"event", "key", "reference", "amount", "currency", "state", "seq"}
        or any(type(obj[k]) != str for k in obj if k != "seq")
        or type(obj["seq"]) != int
        or obj["seq"] not in (1, 2)
        or obj["state"] not in ("AUTHORIZED", "SETTLED", "FAILED", "CANCELLED")
        or (obj["state"] == "AUTHORIZED") != (obj["seq"] == 1)
        or obj["currency"] not in ("USD", "EUR")
        or not obj["amount"].isascii()
        or not obj["amount"].isdigit()
        or len(obj["amount"]) > 8
    ):
        raise ValueError("invalid message")
    UUID(obj["key"])
    UUID(obj["reference"])
    event = UUID(obj["event"])
    c.execute(
        "insert into inbox(id,body) values(%s,%s) on conflict do nothing", (event, raw)
    )
    if lab.query(c, "select body from inbox where id=%s", event) != raw:
        raise ValueError("event conflict")
    return event


def process(c):
    with c.transaction():
        row = c.execute(
            """select id,body,attempts from inbox where status='READY' and due<=clock_timestamp()
    order by due for update skip locked limit 1"""
        ).fetchone()
        if not row:
            return None
        event, raw, n = row
        o = json.loads(raw)
        key = UUID(o["key"])
        old = c.execute(
            "select amount,currency,state,sequence from intent where id=%s for update",
            (key,),
        ).fetchone()
        authoritative = gateway.query(c, key)
        status = "FAILED"
        if (
            old
            and authoritative
            and (str(old[0]), old[1], str(authoritative[0]))
            == (o["amount"], o["currency"], o["reference"])
        ):
            if o["seq"] <= old[3]:
                status = "STALE"
            elif o["seq"] > old[3] + 1:
                status = "READY" if n < 2 else "FAILED"
            elif (old[2] == "PENDING" and o["state"] == "AUTHORIZED") or (
                old[2] == "AUTHORIZED"
                and o["state"] == authoritative[3]
                and o["state"] in ["SETTLED", "FAILED", "CANCELLED"]
            ):
                c.execute(
                    "update intent set state=%s,sequence=%s where id=%s",
                    (o["state"], o["seq"], key),
                )
                status = "DONE"
        c.execute(
            "update inbox set attempts=attempts+1,status=%s,due=clock_timestamp()+interval '50 milliseconds'*power(2,attempts) where id=%s",
            (status, event),
        )
        if status == "FAILED":
            c.execute("insert into incident values(%s,'INVALID_OR_GAP')", (event,))
        return status


def reconcile(c):
    return [
        r[0]
        for r in c.execute("select problem from discrepancy where problem is not null")
    ]


def run(c):
    c.execute(ddl)
    k = initiate(c, uuid4(), 1500, "USD")
    initiate(c, k, 1500, "USD")
    try:
        initiate(c, k, 1501, "USD")
    except ValueError:
        pass
    else:
        raise AssertionError()
    # A real child exit between committed provider acceptance and local acknowledgment.
    child = subprocess.Popen(
        [sys.executable, __file__, "child", lab.db], stdout=subprocess.PIPE, text=True
    )
    try:
        assert child.stdout.readline().strip() == "accepted"
    finally:
        child.kill()
        child.wait()
    time.sleep(0.12)
    assert dispatch(c, "lost") is None
    time.sleep(0.23)
    key, auth = dispatch(c)
    assert key == k and lab.query(c, "select count(*) from provider") == 1
    paid = gateway.complete(c, k, "SETTLED")
    assert gateway.complete(c, k, "SETTLED") == paid
    early = envelope(k, paid)
    for bad in [
        (*early[:3], bytes(32)),
        (*early[:2], early[2] + b" ", early[3]),
        envelope(k, paid, offset=-600),
    ]:
        try:
            receive(c, *bad)
        except ValueError:
            pass
        else:
            raise AssertionError()
    results = lab.race(*[lambda d: receive(d, *early) for _ in range(4)])
    assert len(set(results)) == 1 and lab.query(c, "select count(*) from inbox") == 1
    assert process(c) == "READY"
    receive(c, *envelope(k, auth, "previous"))
    time.sleep(0.07)
    for _ in range(5):
        process(c)
        time.sleep(0.06)
    assert reconcile(c) == []
    receive(c, *envelope(k, paid))
    assert process(c) == "STALE"
    assert lab.query(c, "select count(*) from statement") == 1
    for sql, problem in [
        ("delete from statement", "MISSING_STATEMENT"),
        ("insert into statement select * from statement", "DUPLICATE"),
        ("update statement set amount=1", "AMOUNT"),
        ("update statement set currency='EUR'", "CURRENCY"),
        ("delete from provider", "MISSING_PROVIDER"),
        ("delete from outbox;delete from intent", "MISSING_INTERNAL"),
        ("update intent set state='PENDING'", "STATE"),
    ]:
        with c.transaction(force_rollback=True):
            c.execute(sql)
            assert problem in reconcile(c)
    print(
        "PASS child kill, lost response, deduplication, timestamp, signature, retry, statement faults"
    )

    def bench(name, count, fn):
        times = []
        for _ in range(count):
            start = time.perf_counter_ns()
            fn()
            times.append((time.perf_counter_ns() - start) / 1e6)
        times.sort()
        return dict(
            name=name,
            completed=count,
            errors=0,
            seconds=sum(times) / 1000,
            median_ms=statistics.median(times),
            p95_ms=times[94],
            p99_ms=times[98],
        )

    for _ in range(5):
        receive(c, *envelope(k, paid))
        assert process(c) == "STALE"
    report = [bench("statement inspection", 100, lambda: reconcile(c))]
    report.append(
        bench("intent + outbox", 100, lambda: initiate(c, uuid4(), 10, "EUR"))
    )
    payloads = [envelope(*dispatch(c)) for _ in range(100)]
    report.append(bench("verify + inbox", 100, lambda: receive(c, *payloads.pop())))

    def consume():
        assert process(c) == "DONE"

    report.append(bench("consume authorization", 100, consume))
    assert len(reconcile(c)) == 100 and set(reconcile(c)) == {"AWAITING_SETTLEMENT"}
    for status in ("FAILED", "CANCELLED"):
        key = lab.query(c, "select id from provider where state='AUTHORIZED' limit 1")
        receive(c, *envelope(key, gateway.complete(c, key, status)))
        assert process(c) == "DONE"
    assert "FAILURE" in reconcile(c)
    failed = initiate(c, uuid4(), 1, "USD")
    for t in (0.12, 0.23, 0.45):
        dispatch(c, "timeout")
        time.sleep(t)
    dispatch(c)
    assert lab.query(c, "select status from outbox where id=%s", failed) == "FAILED"
    assert lab.query(c, "select count(*) from incident") == 1
    # Deliberately exhaust an out-of-order delivery, then redrive the original verified bytes.
    unacked = gateway.submit(c, failed, 1, "USD")
    settlement = gateway.complete(c, failed, "SETTLED")
    delayed = receive(c, *envelope(failed, settlement))
    for pause in (0.08, 0.15, 0):
        process(c)
        time.sleep(pause)
    assert lab.query(c, "select status from inbox where id=%s", delayed) == "FAILED"
    receive(c, *envelope(failed, unacked))
    assert process(c) == "DONE"
    with c.transaction():
        assert (
            c.execute(
                "update inbox set status='READY',attempts=0,due=now() where id=%s and status='FAILED'",
                (delayed,),
            ).rowcount
            == 1
        )
        c.execute("insert into incident values(%s,'GAP_REVIEWED')", (delayed,))
    assert process(c) == "DONE"
    assert lab.query(c, "select state from intent where id=%s", failed) == "SETTLED"
    print(
        "PASS timeout exhaustion, failure, cancellation, pending statements and controlled gap redrive"
    )
    # Exhaustion and success are fenced by the current row owner and lease.
    stale, new = uuid4(), uuid4()
    pending = initiate(c, uuid4(), 19, "EUR")
    _, old = lease(c, stale, 100)
    time.sleep(0.13)
    assert not acknowledge(c, stale, pending, old)
    _, now = lease(c, new)
    assert now > old and not acknowledge(c, stale, pending, old)
    assert not acknowledge(c, stale, pending, now)
    accepted = gateway.submit(c, pending, 19, "EUR")
    assert gateway.submit(c, pending, 19, "EUR") == accepted
    assert acknowledge(c, new, pending, now)
    for _ in range(100):
        initiate(c, uuid4(), 17, "USD")

    def worker(conn):
        ident = uuid4()
        return [dispatch(conn, worker=ident)[0] for _ in range(25)]

    started = time.perf_counter()
    batches = lab.race(worker, worker, worker, worker)
    elapsed = time.perf_counter() - started
    assert len(set(sum(batches, []))) == 100
    assert (
        lab.query(
            c,
            "select count(distinct owner_id) from outbox join intent using(id) where amount=17 and status='DONE'",
        )
        == 4
    )
    assert lab.query(c, "select count(*) from provider where amount=17") == 100
    for invalid in [
        (uuid4(), paid),
        (k, (paid[0], 1, *paid[2:])),
        (k, (paid[0], paid[1], "EUR", *paid[3:])),
    ]:
        receive(c, *envelope(*invalid))
        assert process(c) == "FAILED"
    assert (
        lab.query(c, "select count(*) from statement where reference=%s", paid[0]) == 1
    )
    print(
        "PASS stale owner, expired lease, wrong token, amount, reference and currency"
    )
    print(
        json.dumps(
            dict(
                clients=4,
                completed=100,
                seconds=elapsed,
                dispatch_per_second=100 / elapsed,
            )
        )
    )
    if "--measure" in sys.argv:
        (lab.root / "docs/evidence/provider-timing.json").write_text(
            json.dumps(report, indent=2) + "\n"
        )


if __name__ == "__main__":
    if sys.argv[1:2] == ["child"]:
        if (
            not sys.argv[2].startswith("lab_")
            or UUID(sys.argv[2][4:]).hex != sys.argv[2][4:]
        ):
            raise ValueError()
        with lab.connect(sys.argv[2]) as c:
            dispatch(c, "stop")
    else:
        try:
            with lab.setup() as c:
                run(c)
        finally:
            with lab.connect("postgres") as owner:
                owner.execute("drop database " + lab.db)
