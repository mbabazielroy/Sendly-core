"""Rehearse a trusted logical backup from a quiescent local development database."""

import hashlib, subprocess, time
from pathlib import Path
import lab
from recovery6 import history, oracle


def rehearse():
    start = time.monotonic()
    path = Path(
        subprocess.check_output(["sh", "scripts/backup7.sh"], text=True).strip()
    )
    elapsed = time.monotonic() - start
    raw = (path / "database.dump").read_bytes()
    if hashlib.sha256(raw).hexdigest() != (path / "SHA256SUMS").read_text().split()[0]:
        raise ValueError("archive checksum changed")
    name = "restore_" + lab.uid().hex
    with lab.connect("postgres") as root:
        root.execute("create database " + name)
        try:
            start = time.monotonic()
            subprocess.run(
                [
                    "docker",
                    "compose",
                    "exec",
                    "-T",
                    "db",
                    "pg_restore",
                    "-U",
                    "sendly",
                    "--exit-on-error",
                    "-1",
                    "-d",
                    name,
                ],
                input=raw,
                check=True,
            )
            duration = time.monotonic() - start
            with lab.connect(name) as copy, lab.connect("sendly") as original:
                assert history(original) == history(copy)
                for table in [
                    "risk_policy",
                    "threshold_request",
                    "threshold_decision",
                    "policy_operator",
                    "proposal",
                    "proposal_result",
                    "ledger_account",
                    "wallet",
                    "member",
                ]:
                    assert (
                        original.execute(
                            "select * from " + table + " order by 1"
                        ).fetchall()
                        == copy.execute(
                            "select * from " + table + " order by 1"
                        ).fetchall()
                    ), table
                oracle(copy)
                assert lab.scan(copy) == 0
                print(
                    "SHA256 checked, history, policies, wallets and identities matched, oracle and scan clean"
                )
                print(
                    "journals",
                    lab.query(copy, "select count(*) from journal"),
                    "bytes",
                    len(raw),
                    "backup with archive check seconds",
                    elapsed,
                    "restore seconds",
                    duration,
                )
        finally:
            root.execute("drop database " + name)


if __name__ == "__main__":
    if not __debug__:
        raise RuntimeError("Enable Python assertions")
    rehearse()
