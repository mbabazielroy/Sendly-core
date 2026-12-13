"""Same snapshot JIT crossover probe, disposable PostgreSQL only."""

import time, json
import lab
from recovery6 import oracle


def profile(c):
    lab.migrate(c, 1, 9)
    lab.modern = True
    issuer = lab.actor(c, True)
    pairs = []
    for _ in range(20):
        actor = lab.actor(c)
        x = lab.wallet(c, actor)
        assert lab.post(c, issuer, None, x, 8000)
        pairs.append((actor, x, lab.wallet(c, lab.actor(c))))
    out = lab.root / "docs/verification7"
    for i in range(9980):
        actor, x, y = pairs[i % 20]
        assert lab.post(c, actor, x, y, 1)
        count = i + 21
        if count not in (2516, 10000):
            continue
        c.execute("analyze")
        times = []
        with c.transaction():
            c.execute("set transaction isolation level repeatable read read only")
            for flag in ["on", "off", "off", "on", "on", "off"]:
                c.execute("set local jit=" + flag)
                t = time.monotonic()
                assert not c.execute("select * from accounting_fault").fetchall()
                times.append([flag, 1000 * (time.monotonic() - t)])
            for flag in ("on", "off"):
                c.execute("set local jit=" + flag)
                plan = c.execute(
                    "explain(analyze,buffers,settings) select * from accounting_fault"
                ).fetchall()
                (out / f"{count}-{flag}.txt").write_text(
                    "\n".join(r[0].rstrip() for r in plan) + "\n"
                )
        assert lab.scan(c) == 0
        oracle(c)
        assert lab.query(c, "select count(*) from journal") == count
        print(count, times, flush=True)
        (out / f"{count}.json").write_text(json.dumps(times, indent=2) + "\n")


if __name__ == "__main__":
    try:
        with lab.setup() as c:
            profile(c)
    finally:
        with lab.connect("postgres") as owner:
            owner.execute("drop database " + lab.db)
