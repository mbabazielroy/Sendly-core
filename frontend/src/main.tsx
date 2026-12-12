import { useEffect, useState } from "react"
import { createRoot } from "react-dom/client"
import { formatAmount } from "./format"
import "./style.css"

type Currency = { code: string, minorDigits: number }

function Catalog() {
  const [rows, setRows] = useState<Currency[]>()
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    fetch("/api/v1/currencies").then(response => {
      if (!response.ok) throw Error()
      return response.json()
    }).then(setRows).catch(() => setFailed(true))
  }, [])

  return <main>
    <header><strong>↗ Sendly Core</strong><span>Simulation only</span></header>
    <h1>Currency catalog</h1>
    <p>Smallest supported amount in each currency.</p>
    {failed ? <p role="alert">Catalog unavailable. <button onClick={() => location.reload()}>Retry</button></p>
      : !rows ? <p role="status">Loading currencies…</p>
      : <table>
          <thead><tr><th>Currency</th><th>Decimals</th><th>Minimum unit</th></tr></thead>
          <tbody>{rows.map(({code, minorDigits}) =>
            <tr key={code}><th scope="row">{code}</th><td>{minorDigits}</td>
              <td>{formatAmount(1n, minorDigits)}</td></tr>)}</tbody>
        </table>}
  </main>
}

createRoot(document.getElementById("root")!).render(<Catalog />)
