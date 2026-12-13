"""Isolated synthetic two-leg read microbenchmark. Never insert into the ledger."""

import time, json, statistics
import lab as l

out = l.root / "docs/evidence"


def measure(c, n, h):
    with c.transaction():
        c.execute(
            "create temp table legs(j int,cur text,account int,units bigint, primary key(j,account)) on commit drop"
        )
        # Ten thousand minor units of backing per pair. Alternate direction with
        # equal amounts on successive legs. Pair 0 has exactly h postings per wallet.
        c.execute(
            f"""insert into legs
        with series as (select j,case when j<={h} then 0 else 1+(j-{h}-1)%100 end pair,
        case when j<={h} then j else 1+(j-{h}-1)/100 end k from generate_series(1,{n}) j),
        tx as (select j,case when pair%3=0 then 'USD' else 'EUR' end cur,
        case when k=1 then -1 else 2*pair+k%2 end src,2*pair+1-k%2 dst,
        case when k=1 then 10000 else 1+(k/2*17)%97 end amount from series)
        select j,cur,a,u from tx cross join lateral(values(src,amount),(dst,-amount)) p(a,u)"""
        )
        assert l.query(c, "select count(*) from legs") == 2 * n
        assert not l.query(
            c,
            "select exists(select j from legs group by j having sum(units)<>0 or count(*)<>2 or min(cur)<>max(cur) or min(abs(units))<1)",
        )
        assert not l.query(
            c,
            "select exists(select from (select sum(units) over(partition by cur,account order by j) total from legs where account>=0) x where total>0)",
        )
        assert not l.query(
            c, "select exists(select cur from legs group by cur having sum(units)<>0)"
        )
        assert l.query(c, "select count(*) from legs where account=0") == h
        c.execute("create index on legs(account)")
        c.execute(
            "create temp table rollup on commit drop as select account,sum(units) total from legs where account>=0 group by account"
        )
        c.execute("create unique index on rollup(account)")
        c.execute("analyze legs")
        c.execute("analyze rollup")
        expected = l.query(c, "select total from rollup where account=0")
        results = {}
        for method in ["basic", "cover", "projection"]:
            if method == "cover":
                t = time.perf_counter()
                c.execute("create index cover_idx on legs(account) include(units)")
                results["index_seconds"] = time.perf_counter() - t
                results["index_bytes"] = l.query(
                    c, "select pg_relation_size('cover_idx')"
                )
            sql = (
                "select sum(units) from legs where account=0"
                if method != "projection"
                else "select total from rollup where account=0"
            )
            plan = c.execute("explain(analyze,buffers) " + sql).fetchall()
            (out / f"legs-{n}-{h}-{method}.txt").write_text(
                "\n".join(r[0].rstrip() for r in plan) + "\n"
            )
            samples = []
            for _ in range(30):
                t = time.perf_counter()
                assert l.query(c, sql) == expected
                samples.append(round((time.perf_counter() - t) * 1000, 5))
            results[method] = samples
        print(
            n,
            h,
            *[
                round(statistics.median(results[k]), 4)
                for k in ["basic", "cover", "projection"]
            ],
            flush=True,
        )
        return results


if __name__ == "__main__":
    with l.connect("postgres") as c:
        results = {}
        for n, h in [(1000, 100), (10000, 1000), (100000, 10000), (1000000, 100000)]:
            results[str(n)] = measure(c, n, h)
            (out / "scale.json").write_text(json.dumps(results, indent=1) + "\n")
