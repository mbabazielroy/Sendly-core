"""Loopback-only ephemeral two-node acceptance test. No production proxy use."""

import http.server, http.client, http.cookiejar, urllib.request as req, urllib.error
import socket, threading, itertools, subprocess, json, time, os
import lab as l
from recovery6 import oracle


class Router(http.server.BaseHTTPRequestHandler):
    routes = itertools.cycle(range(2))

    def log_message(self, *args):
        pass

    def do_GET(self):
        if not self.path.startswith("/api/v1/"):
            return self.send_error(404)
        cookies = self.headers.get("Cookie", "").split("; ")
        route = next((int(k[-1]) for k in cookies if k in ("node=0", "node=1")), None)
        if route is None:
            route = next(self.routes)
        conn = http.client.HTTPConnection("127.0.0.1", ports[route], timeout=12)
        try:
            size = int(self.headers.get("Content-Length", 0))
            if not 0 <= size <= 4096:
                return self.send_error(413)
            conn.request(
                self.command,
                self.path,
                self.rfile.read(size) if size else None,
                {
                    k: v
                    for k, v in self.headers.items()
                    if k.lower()
                    in ("cookie", "idempotency-key", "x-csrf-token", "content-type")
                },
            )
            resp = conn.getresponse()
            data = resp.read()
            self.send_response(resp.status)
            for k, v in resp.getheaders():
                if k.lower() in ("content-type", "set-cookie", "x-request-id"):
                    self.send_header(k, v)
            self.send_header(
                "Set-Cookie", f"node={route}; HttpOnly; SameSite=Strict; Path=/"
            )
            self.end_headers()
            self.wfile.write(data)
        except (OSError, http.client.HTTPException):
            self.send_error(503)
        finally:
            conn.close()

    do_POST = do_GET


def client():
    jar = http.cookiejar.CookieJar()
    session = req.build_opener(req.ProxyHandler({}), req.HTTPCookieProcessor(jar))

    def call(path, data=None, status=200, key=None):
        headers = {}
        if data is not None:
            headers = {
                "X-CSRF-TOKEN": call("auth/csrf")["token"],
                "Content-Type": "application/json",
                "Idempotency-Key": str(key or l.uid()),
            }
        try:
            resp = session.open(
                req.Request(
                    base + path,
                    json.dumps(data).encode() if data is not None else None,
                    headers,
                ),
                timeout=15,
            )
        except urllib.error.HTTPError as error:
            resp = error
        with resp:
            assert resp.status == status, (path, resp.status, status)
            body = resp.read()
            return json.loads(body) if body and status != 503 else None

    return call


