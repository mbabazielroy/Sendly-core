import { expect, test } from "vitest"
import { formatAmount } from "./format"

test.each([
  [1n, 0, "1"],
  [1n, 3, "0.001"],
  [-1n, 2, "-0.01"],
  [9007199254740993n, 2, "90071992547409.93"],
] as const)("formats %s with %i decimals", (amount, digits, expected) => {
  expect(formatAmount(amount, digits)).toBe(expected)
})

import { toMinor } from "./format"
test("parse decimal input without rounding", () => {
  expect(toMinor("10.2", 3)).toBe("10200")
  expect(toMinor("90071992547409.93", 2)).toBe("9007199254740993")
  for (const invalid of ["-1", "0", "1.00", "1e2", ""]) expect(() => toMinor(invalid, 0)).toThrow()
})
