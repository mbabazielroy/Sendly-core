"""Owner-only disposable V8 -> V9, diagnostic equivalence and backup test."""

import os
import hashlib, subprocess, time, uuid, collections
import lab
from lab import query, uid, actor, wallet, post, scan, balance


def rebuild(c):
    with c.transaction():
        c.execute("lock table posting in share mode")
        c.execute("delete from candidate")
        c.execute(
            "insert into candidate select account_id,sum(signed_minor),count(*) from posting group by account_id"
        )
        assert query(c, "select count(*) from drift") == 0


def oracle(c):
    lines = collections.defaultdict(dict)
    net = collections.Counter()
    for j, a, n, cur, ac in c.execute(
        "select p.journal_id,p.account_id,p.signed_minor,p.currency,a.currency from posting p join ledger_account a on a.id=p.account_id"
    ):
        assert cur == ac and n != 0 and a not in lines[j]
        lines[j][a] = n
        net[a] += n
    assert len(lines) == query(c, "select count(*) from journal")
    for j, o, amount in c.execute("select id,original,amount from journal"):
        assert sorted(lines[j].values()) == [-amount, amount]
        if o:
            assert lines[j] == {a: -n for a, n in lines[o].items()}
    held = collections.Counter()
    for ident, src, amount in c.execute(
        "select id,source,amount from instruction where source is not null and expires>now() and outcome='REVIEW'"
    ):
        if not query(
            c,
            "select count(*) from risk_event where decision=%s and action in ('RELEASE','CONSUME','EXPIRE')",
            ident,
        ):
            held[src] += amount
    for a, w, p, r, v in c.execute(
        "select a.id,w.id,balance,reserved,available from ledger_account a join spendable w on w.id=a.wallet_id"
    ):
        assert -net[a] == p and r == held[w] and p - r == v and v >= 0


def history(c):
    h = hashlib.sha256()
    for tab in [
        "journal",
        "posting",
        "instruction",
        "risk_event",
        "security_event",
        "case_event",
        "recovery_case",
    ]:
        for row in c.execute("select * from " + tab + " order by id"):
            h.update(repr(row).encode())
    return h.hexdigest()


def diagnosis(c, original):
    result = []
    for duplicate in (False, True):
        with c.transaction(force_rollback=True):
            if duplicate:
                c.execute(
                    "insert into security_event(request_id,action,target) values(gen_random_uuid(),'FUND',%s)",
                    (original,),
                )
            run = query(c, "select begin_scan(null,null)")
            assert query(c, "select finish_scan(%s,false)", run) == int(duplicate)
            faults = c.execute(
                "select problem,severity,journal_id,account_id,currency from finding where run_id=%s",
                (run,),
            ).fetchall()
            assert faults == (
                [("AUDIT_LINK", "CRITICAL", original, None, "USD")] if duplicate else []
            )
            result.append(faults)
    return result


def backup(c, x, key, issuer):
    def pg(tool, *args, body=None):
        target = (
            ["docker", "exec", "-i", os.environ["PG_CONTAINER"]]
            if os.getenv("PG_CONTAINER")
            else ["docker", "compose", "exec", "-T", "db"]
        )
        return subprocess.run(
            target + [tool, "-U", "sendly", *args],
            input=body,
            stdout=subprocess.PIPE,
            check=True,
        ).stdout

    stamp = time.perf_counter()
    raw = pg("pg_dump", "-Fc", lab.db)
    saved = time.perf_counter() - stamp
    name = "restore_" + uid().hex
    with lab.connect("postgres") as owner:
        owner.execute("create database " + name)
        try:
            stamp = time.perf_counter()
            pg("pg_restore", "--exit-on-error", "-1", "-d", name, body=raw)
            duration = time.perf_counter() - stamp
            with lab.connect(name) as restored:
                assert history(c) == history(restored)
                rebuild(restored)
                oracle(restored)
                assert scan(restored) == 0
                before = history(restored)
                assert post(restored, issuer, None, x, 80000, key)
                assert history(restored) == before
                assert (
                    query(restored, "select reserved from spendable where id=%s", x)
                    == 55000
                )
                print(
                    "restore matched history, hold, replay, rebuild and clean scan",
                    len(raw),
                    "bytes dump seconds",
                    saved,
                    "restore seconds",
                    duration,
                )
        finally:
            owner.execute("drop database " + name)


def test(c):
    lab.migrate(c, 1, 8)
    lab.modern = True
    issuer = actor(c, True)
    user = actor(c)
    x = wallet(c, user)
    y = wallet(c, actor(c))
    key = uid()
    j = post(c, issuer, None, x, 80000, key)
    assert post(c, user, x, y, 55000) is None
    ref = query(c, "select id from instruction where source=%s", x)
    old = actor(c, True)

    def claim(d, who):
        query(d, "select review_risk(%s,0,%s,%s,'CLAIM','review')", who, uid(), ref)
        return "won"

    claim(c, old)
    c.execute("update member set scopes='{}' where id=%s", (old,))
    first, second = actor(c, True), actor(c, True)
    lab.reject("P4002", lambda: claim(c, first))
    before = history(c)
    diagnostic = diagnosis(c, j)
    lab.migrate(c, 9, 9)
    assert history(c) == before and diagnosis(c, j) == diagnostic
    print(
        "V8/V9 identical history and diagnostic IDs on clean and duplicate-audit fixtures"
    )
    result = lab.race(lambda d: claim(d, first), lambda d: claim(d, second))
    assert sorted(result) == ["P4002", "won"], result
    lab.reject("P3002", lambda: claim(c, old))
    assert query(c, "select count(*) from risk_event where decision=%s", ref) == 2
    print("revoked reviewer replaced once under contention, previous evidence retained")
    c.execute((lab.root / "scripts/projection.sql").read_text())
    rebuild(c)
    with c.transaction(force_rollback=True):
        post(c, user, x, y, 12)
        assert query(c, "select count(*) from drift") == 0
    assert balance(c, x) == 80000 and query(c, "select count(*) from drift") == 0
    post(c, user, x, y, 11)
    lab.b = issuer
    assert lab.execute(
        c, issuer, lab.approved(c, first, post(c, issuer, None, y, 8)), uid()
    )
    oracle(c)
    assert query(c, "select count(*) from drift") == 0
    c.execute("update candidate set total=total+1")
    assert query(c, "select count(*) from drift") > 0
    with lab.connect() as other:
        other.execute("begin")
        rebuild(other)
        assert query(c, "select pg_terminate_backend(%s,3000)", other.info.backend_pid)
        other.close()
    assert query(c, "select count(*) from drift") > 0
    rebuild(c)
    print(
        "projection rollback, reversal, detected drift, terminated rebuild and successful retry"
    )
    assert scan(c) == 0
    backup(c, x, key, issuer)


if __name__ == "__main__":
    try:
        with lab.setup() as db:
            test(db)
    finally:
        with lab.connect("postgres") as owner:
            owner.execute("drop database " + lab.db)
