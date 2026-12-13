import { Review } from "./Risk"
import { useEffect, useState, type FormEvent } from "react"
import { api, ApiError, type Member } from "./api"
import { RefreshCw, ShieldCheck } from "lucide-react"

type Case = {
  id: string
  original: string
  state: string
  maker: string
  checker?: string
  reason: string
  execution_key?: string
  resolution?: string
}
type Policy = {
  currency: string
  version: number
  gross: string
  daily: string
  customer: string
  issuer: string
  used: string
  today: string
}
type Run = {
  id: string
  status: string
  examined: number
  findings: number
  started: string
  duration_ms: number
}
type Report = {
  mode: string
  policies: Policy[]
  cases: Case[]
  runs: Run[]
  events: { id: number; case_id: string; note: string; action: string; actor: string }[]
  findings: {
    id: string
    run_id: string
    problem: string
    severity: string
    journal_id?: string
    account_id?: string
  }[]
  notes: { id: string; finding_id: string; note: string }[]
  activity: { category: string; total: number }[]
  controls: { id: number; action: string; reason: string }[]
}
const path = "/admin/operations"
const state = (s: string) => (
  <span
    className={"state " + (["NORMAL", "EXECUTED", "CLEAN", "CLOSED"].includes(s) ? "" : "SUSPENDED")}
  >
    {s.replaceAll("_", " ")}
  </span>
)
function form(e: FormEvent<HTMLFormElement>) {
  e.preventDefault()
  return Object.fromEntries(new FormData(e.currentTarget))
}
const note = (
  <label>
    Investigation note
    <input name="note" required maxLength={500} placeholder="Synthetic facts only" />
  </label>
)
export function Operations({ member, expire }: { member: Member; expire: () => void }) {
  const [data, setData] = useState<Report>()
  const [tab, setTab] = useState("Cases")
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState("")
  const [error, setError] = useState("")
  async function act(route = "", body?: object, key?: string) {
    setBusy(true)
    setError("")
    setMessage("")
    try {
      if (body) {
        const result = await api<{ state?: string } | undefined>(path + route, body, key)
        setMessage(
          result?.state === "BLOCKED"
            ? "Blocked · no financial effect. Review the case history."
            : result?.state === "EXECUTED"
              ? "Reversal committed."
              : "Operation recorded.",
        )
      }
      setData(await api<Report>(path))
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) expire()
      setError(
        e instanceof ApiError
          ? e.message
          : "No confirmation. Refresh before retrying. Execution reuses its key.",
      )
    } finally {
      setBusy(false)
    }
  }
  useEffect(() => {
    void act()
  }, [])
  function execute(c: Case) {
    const slot = "sendly.reversal." + member.id + "." + c.id
    const key = c.execution_key || sessionStorage.getItem(slot) || crypto.randomUUID()
    sessionStorage.setItem(slot, key)
    void act("/cases/" + c.id + "/execute", {}, key)
  }
  return (
    <div className="ops">
      <div className="title">
        <h1>Operations</h1>
        <button className="link" onClick={() => act()} disabled={busy}>
          <RefreshCw size={16} />
          Refresh
        </button>
      </div>
      <p>Simulated ledger · Administrator workspace</p>
      {data && (
        <>
          <article className="monitor">
            <div className="row">
              <ShieldCheck /> Financial mode {state(data.mode)}
            </div>
            <div className="stats">
              {["FUND", "TRANSFER", "REVERSAL"].map((c, i) => (
                <div key={c}>
                  <small>{["Funding entries", "Transfers", "Reversals"][i]}</small>
                  <strong>{data.activity.find((a) => a.category === c)?.total ?? 0}</strong>
                </div>
              ))}
            </div>
          </article>
          <div className="tools">
            {["Cases", "Risk", "Approvals", "Reconciliation", "Limits & safety"].map((v) => (
              <button
                key={v}
                aria-pressed={tab === v}
                onClick={() => {
                  setTab(v)
                  setMessage("")
                  setError("")
                }}
              >
                {v}
              </button>
            ))}
          </div>
        </>
      )}
      {busy && <p role="status">Working…</p>}
      {error && <p role="alert">{error}</p>}
      {message && <p role="status">{message}</p>}
      {data && (
        <fieldset disabled={busy}>
          {tab === "Risk" && <Review member={member.id} />}
          {tab === "Approvals" && <Review member={member.id} policy />}
          {tab === "Cases" && (
            <>
              <details>
                <summary>Request full reversal</summary>
                <form
                  onSubmit={(e) => {
                    const values = form(e)
                    void act("/cases", { ...values, action: "OPEN" })
                  }}
                >
                  <label>
                    Original transaction ID
                    <input name="reference" required />
                  </label>
                  <label>
                    Reason
                    <select name="reason">
                      {["DUPLICATE", "ISSUANCE_ERROR", "WRONG_RECIPIENT", "OTHER"].map((s) => (
                        <option key={s}>{s}</option>
                      ))}
                    </select>
                  </label>
                  {note}
                  <button>Open case</button>
                </form>
              </details>
              <h2>Recovery queue</h2>
              {!data.cases.length && <p>No recovery cases.</p>}
              {data.cases.map((c) => (
                <article key={c.id}>
                  <div className="row">
                    <strong>{c.reason.replaceAll("_", " ")}</strong>
                    {state(c.state)}
                  </div>
                  <small>Original transaction</small>
                  <code>{c.original}</code>
                  {c.resolution && (
                    <>
                      Compensating transaction<code>{c.resolution}</code>
                    </>
                  )}
                  <details>
                    <summary>Evidence and investigation</summary>Case<code>{c.id}</code>Maker
                    <code>{c.maker}</code>Checker<code>{c.checker || "Unassigned"}</code>
                    {data.events
                      .filter((e) => e.case_id === c.id)
                      .map((e) => (
                        <p key={e.id}>
                          <strong>{e.action}</strong> · {e.note}
                          <code>{e.actor}</code>
                        </p>
                      ))}
                  </details>
                  {!["CLOSED", "REJECTED"].includes(c.state) && (
                    <form
                      onSubmit={(e) => {
                        const fields = form(e)
                        const action = ((e.nativeEvent as SubmitEvent).submitter as HTMLButtonElement)
                          ?.value
                        if (action) void act("/cases", { ...fields, reference: c.id, action })
                      }}
                    >
                      {note}
                      <div className="row">
                        <button value="NOTE" className="secondary">
                          Add note
                        </button>
                        {c.state === "OPEN" && c.maker !== member.id && (
                          <button value="REVIEW">Take review</button>
                        )}
                        {c.state === "UNDER_REVIEW" && c.checker === member.id && (
                          <>
                            <button value="APPROVE">Approve reversal</button>
                            <button value="REJECT" className="secondary">
                              Reject case
                            </button>
                          </>
                        )}
                        {["UNDER_REVIEW", "APPROVED", "BLOCKED"].includes(c.state) && (
                          <>
                            <button value="REASSIGN">Return to queue</button>
                            {[c.checker, c.maker].includes(member.id) && (
                              <button value="WITHDRAW">Withdraw</button>
                            )}
                          </>
                        )}
                        {c.state === "EXECUTED" && <button value="CLOSE">Close case</button>}
                      </div>
                    </form>
                  )}
                  {c.checker === member.id && ["APPROVED", "BLOCKED"].includes(c.state) && (
                    <button
                      className="execute"
                      disabled={data.mode === "READ_ONLY"}
                      onClick={() => execute(c)}
                    >
                      Execute full reversal
                    </button>
                  )}
                </article>
              ))}
            </>
          )}
          {tab === "Reconciliation" && (
            <>
              <button onClick={() => act("/scan", {})}>Run reconciliation</button>
              <h2>Recent checks</h2>
              {!data.runs.length && <p>No checks yet.</p>}
              {data.runs.map((r) => (
                <article key={r.id}>
                  <div className="row">
                    <strong>{new Date(r.started).toLocaleString()}</strong>
                    {state(r.status)}
                  </div>
                  <small>
                    {r.examined ?? "—"} records · {r.findings ?? "—"} findings · {r.duration_ms ?? "—"}{" "}
                    ms
                  </small>
                  {data.findings
                    .filter((f) => f.run_id === r.id)
                    .map((f) => (
                      <div key={f.id}>
                        <strong>
                          {f.severity} · {f.problem}
                        </strong>
                        <code>{f.journal_id || f.account_id}</code>
                        {data.notes
                          .filter((n) => n.finding_id === f.id)
                          .map((n) => (
                            <p key={n.id}>{n.note}</p>
                          ))}
                        <form
                          onSubmit={(e) =>
                            void act("/mode", { ...form(e), mode: "INVESTIGATE", finding: f.id })
                          }
                        >
                          {note}
                          <button>Record finding note</button>
                        </form>
                      </div>
                    ))}
                </article>
              ))}
            </>
          )}
          {tab === "Limits & safety" && (
            <>
              <article>
                <h2>Financial safety</h2>
                <form onSubmit={(e) => void act("/mode", form(e))}>
                  <label>
                    New mode
                    <select name="mode">
                      {["NORMAL", "RESTRICTED", "READ_ONLY"]
                        .filter((s) => s !== data.mode)
                        .map((s) => (
                          <option key={s}>{s}</option>
                        ))}
                    </select>
                  </label>
                  {note}
                  <small>Run a clean check before restoring operations.</small>
                  <button>Request mode change</button>
                </form>
              </article>
              <h2>Gross issuance</h2>
              <p>Minor units · reversals never replenish budgets.</p>
              {data.policies.map((p) => (
                <article key={p.version}>
                  <strong>
                    {p.currency} · version {p.version}
                  </strong>
                  <p>
                    Lifetime {p.used} / {p.gross}
                    <br />
                    UTC day {p.today} / {p.daily}
                  </p>
                  <details>
                    <summary>Review or revise policy</summary>
                    <form onSubmit={(e) => void act("/policy", { ...form(e), currency: p.currency })}>
                      {(["gross", "daily", "customer", "issuer"] as const).map((k, i) => (
                        <label key={k}>
                          {["Lifetime", "Daily", "Per wallet", "Per issuer"][i]}
                          <input name={k} required pattern="[1-9][0-9]{0,17}" defaultValue={p[k]} />
                        </label>
                      ))}
                      {note}
                      <button>Propose policy</button>
                    </form>
                  </details>
                </article>
              ))}
              <details>
                <summary>Control history</summary>
                {data.controls.map((c) => (
                  <p key={c.id}>
                    {c.action} · {c.reason}
                  </p>
                ))}
              </details>
            </>
          )}
        </fieldset>
      )}
    </div>
  )
}