def exercise(c):
    l.migrate(c, 1, 10)
    for line in (
        (l.root / "scripts/runtime.sql")
        .read_text()
        .replace(
            "issuance_policy,\n reconciliation_run",
            "issuance_policy, reconciliation_run",
        )
        .splitlines()
    ):
        if line.startswith("GRANT "):
            c.execute(line)
    for i in range(2):
        with socket.socket() as s:
            s.bind(("127.0.0.1", 0))
            port = s.getsockname()[1]
        ports.append(port)
        env = dict(
            os.environ,
            DB_NAME=l.db,
            DB_PASSWORD=os.environ["APP_PASSWORD"],
            COOKIE_SECURE="false",
            SENDLY_LEDGER_ENABLED="true",
        )
        env.pop("APP_PASSWORD")
        processes.append(
            subprocess.Popen(
                [
                    "java",
                    "-Xmx224m",
                    "-jar",
                    str(next((l.root / "backend/target").glob("core-*.jar"))),
                    "--server.address=127.0.0.1",
                    f"--server.port={port}",
                    "--sendly.scan.delay=PT1H",
                    "--spring.datasource.hikari.maximum-pool-size=4",
                ],
                env=env,
                stdout=subprocess.DEVNULL,
            )
        )
    for port in ports:
        for _ in range(200):
            try:
                with req.urlopen(
                    f"http://127.0.0.1:{port}/actuator/health", timeout=2
                ) as response:
                    if json.load(response)["status"] == "UP":
                        break
            except OSError:
                time.sleep(0.2)
        else:
            raise RuntimeError("health")
    a, b = client(), client()
    creds = dict(email=str(l.uid()) + "@example.test", password=str(l.uid()))
    a("auth/register", creds, 202)
    owner = l.query(
        c,
        "update member set role='ADMIN', scopes='{ISSUE}' where email=%s returning id",
        creds["email"],
    )
    x = l.wallet(c, owner)
    y = l.wallet(c, l.actor(c))
    for node in a, b:
        node("auth/login", creds, 204)
    # Optional JFR. Publish counts only. Default recordings may include process metadata.
    if os.getenv("LAB_JFR"):
        subprocess.run(
            [
                "jcmd",
                str(processes[1].pid),
                "JFR.start",
                "name=nodes",
                "settings=default",
                "maxsize=16m",
            ],
            check=True,
            stdout=subprocess.DEVNULL,
        )
    key = l.uid()

    def issue(node):
        barrier.wait(10)
        return node(
            "admin/funding",
            dict(destination=str(x), currency="USD", amountMinor="80000"),
            key=key,
        )

    barrier = threading.Barrier(2)
    with l.cf.ThreadPoolExecutor(2) as pool:
        first, second = pool.map(issue, [a, b])
    assert (
        first == second
        and l.balance(c, x) == 80000
        and l.query(c, "select count(*) from journal") == 1
    )
    print(
        "Two healthy nodes, independent logins, duplicate funding returned same receipt and one journal"
    )
    assert (
        a(
            "transfers",
            dict(
                source=str(x), destination=str(y), currency="USD", amountMinor="55000"
            ),
            409,
        )["code"]
        == "RISK_REVIEW"
    )
    pending = a("instructions")
    assert pending == b("instructions") and len(pending) == 2
    assert a("instructions?pending=true") == pending[:1]
    assert b("instructions?before=" + pending[0]["id"]) == pending[1:]
    assert a("instructions?before=" + str(l.uid())) == []
    a("admin/operations/queue", status=403)
    print("Pending filter, exclusive cursor, unknown cursor and queue scope checked")
    other = l.actor(c)
    other_dest = l.wallet(c, other)
    l.modern = True
    issuer = l.actor(c, True)
    assert l.post(c, issuer, None, other_dest, 3)
    foreign = l.query(c, "select id from instruction where actor=%s", issuer)
    assert b("instructions?before=" + str(foreign)) == []
    # Force reads to occupy all four slots in one pool, then release before
    # the JDBC acquisition timeout. Only the disposable schema is locked.
    with l.cf.ThreadPoolExecutor(6) as pool:
        with c.transaction():
            c.execute("lock table instruction in access exclusive mode")
            requests = [pool.submit(b, "instructions") for _ in range(6)]
            for _ in range(150):
                waiting = l.query(
                    c,
                    "select count(*) from pg_stat_activity where datname=current_database() and pg_backend_pid()=any(pg_blocking_pids(pid))",
                )
                if waiting == 4:
                    break
                time.sleep(0.02)
            assert waiting == 4 and all(not f.done() for f in requests), waiting
        assert all(f.result() == pending for f in requests)
    print(
        "Foreign cursor empty. Four blocked PostgreSQL sessions and six outstanding reads, all recovered."
    )
    processes[0].kill()
    processes[0].wait()
    a("instructions", status=503)
    assert pending == b("instructions")
    fresh = client()
    fresh("instructions", status=503)
    fresh = client()
    fresh("auth/login", creds, 204)
    assert (
        fresh("instructions") == pending
        and l.query(c, "select available from spendable where id=%s", x) == 25000
    )
    c.execute("update member set scopes='{}' where id=%s", (owner,))
    for node in fresh, b:
        node("instructions", status=401)
    assert l.scan(c) == 0
    oracle(c)
    if os.getenv("LAB_JFR"):
        import tempfile, pathlib

        with tempfile.TemporaryDirectory() as directory:
            file = pathlib.Path(directory) / "nodes.jfr"
            subprocess.run(
                [
                    "jcmd",
                    str(processes[1].pid),
                    "JFR.stop",
                    "name=nodes",
                    "filename=" + str(file),
                ],
                check=True,
                stdout=subprocess.DEVNULL,
            )
            summary = subprocess.check_output(["jfr", "summary", str(file)], text=True)
            for line in summary.splitlines():
                if line.strip().startswith(
                    (
                        "jdk.ThreadPark ",
                        "jdk.ExecutionSample ",
                        "jdk.GarbageCollection ",
                        "jdk.JavaMonitorEnter ",
                        "jdk.SocketRead ",
                        "Duration:",
                    )
                ):
                    print(line.rstrip())
    print(
        "Killed node returned 503, survivor and new login recovered hold, scope revocation returned two 401s, scan and oracle clean"
    )


if __name__ == "__main__":
    ports, processes = [], []
    with http.server.ThreadingHTTPServer(
        ("127.0.0.1", 0), Router
    ) as proxy, l.setup() as c:
        base = f"http://127.0.0.1:{proxy.server_port}/api/v1/"
        threading.Thread(target=proxy.serve_forever, daemon=True).start()
        try:
            exercise(c)
        finally:
            proxy.shutdown()
            for p in processes:
                if p.poll() is None:
                    p.terminate()
                p.wait(25)
            c.close()
            with l.connect("postgres") as admin:
                admin.execute("drop database " + l.db)
