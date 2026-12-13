import AxeBuilder from "@axe-core/playwright"
import { test, expect } from "@playwright/test"
import { randomUUID } from "node:crypto"

test("register, authenticate, manage wallets and revoke access", async ({ page, context }) => {
  const email = randomUUID() + "@example.test"
  const password = randomUUID()
  const button = (name: string) => page.getByRole("button", { name, exact: true })
  const capture = async (name: string) => {
    const { violations } = await new AxeBuilder({ page })
      .withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"])
      .analyze()
    expect(violations.map((v) => [v.id, v.nodes.map((n) => n.target)])).toEqual([])
    if (process.env.CAPTURE)
      await page.screenshot({ path: "../docs/verification7/" + name + ".png", fullPage: true })
  }
  await page.goto("/")
  await expect(button("Sign in")).toBeEnabled()
  await capture("login")
  await button("Create account").click()
  await page.getByLabel("Email address").fill(email)
  await page.locator("input[type=password]").fill(password)
  await button("Create account").click()
  await expect(page.getByText(/Registration received/)).toBeVisible()
  const login = async (secret: string) => {
    await page.getByLabel("Email address").fill(email)
    await page.locator("input[type=password]").fill(secret)
    await button("Sign in").click()
  }
  await login(randomUUID())
  await expect(page.getByRole("alert")).toContainText("credentials")
  await login(password)
  await expect(page.getByText("No wallets yet")).toBeVisible()
  expect((await context.cookies()).find((c) => c.name === "JSESSIONID")).toMatchObject({
    httpOnly: true,
    sameSite: "Strict",
  })
  await expect(page.getByRole("row", { name: "KWD 3 0.001" })).toBeVisible()
  for (const code of ["USD", "JPY", "EUR", "KWD"]) {
    await button("Create wallet").click()
    await page.getByRole("combobox").selectOption(code)
    await button("Confirm wallet").click()
    await expect(page.getByText(code + " wallet created.")).toBeVisible()
  }
  await expect(button("Create wallet")).toHaveCount(0)
  await page.reload()
  await expect(page.getByText("0.000 KWD")).toBeVisible()
  await capture("wallets")
  await page.setViewportSize({ width: 390, height: 844 })
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(390)
  await capture("mobile")
  await button("Account settings").click()
  const next = randomUUID()
  await page.getByLabel("Current password").fill(password)
  await page.getByLabel("New password").fill(next)
  await button("Change password and sign out").click()
  await expect(page.getByText(/Password changed/)).toBeVisible()
  await login(next)
  await button("Sign out").click()
  await expect(page.getByText("Signed out.")).toBeVisible()
  expect((await context.request.get("/api/v1/wallets")).status()).toBe(401)
})
