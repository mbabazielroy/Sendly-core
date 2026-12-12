// The input is an integer count of minor units.
export function formatAmount(amount: bigint, digits: number) {
  const sign = amount < 0n ? "-" : ""
  const raw = (amount < 0n ? -amount : amount).toString().padStart(digits + 1, "0")
  return sign + (digits ? raw.slice(0, -digits) + "." + raw.slice(-digits) : raw)
}
