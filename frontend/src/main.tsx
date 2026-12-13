import { Instructions } from "./Risk"
import { Operations } from "./Operations"
import { Activity } from "./Activity"
import { useEffect, useRef, useState, type FormEvent } from "react"
import { createRoot } from "react-dom/client"
import {
  ArrowRight,
  ArrowUpRight,
  Check,
  CirclePlus,
  Globe2,
  LockKeyhole,
  LogOut,
  Settings,
  ShieldCheck,
  WalletCards,
  X,
} from "lucide-react"
import { api, ApiError, type Member, type Currency, type Wallet } from "./api"
import { formatAmount } from "./format"
import "./style.css"

const names: Record<string, string> = {
  EUR: "Euro",
  USD: "US dollar",
  JPY: "Japanese yen",
  KWD: "Kuwaiti dinar",
}
const symbols: Record<string, string> = { EUR: "€", USD: "$", JPY: "¥", KWD: "د.ك" }
const logo = (
  <div className="brand">
    <i>
      <ArrowUpRight strokeWidth={3} />
    </i>{" "}
    Sendly <span>Core</span>
  </div>
)
const notice = (
  <span className="badge">
    <ShieldCheck size={16} /> Simulated funds only
  </span>
)

function Password({ current = false, label = "Password" }) {
  return (
    <label>
      {label}
      <input
        required
        name={current ? "currentPassword" : "password"}
        type="password"
        autoComplete={current ? "current-password" : "new-password"}
        minLength={current ? 1 : 12}
        maxLength={72}
      />
      {!current && <small>12 characters minimum, 72 UTF-8 bytes maximum.</small>}
    </label>
  )
}

