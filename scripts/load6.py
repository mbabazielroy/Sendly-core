"""Closed-loop V9 burst and recovery probe. Run alone on the disposable cluster."""

import json, time, threading, concurrent.futures as futures
import lab as l
import sys
from recovery6 import oracle


def experiment(c):
    l.migrate(c, 1, 10)
    l.modern = True
    pairs = []
    issuer = l.actor(c, True)
    for _ in range(16):
        owner = l.actor(c)
        x = l.wallet(c, owner)
        y = l.wallet(c, l.actor(c))
        assert l.post(c, issuer, None, x, 9500)
        pairs.append((owner, x, y))
    runs = []
    sustained = "--sustained" in sys.argv
    for clients in ((4, 1) if sustained else (1, 4, 16, 1)):
        reps = 2000 if sustained and clients == 4 else 25
        for hot in (True, False):
            start = threading.Barrier(clients + 1)
            before = [l.balance(c, x) for _, x, _ in pairs]

            def job(i):
                a, x, y = pairs[0 if hot else i]
                times = []
                with l.connect() as worker:
                    start.wait(15)
                    for k in range(reps):
                        t = time.monotonic()
                        if k % 5 == 0:
                            assert l.balance(worker, x) > 0
                        else:
                            assert l.post(worker, a, x, y, 1)
                        times.append(round((time.monotonic() - t) * 1000, 4))
                return times

            with futures.ThreadPoolExecutor(clients) as pool:
                jobs = [pool.submit(job, i) for i in range(clients)]
                start.wait(15)
                t = time.monotonic()
                waits = []
                assert l.scan(c) == 0
                while any(not j.done() for j in jobs):
                    waits.append(
                        l.query(
                            c,
                            "select count(*) from pg_stat_activity where datname=current_database() and wait_event_type='Lock'",
                        )
                    )
                    time.sleep(0.02)
                samples = [j.result() for j in jobs]
                seconds = time.monotonic() - t
            for i, (_, x, y) in enumerate(pairs):
                expected = (reps * 4 // 5) * (
                    clients if hot and i == 0 else int(not hot and i < clients)
                )
                assert l.balance(c, x) == before[i] - expected and l.balance(
                    c, y
                ) == 9500 - l.balance(c, x)
            assert l.scan(c) == 0
            oracle(c)
            print(
                clients,
                hot,
                round(clients * reps / seconds, 1),
                max(waits, default=0),
                flush=True,
            )
            runs.append(
                dict(
                    clients=clients,
                    hot=hot,
                    seconds=seconds,
                    lock_waiters=waits,
                    ms=samples,
                )
            )
    (
        l.root / "docs/verification7" / ("sustained.json" if sustained else "load.json")
    ).write_text(json.dumps(runs, indent=1) + "\n")


if __name__ == "__main__":
    with l.setup() as c:
        try:
            experiment(c)
        finally:
            c.close()
            with l.connect("postgres") as owner:
                owner.execute("drop database " + l.db)
