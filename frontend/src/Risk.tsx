import { useEffect, useState, type FormEvent } from "react"
import { api } from "./api"
type Item = {
  id: string
  kind: string
  state: string
  amount: string
  currency: string
  expires: string
  destination: string
  journal_id?: string
}
type Alert = Item & {
  actor: string
  source?: string
  policy: number
  features: string
  reasons: string
  investigator?: string
}
type Queue = {
  alerts: Alert[]
  events: { id: number; decision: string; action: string; note: string }[]
}
type Proposal = {
  id: string
  maker: string
  desired: string
  currency: string
  bounds: string
  reason: string
  expires: string
}
const names: Record<string, string> = {
  R01: "Hard amount ceiling",
  R02: "Large amount",
  R03: "Funding frequency",
  R04: "Transfer frequency",
  R05: "Recent funding",
  R06: "New account",
  R07: "Repeated declines",
  R08: "Above typical amount",
  R09: "Repeated recipient",
  R10: "Recent reversals",
}
const labels: Record<string, string> = {
  CONSUME: "Approve and post",
  RELEASE: "Decline and release",
  CLAIM: "Take investigation",
  NOTE: "Add evidence",
  FALSE_POSITIVE: "Mark false positive",
  CONFIRMED: "Confirm synthetic scenario",
  APPROVE: "Approve change",
  WITHDRAW: "Withdraw proposal",
}
const root = "/admin/operations/"
export function Review({ member, policy = false }: { member: string; policy?: boolean }) {
  const [queue, setQueue] = useState<Queue>(),
    [changes, setChanges] = useState<Proposal[]>([])
  const [error, setError] = useState(""),
    [busy, setBusy] = useState(false),
    [message, setMessage] = useState("")
  const path = root + (policy ? "proposals" : "queue")
  async function run(body?: object) {
    setBusy(true)
    setError("")
    setMessage("")
    try {
      if (body) {
        await api(path, body)
        setMessage("Decision recorded.")
      }
      if (policy) setChanges(await api(path))
      else setQueue(await api(path))
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }
  useEffect(() => {
    void run()
  }, [path])
  function submit(e: FormEvent<HTMLFormElement>, reference: string) {
    e.preventDefault()
    const action = ((e.nativeEvent as SubmitEvent).submitter as HTMLButtonElement)?.value
    if (action) void run({ reference, action, note: new FormData(e.currentTarget).get("note") })
  }
  const controls = (id: string, actions: string[]) =>
    actions.length > 0 && (
      <form key={id + actions.join()} onSubmit={(e) => submit(e, id)}>
        <label>
          Decision evidence
          <input required maxLength={500} name="note" placeholder="Synthetic evidence only" />
        </label>
        <div className="row">
          {actions.map((a) => (
            <button
              key={a}
              value={a}
              className={["CLAIM", "CONSUME", "APPROVE"].includes(a) ? "" : "secondary"}
            >
              {labels[a]}
            </button>
          ))}
        </div>
      </form>
    )
  return (
    <section className="review">
      <div className="row">
        <h2>{policy ? "Policy approvals" : "Risk investigations"}</h2>
        <button className="link" disabled={busy} onClick={() => void run()}>
          Reload queue
        </button>
      </div>
      <small>
        Simulation only ·{" "}
        {policy
          ? "Independent approval required within 15 minutes."
          : "A signal requires investigation. It does not establish misconduct."}
      </small>
      {busy && <p role="status">Loading decisions…</p>}
      {error && <p role="alert">{error}</p>}
      {message && <p role="status">{message}</p>}
      <fieldset disabled={busy}>
        {policy
          ? changes.map((p) => (
              <article key={p.id}>
                <strong>
                  {p.desired} {p.currency}
                </strong>
                <p>{p.reason}</p>
                {p.bounds && (
                  <p>
                    Gross / daily / customer / issuer in minor units <code>{p.bounds}</code>
                  </p>
                )}
                <small>Expires {new Date(p.expires).toLocaleString()}</small>
                {controls(p.id, [member === p.maker ? "WITHDRAW" : "APPROVE"])}
              </article>
            ))
          : queue?.alerts.map((a) => (
              <article key={a.id}>
                <div className="row">
                  <strong>
                    {a.kind} · {a.amount} {a.currency} minor units
                  </strong>
                  <span className="state">{a.state}</span>
                </div>
                <p>
                  {a.reasons
                    .split(", ")
                    .map((r) => names[r] ?? r)
                    .join(" · ")}
                </p>
                <small>
                  Policy {a.policy} · Deadline {new Date(a.expires).toLocaleString()}
                </small>
                <p>
                  Destination<code>{a.destination}</code>
                </p>
                <details>
                  <summary>Decision evidence and events</summary>
                  <code>{a.id}</code>
                  <code>{a.features}</code>
                  {queue.events
                    .filter((e) => e.decision === a.id)
                    .map((e) => (
                      <p key={e.id}>
                        {e.action} · {e.note}
                      </p>
                    ))}
                </details>
                {controls(
                  a.id,
                  a.investigator === member
                    ? [
                        ...(a.state === "ASSIGNED" ? ["CONSUME", "RELEASE"] : []),
                        "NOTE",
                        "FALSE_POSITIVE",
                        "CONFIRMED",
                      ]
                    : !a.investigator && a.actor !== member
                      ? ["CLAIM"]
                      : [],
                )}
              </article>
            ))}
        {!busy && !error && (policy ? changes.length === 0 : queue?.alerts.length === 0) && (
          <p>Queue is empty.</p>
        )}
      </fieldset>
    </section>
  )
}
export function Instructions() {
  const [items, setItems] = useState<Item[]>(),
    [error, setError] = useState("")
  return (
    <details
      className="instructions"
      onToggle={(e) => {
        if (e.currentTarget.open) {
          setError("")
          setItems(undefined)
          api<Item[]>("/instructions")
            .then(setItems)
            .catch((e) => setError(e.message))
        }
      }}
    >
      <summary>Instruction status and holds</summary>
      {error ? (
        <p role="alert">{error}</p>
      ) : !items ? (
        <p role="status">Loading…</p>
      ) : items.length === 0 ? (
        <p>No instructions.</p>
      ) : (
        items.map((i) => (
          <p key={i.id}>
            <strong>{i.state}</strong> · {i.kind} · {i.amount} {i.currency} minor units{" "}
            <code>{i.journal_id ?? i.id}</code>
            {["PENDING", "ASSIGNED"].includes(i.state) && (
              <small>Review deadline {new Date(i.expires).toLocaleString()}</small>
            )}
          </p>
        ))
      )}
    </details>
  )
}