function App() {
  const [user, setUser] = useState<Member>()
  const [currencies, setCurrencies] = useState<Currency[]>([])
  const [wallets, setWallets] = useState<Wallet[]>([])
  const [register, setRegister] = useState(false)
  const [view, setView] = useState("Wallets")
  const [busy, setBusy] = useState(true)
  const [message, setMessage] = useState("")
  const [error, setError] = useState("")
  const modal = useRef<HTMLDialogElement>(null)
  const available = currencies.filter((c) => !wallets.some((w) => w.currency === c.code))

  function clear() {
    setUser(undefined)
    setWallets([])
    setView("Wallets")
    setRegister(false)
  }

  async function run(task: () => Promise<void>) {
    setError("")
    setMessage("")
    setBusy(true)
    try {
      await task()
    } catch (e) {
      if (e instanceof ApiError && e.status === 401 && user) clear()
      setError(e instanceof ApiError ? e.message : "Connection problem. Refresh and try again.")
    } finally {
      setBusy(false)
    }
  }

  async function load() {
    const member = await api<Member>("/me")
    const [catalog, list] = await Promise.all([
      api<Currency[]>("/currencies"),
      api<Wallet[]>("/wallets"),
    ])
    setCurrencies(catalog)
    setWallets(list)
    setUser(member)
  }

  useEffect(() => {
    void run(async () => {
      try {
        await load()
      } catch (e) {
        if (!(e instanceof ApiError && e.status === 401)) throw e
      }
    })
  }, [])

  function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const data = Object.fromEntries(new FormData(e.currentTarget))
    void run(async () => {
      if (user) {
        await api("/me/password", { currentPassword: data.currentPassword, newPassword: data.password })
        clear()
        setMessage("Password changed. Sign in again.")
      } else if (register) {
        await api("/auth/register", data)
        setRegister(false)
        setMessage("Registration received. Sign in to continue.")
      } else {
        await api("/auth/login", { email: data.email, password: data.currentPassword })
        await load()
      }
    })
  }

  const feedback = (
    <>
      {error && <p role="alert">{error}</p>}
      {message && <p role="status">{message}</p>}
      {busy && <p role="status">Working…</p>}
    </>
  )

  if (!user)
    return (
      <main className="gate">
        <aside>
          {logo}
          <div>
            <small>WALLET SIMULATOR</small>
            <h1>
              Four currencies.
              <br />
              One workspace.
            </h1>
            <div className="art" aria-hidden="true">
              <Globe2 />
              {Object.values(symbols).map((s) => (
                <b key={s}>{s}</b>
              ))}
            </div>
          </div>
          {notice}
        </aside>
        <section>
          <div className="auth">
            <div className="mobile">
              {logo}
              {notice}
            </div>
            <h2>{register ? "Create your account" : "Welcome back"}</h2>
            <p>
              {register ? "Use a test email and a unique password." : "Sign in to manage your wallets."}
            </p>
            <form key={String(register)} onSubmit={submit}>
              <label>
                Email address
                <input required type="email" name="email" autoComplete="email" maxLength={254} />
              </label>
              <Password current={!register} />
              {feedback}
              <button disabled={busy}>
                {register ? "Create account" : "Sign in"} <ArrowRight size={18} />
              </button>
            </form>
            <p>
              {register ? "Already registered?" : "New to Sendly?"}{" "}
              <button
                className="link"
                disabled={busy}
                onClick={() => {
                  setRegister(!register)
                  setError("")
                  setMessage("")
                }}
              >
                {register ? "Sign in" : "Create account"}
              </button>
            </p>
          </div>
        </section>
      </main>
    )

  return (
    <div className="shell">
      <header>
        {logo}
        {notice}
        <button
          className="logout"
          disabled={busy}
          onClick={() =>
            run(async () => {
              await api("/auth/logout", {})
              clear()
              setMessage("Signed out.")
            })
          }
        >
          <LogOut size={17} /> Sign out
        </button>
      </header>
      <div className="layout">
        <nav aria-label="Workspace">
          <small>WORKSPACE</small>
          {["Wallets", ...(user.role === "ADMIN" ? ["Operations"] : []), "Account settings"].map(
            (tab) => (
              <button
                key={String(tab)}
                aria-current={view === tab ? "page" : undefined}
                disabled={busy}
                onClick={() => {
                  setView(tab)
                  if (tab === "Wallets") void run(load)
                  setError("")
                  setMessage("")
                }}
              >
                {tab === "Operations" ? (
                  <ShieldCheck size={19} />
                ) : tab === "Account settings" ? (
                  <Settings size={19} />
                ) : (
                  <WalletCards size={19} />
                )}
                {tab}
              </button>
            ),
          )}
        </nav>
        <main>
          {view === "Operations" && user.role === "ADMIN" ? (
            <Operations member={user} expire={clear} />
          ) : view === "Account settings" ? (
            <>
              <h1>Account settings</h1>
              <article className="account">
                <h2>{user.email}</h2>
                <small>Account ID</small>
                <code>{user.id}</code>
                <h3>
                  <LockKeyhole size={18} /> Change password
                </h3>
                <form onSubmit={submit}>
                  <Password current label="Current password" />
                  <Password label="New password" />
                  {feedback}
                  <button disabled={busy}>Change password and sign out</button>
                </form>
              </article>
            </>
          ) : (
            <>
              <div className="title">
                <h1>Wallets</h1>
                {available.length > 0 && (
                  <button
                    disabled={busy}
                    onClick={() => {
                      setMessage("")
                      setError("")
                      modal.current?.showModal()
                    }}
                  >
                    <CirclePlus size={18} /> Create wallet
                  </button>
                )}
              </div>
              <p>Manage your simulated balances by currency.</p>
              {feedback}
              {!wallets.length && (
                <article className="empty">
                  <WalletCards size={42} />
                  <h2>No wallets yet</h2>
                  <p>Create your first wallet with a zero balance.</p>
                </article>
              )}
              <div className="grid">
                {wallets.map((w) => (
                  <article key={w.id}>
                    <div className="row">
                      <i className={w.currency}>{symbols[w.currency]}</i>
                      <div>
                        <strong>{w.currency}</strong>
                        <small>{names[w.currency]}</small>
                      </div>
                      <span className={"state " + w.status}>
                        {w.status === "ACTIVE" ? "Active" : "Suspended"}
                      </span>
                    </div>
                    <div className="amount">
                      {formatAmount(
                        BigInt(w.balanceMinor),
                        currencies.find((c) => c.code === w.currency)!.minorDigits,
                      )}{" "}
                      <small>{w.currency}</small>
                    </div>
                    <small>Posted balance · simulated</small>
                    <p className="availability">
                      Available{" "}
                      <strong>
                        {formatAmount(
                          BigInt(w.availableMinor),
                          currencies.find((c) => c.code === w.currency)!.minorDigits,
                        )}
                      </strong>{" "}
                      · Held{" "}
                      {formatAmount(
                        BigInt(w.reservedMinor),
                        currencies.find((c) => c.code === w.currency)!.minorDigits,
                      )}
                    </p>
                    <details>
                      <summary>Wallet ID</summary>
                      <code>{w.id}</code>
                    </details>
                  </article>
                ))}
              </div>
              <Instructions key={JSON.stringify(wallets)} />
              <Activity
                member={user}
                currencies={currencies}
                wallets={wallets}
                reload={load}
                expire={clear}
              />
              <h2 className="sub">Supported currencies</h2>
              <article className="table">
                <table>
                  <thead>
                    <tr>
                      <th>Currency</th>
                      <th>Decimals</th>
                      <th>Minimum unit</th>
                    </tr>
                  </thead>
                  <tbody>
                    {currencies.map((c) => (
                      <tr key={c.code}>
                        <th scope="row">{c.code}</th>
                        <td>{c.minorDigits}</td>
                        <td>{formatAmount(1n, c.minorDigits)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </article>
              <dialog ref={modal} aria-labelledby="create-title">
                <div className="title">
                  <h2 id="create-title">Create wallet</h2>
                  <button aria-label="Close" className="link" onClick={() => modal.current?.close()}>
                    <X />
                  </button>
                </div>
                <p>Each wallet starts at zero. Simulated funds only.</p>
                <form
                  onSubmit={(e) => {
                    e.preventDefault()
                    const currency = new FormData(e.currentTarget).get("currency")
                    modal.current?.close()
                    void run(async () => {
                      const wallet = await api<Wallet>("/wallets", { currency })
                      setWallets([...wallets, wallet])
                      setMessage(wallet.currency + " wallet created.")
                    })
                  }}
                >
                  <label>
                    Currency
                    <select name="currency">
                      {available.map((c) => (
                        <option key={c.code} value={c.code}>
                          {c.code} · {names[c.code]}
                        </option>
                      ))}
                    </select>
                  </label>
                  <button disabled={busy}>
                    <Check size={18} /> Confirm wallet
                  </button>
                </form>
              </dialog>
            </>
          )}
        </main>
      </div>
    </div>
  )
}
createRoot(document.getElementById("root")!).render(<App />)
