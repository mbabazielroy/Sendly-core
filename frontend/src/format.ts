// The input is an integer count of minor units.
export function formatAmount(amount: bigint, digits: number) {
  const sign = amount < 0n ? "-" : ""
  const raw = (amount < 0n ? -amount : amount).toString().padStart(digits + 1, "0")
  return sign + (digits ? raw.slice(0, -digits) + "." + raw.slice(-digits) : raw)
}

export function toMinor(input: string, digits: number) {
  if (!/^(0|[1-9][0-9]*)([.][0-9]+)?$/.test(input) || input.length > 24)
    throw Error("Enter a decimal amount.")
  const [whole, fraction = ""] = input.split(".")
  if (fraction.length > digits) throw Error("Too many decimal places for this currency.")
  const units = BigInt(whole + fraction.padEnd(digits, "0"))
  if (units <= 0n) throw Error("Enter a positive amount.")
  return units.toString()
}
