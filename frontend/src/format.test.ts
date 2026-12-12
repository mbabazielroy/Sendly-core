import { expect, test } from "vitest"
import { formatAmount } from "./format"

test.each([
  [1n, 0, "1"], [1n, 3, "0.001"], [-1n, 2, "-0.01"],
  [9007199254740993n, 2, "90071992547409.93"]
] as const)("formats %s with %i decimals", (amount, digits, expected) => {
  expect(formatAmount(amount, digits)).toBe(expected)
})
