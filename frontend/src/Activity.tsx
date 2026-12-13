import { useEffect, useState, type FormEvent } from "react"
import { ArrowDownLeft, ArrowUpRight } from "lucide-react"
import { api, ApiError, type Currency, type Member, type Wallet } from "./api"
import { formatAmount, toMinor } from "./format"

type Command = { source?: string; destination: string; currency: string; amountMinor: string }
type Draft = { body: Command; key: string }
type Receipt = Command & {
  original?: string
  reversedBy?: string
  id: string
  requestId: string
  category: string
  postedAt: string
}
type Props = {
  member: Member
  wallets: Wallet[]
  currencies: Currency[]
  reload: () => Promise<void>
  expire: () => void
}

export function Activity({ member, wallets, currencies, reload, expire }: Props) {
  const slot = "sendly.pending." + member.id
  const [draft, setDraft] = useState<Draft | undefined>(() =>
    JSON.parse(sessionStorage.getItem(slot) ?? "null"),
  )
  const [pending, setPending] = useState(Boolean(draft))
  const [mode, setMode] = useState<"transfer" | "fund">()
  const [rows, setRows] = useState<Receipt[]>()
  const [page, setPage] = useState(0)
  const [refresh, update] = useState(0)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")
  const [success, setSuccess] = useState("")
  const [detail, setDetail] = useState<Receipt>()
  const active = wallets.filter((w) => w.status === "ACTIVE")
  const digits = (code: string) => currencies.find((c) => c.code === code)!.minorDigits
  const amount = (item: Command) =>
    formatAmount(BigInt(item.amountMinor), digits(item.currency)) + " " + item.currency
  useEffect(() => {
    let alive = true
    setRows(undefined)
    api<Receipt[]>("/transactions?page=" + page + "&size=5")
      .then((items) => {
        if (alive) setRows(items)
      })
      .catch((e) => {
        if (!alive) return
        if (e instanceof ApiError && e.status === 401) expire()
        else {
          setRows([])
          setError("Could not load transaction history.")
        }
      })
    return () => {
      alive = false
    }
  }, [page, refresh])

  function begin(next: typeof mode) {
    setMode(next)
    setError("")
    setSuccess("")
    setDetail(undefined)
  }

  function review(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const data = new FormData(event.currentTarget)
    const source = active.find((w) => w.id === data.get("source"))
    const currency = source?.currency ?? String(data.get("currency"))
    try {
      const destination = String(data.get("destination")).trim().toLowerCase()
      if (destination === source?.id) throw Error("Choose another wallet.")
      const amountMinor = toMinor(String(data.get("amount")), digits(currency))
      const limit = source ? 1000000000n : 10000000n
      if (BigInt(amountMinor) > limit)
        throw Error("Maximum " + formatAmount(limit, digits(currency)) + " " + currency)
      setDraft({
        body: { source: source?.id, destination, currency, amountMinor },
        key: crypto.randomUUID(),
      })
      setError("")
    } catch (e) {
      setError((e as Error).message)
    }
  }

  async function confirm(item: Draft) {
    setBusy(true)
    setError("")
    try {
      sessionStorage.setItem(slot, JSON.stringify(item))
      setPending(true)
      const result = await api<Receipt>(
        item.body.source ? "/transfers" : "/admin/funding",
        item.body,
        item.key,
      )
      sessionStorage.removeItem(slot)
      setPending(false)
      setDraft(undefined)
      setMode(undefined)
      setSuccess("Confirmed · " + amount(result))
      setDetail(result)
      setPage(0)
      update((n) => n + 1)
      try {
        await reload()
      } catch {
        setError("Transaction committed. Refresh balances before continuing.")
      }
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) {
        expire()
        return
      }
      if (e instanceof ApiError && e.status < 500) {
        sessionStorage.removeItem(slot)
        setDraft(undefined)
        setPending(false)
        setError(e.message)
        if (e.status === 409) void reload().catch(() => setError("Refresh balances before continuing."))
      } else setError("Outcome uncertain. Check history or retry with this same reference.")
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="activity" aria-label="Transactions">
      <div className="row">
        <button disabled={busy || !!draft || !active.length} onClick={() => begin("transfer")}>
          <ArrowUpRight size={18} />
          Send funds
        </button>
        {member.role === "ADMIN" && (
          <button className="secondary" disabled={busy || !!draft} onClick={() => begin("fund")}>
            Simulate funding
          </button>
        )}
      </div>
      {mode && (
        <article hidden={!!draft}>
          <h2>{mode === "fund" ? "Simulate funding" : "Send funds"}</h2>
          <p>Simulated funds only. Both wallets must use the same currency.</p>
          <form key={mode} onSubmit={review}>
            {mode === "transfer" ? (
              <label>
                From wallet
                <select name="source">
                  {active.map((w) => (
                    <option key={w.id} value={w.id}>
                      {amount({ ...w, destination: w.id, amountMinor: w.availableMinor })}
                    </option>
                  ))}
                </select>
              </label>
            ) : (
              <label>
                Funding currency
                <select name="currency">
                  {currencies.map((c) => (
                    <option key={c.code}>{c.code}</option>
                  ))}
                </select>
              </label>
            )}
            <label>
              Recipient wallet ID
              <input
                required
                name="destination"
                placeholder="Wallet UUID"
                pattern="[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"
              />
            </label>
            <label>
              Amount
              <input inputMode="decimal" required maxLength={24} name="amount" placeholder="0" />
            </label>
            <div className="row">
              <button>Review transaction</button>
              <button className="link" type="button" onClick={() => begin(undefined)}>
                Cancel
              </button>
            </div>
          </form>
        </article>
      )}
      {draft && (
        <article>
          <h2>{draft.body.source ? "Review transfer" : "Review funding"}</h2>
          <p>{amount(draft.body)} · Simulated funds only</p>
          {draft.body.source && (
            <>
              From<code>{draft.body.source}</code>
            </>
          )}
          To<code>{draft.body.destination}</code>
          {pending && (
            <>
              Pending reference<code>{draft.key}</code>
            </>
          )}
          <div className="row">
            <button disabled={busy} onClick={() => confirm(draft)}>
              {busy ? "Submitting…" : pending ? "Retry same request" : "Confirm transaction"}
            </button>
            {!pending && (
              <button className="link" onClick={() => setDraft(undefined)}>
                Back
              </button>
            )}
          </div>
        </article>
      )}
      {error && <p role="alert">{error}</p>}
      {success && <p role="status">{success}</p>}
      {detail && (
        <article>
          <div className="title">
            <h3>Transaction details</h3>
            <button className="link" onClick={() => setDetail(undefined)}>
              Close
            </button>
          </div>
          <strong>{amount(detail)}</strong> ·{" "}
          {detail.original
            ? "Full reversal"
            : detail.category === "FUND"
              ? "Simulated funding"
              : "Transfer"}
          <small>{new Date(detail.postedAt).toLocaleString()}</small>
          Reference<code>{detail.id}</code>
          {detail.original && (
            <>
              Original transaction<code>{detail.original}</code>
            </>
          )}
          {detail.reversedBy && (
            <>
              Reversed by<code>{detail.reversedBy}</code>
            </>
          )}
          From
          <code>{detail.original ? detail.destination : (detail.source ?? "Simulation reserve")}</code>To
          <code>{detail.original ? (detail.source ?? "Simulation reserve") : detail.destination}</code>
        </article>
      )}
      <div className="title">
        <h2 className="sub">Transactions</h2>
        <button
          className="link"
          disabled={busy}
          onClick={() => {
            update((n) => n + 1)
            void reload().catch(() => setError("Refresh failed."))
          }}
        >
          Refresh
        </button>
      </div>
      {!rows ? (
        <p role="status">Loading history…</p>
      ) : !rows.length ? (
        <p>No transactions on this page.</p>
      ) : (
        rows.map((r) => {
          const out = wallets.some((w) => w.id === (r.original ? r.destination : r.source))
          const external = !wallets.some((w) => w.id === r.destination || w.id === r.source)
          return (
            <button
              className="entry"
              key={r.id}
              onClick={async () => {
                try {
                  setDetail(await api<Receipt>("/transactions/" + r.id))
                  setSuccess("")
                } catch {
                  setError("Could not load receipt.")
                }
              }}
            >
              {out ? <ArrowUpRight /> : <ArrowDownLeft />}
              <span>
                {r.original
                  ? "Reversal"
                  : r.reversedBy
                    ? "Reversed"
                    : external
                      ? "Issued"
                      : r.category === "FUND"
                        ? "Funding"
                        : out
                          ? "Sent"
                          : "Received"}
                <small>{new Date(r.postedAt).toLocaleString()}</small>
              </span>
              <strong>
                {external ? "" : out ? "−" : "+"}
                {amount(r)}
              </strong>
            </button>
          )
        })
      )}
      <div className="row">
        {page > 0 && (
          <button className="link" onClick={() => setPage(page - 1)}>
            Newer
          </button>
        )}
        {rows?.length === 5 && (
          <button className="link" onClick={() => setPage(page + 1)}>
            Older
          </button>
        )}
      </div>
    </section>
  )
}
