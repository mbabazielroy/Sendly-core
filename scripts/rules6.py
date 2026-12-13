"""Profile each branch separately on the same pre-risk-batch benchmark fixture."""

import pathlib, re


def profile(c, out):
    migrations = (
        pathlib.Path(__file__).resolve().parents[1]
        / "backend/src/main/resources/db/migration"
    )

    def view(version):
        return (
            next(migrations.glob(version + "__*.sql"))
            .read_text()
            .split("CREATE VIEW accounting_fault AS")[1]
            .split(";")[0]
        )

    prefix, first = view("V6").split("SELECT 'JOURNAL_SHAPE'")
    queries = [
        prefix + q for q in ("SELECT 'JOURNAL_SHAPE'" + first).split("UNION ALL")
    ]
    queries += view("V8").split("UNION ALL")[1:]
    assert len(queries) == 12
    with c.transaction():
        c.execute("set local jit=off")
        for sql in queries:
            label = re.search("SELECT '([A-Z_]+)'", sql)[1]
            plan = c.execute("explain(analyze,buffers,settings) " + sql).fetchall()
            assert not c.execute(sql).fetchall()
            (out / (label + ".txt")).write_text(
                "\n".join(r[0].rstrip() for r in plan) + "\n"
            )
