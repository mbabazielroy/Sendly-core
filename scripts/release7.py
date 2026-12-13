"""Real V9 -> V10 with preexisting review, privileged test fixture only."""

import lab
from recovery6 import history, oracle, backup, rebuild
from lab import uid, query, actor, post, wallet, race, reject


def run(c, roles):
    lab.migrate(c, 1, 9)
    lab.modern = True
    issuer = actor(c, True)
    user = actor(c)
    x = wallet(c, user)
    y = wallet(c, actor(c))
    key = uid()
    original = post(c, issuer, None, x, 80000, key)
    assert original and post(c, user, x, y, 55000) is None
    pending = query(c, "select id from instruction where source=%s", x)
    maker, checker = actor(c, True), actor(c, True)
    lab.b = checker
    blocked = lab.step(c, maker, original, "OPEN")
    before = history(c)
    lab.migrate(c, 10, 10)
    assert before == history(c) and lab.scan(c) == 0
    print("V9 populated to V10 history equal and clean")
    for role, person in zip(roles, [maker, checker]):
        c.execute("insert into policy_operator values(%s,%s)", (role, person))
        c.execute(
            "grant execute on function request_threshold,approve_threshold to " + role
        )

    def authorized(d, index, sql, *args):
        with d.transaction():
            d.execute("set local session authorization " + roles[index])
            return query(d, sql, *args)

    def propose(cur):
        return authorized(
            c,
            0,
            "select request_threshold(%s,100,500,'simulation threshold test')",
            cur,
        )

    def approve(d, ref, index=1):
        return authorized(d, index, "select approve_threshold(%s)", ref)

    with c.transaction(force_rollback=True):
        c.execute("set local role sendly_app")
        reject("42501", lambda: query(c, "select approve_threshold(%s)", uid()))
    ref = propose("EUR")
    reject("P3002", lambda: approve(c, ref, 0))
    c.execute("update member set status='DISABLED' where id=%s", (maker,))
    c.execute("update member set status='ACTIVE' where id=%s", (maker,))
    reject("P3002", lambda: approve(c, ref))
    reject(
        "P3002", lambda: c.execute("update member set revision=0 where id=%s", (maker,))
    )
    assert query(c, "select revision from member where id=%s", maker) == 2
    print(
        "Service denied, self approval denied, revision rewind and stale maker denied"
    )
    ref = propose("EUR")
    competing = propose("EUR")
    dest = wallet(c, user, "EUR")

    def fund(d):
        return post(d, issuer, None, dest, 300, cur="EUR")

    result = race(lambda d: approve(d, ref), lambda d: approve(d, competing), fund)
    assert result[:2].count("P4002") == 1 and 2 in result[:2], result
    version, outcome = c.execute(
        "select policy,outcome from instruction where destination=%s", (dest,)
    ).fetchone()
    assert (version, outcome) in [(1, "ALLOW"), (2, "REVIEW")]
    assert lab.balance(c, dest) == (300 if outcome == "ALLOW" else 0)
    assert fund(c) is None and post(c, issuer, None, dest, 500, cur="EUR") is None
    assert (
        query(
            c,
            "select count(*) from instruction where destination=%s and outcome='REJECT'",
            dest,
        )
        == 1
    )
    assert post(c, issuer, None, y, 300)
    assert query(c, "select count(*) from threshold_decision") == 1
    print("Competing policies vs funding serialized, independent EUR and USD admission")
    assert lab.scan(c) == 0
    oracle(c)
    c.execute((lab.root / "scripts/projection.sql").read_text())
    rebuild(c)
    assert (
        query(
            c,
            "select count(*) from recovery_case where id=%s and state='OPEN'",
            blocked,
        )
        == 1
    )
    backup(c, x, key, issuer)

    def review(action):
        return query(
            c,
            "select review_risk(%s,0,%s,%s,%s,'review evidence')",
            checker,
            uid(),
            pending,
            action,
        )

    review("CLAIM")
    approve(c, propose("USD"))
    reject("P4002", lambda: review("CONSUME"))
    assert query(c, "select reserved from spendable where id=%s", x) == 55000
    review("RELEASE")
    assert lab.balance(c, x) == 80000 and lab.scan(c) == 0
    oracle(c)
    print(
        "Same currency stale approval rejected, hold retained then released, final oracle clean"
    )


if __name__ == "__main__":
    roles = ["op_" + uid().hex for _ in range(2)]
    with lab.connect("postgres") as owner:
        try:
            for role in roles:
                owner.execute("create role " + role + " nologin")
            with lab.setup() as c:
                run(c, roles)
        finally:
            owner.execute("drop database if exists " + lab.db)
            for role in roles:
                owner.execute("drop role if exists " + role)
