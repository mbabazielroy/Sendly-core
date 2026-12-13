import { test, expect, type Page } from "@playwright/test"
import { randomUUID } from "node:crypto"
import { execFileSync } from "node:child_process"
import AxeBuilder from "@axe-core/playwright"

function button(page: Page, name: string) {
  return page.getByRole("button", { name, exact: true })
}
async function account(page: Page, admin: boolean) {
  const email = randomUUID() + "@example.test",
    password = randomUUID()
  await page.goto("/")
  await button(page, "Create account").click()
  await page.getByLabel("Email address").fill(email)
  await page.locator("input[type=password]").fill(password)
  await button(page, "Create account").click()
  await expect(page.getByText(/Registration received/)).toBeVisible()
  if (admin) {
    // Isolated test fixture only. No browser or application role-assignment capability.
    const args = process.env.PG_CONTAINER
      ? ["exec", "-i", process.env.PG_CONTAINER]
      : ["compose", "exec", "-T", "db"]
    const result = execFileSync(
      "docker",
      [...args, "psql", "-X", "-U", "sendly", "-v", "ON_ERROR_STOP=1", "-v", "email=" + email],
      {
        input:
          "WITH changed AS (UPDATE member SET role='ADMIN',scopes='{ISSUE,CONTROL,RECOVERY,RISK}',revision=revision+1 WHERE email=:'email' AND role='USER' RETURNING id) INSERT INTO security_event(request_id,actor,action) SELECT gen_random_uuid(),id,'TEST_ADMIN' FROM changed;",
      },
    )
    expect(result.toString()).toContain("INSERT 0 1")
  }
  await page.getByLabel("Email address").fill(email)
  await page.locator("input[type=password]").fill(password)
  await button(page, "Sign in").click()
  await button(page, "Create wallet").click()
  await page.getByRole("combobox").selectOption("USD")
  await button(page, "Confirm wallet").click()
  await expect(page.getByText("USD wallet created.")).toBeVisible()
  await page.getByText("Wallet ID", { exact: true }).click()
  return await page.locator("details code").innerText()
}

test("an administrator funds a wallet and sends simulated USD to another customer", async ({
  page,
  browser,
}) => {
  const recipient = await browser.newPage()
  const other = await account(recipient, false)
  await expect(button(recipient, "Simulate funding")).toHaveCount(0)
  const own = await account(page, true)
  await button(page, "Simulate funding").click()
  await page.getByLabel("Funding currency").selectOption("USD")
  await page.getByLabel("Recipient wallet ID").fill(own)
  await page.getByLabel("Amount").fill("125.75")
  await button(page, "Review transaction").click()
  await button(page, "Confirm transaction").click()
  await expect(page.getByText("Confirmed · 125.75 USD")).toBeVisible()
  await expect(page.locator(".amount")).toContainText("125.75")
  await button(page, "Send funds").click()
  await page.getByLabel("Recipient wallet ID").fill(other)
  await page.getByLabel("Amount").fill("135")
  await button(page, "Review transaction").click()
  await button(page, "Confirm transaction").click()
  await expect(page.getByRole("alert")).toContainText("Insufficient funds")
  await page.getByLabel("Amount").fill("25.25")
  await button(page, "Review transaction").click()
  await expect(page.getByRole("heading", { name: "Review transfer" })).toBeVisible()
  await expect(page.locator(".amount")).toContainText("125.75")
  // Drop the browser response only after the server has confirmed the commit.
  let committed = false
  await page.route(
    "**/api/v1/transfers",
    async (route) => {
      const result = await route.fetch()
      committed = result.status() === 200
      await route.abort()
    },
    { times: 1 },
  )
  await button(page, "Confirm transaction").click()
  await expect(page.getByRole("alert")).toContainText("Outcome uncertain")
  expect(committed).toBe(true)
  await expect(page.getByText("Confirmed · 25.25 USD")).toHaveCount(0)
  await page.reload()
  await button(page, "Retry same request").click()
  await expect(page.getByText("Confirmed · 25.25 USD")).toBeVisible()
  await expect(page.locator(".amount")).toContainText("100.50")
  await recipient.reload()
  await expect(recipient.locator(".amount")).toContainText("25.25")
  await recipient.getByRole("button", { name: /Received/ }).click()
  await expect(recipient.getByRole("heading", { name: "Transaction details" })).toBeVisible()
  await expect(recipient.getByText(own)).toBeVisible()
  await page.reload()
  await expect(page.getByRole("button", { name: /Sent/ })).toBeVisible()
  const metrics = "/actuator/metrics/"
  expect((await recipient.request.get(metrics + "sendly.financial.operations")).status()).toBe(403)
  for (const name of ["sendly.financial.operations", "sendly.financial.latency", "hikaricp.connections.active", "jvm.memory.used"]) {
    const response = await page.request.get(metrics + name)
    expect(response.status()).toBe(200)
    const sample = await response.json()
    expect(sample.name).toBe(name)
    expect(sample.measurements.length).toBeGreaterThan(0)
    if (name.startsWith("sendly.")) {
      for (const tag of sample.availableTags) expect(["operation", "outcome"]).toContain(tag.tag)
    }
  }
  if (process.env.CAPTURE) await page.screenshot({ path: "../docs/verification7/ledger.png", fullPage: true })
  await recipient.setViewportSize({ width: 390, height: 844 })
  expect(await recipient.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(390)
  if (process.env.CAPTURE)
    await recipient.screenshot({ path: "../docs/verification7/receipt.png", fullPage: true })
  const report = await new AxeBuilder({ page })
    .withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"])
    .analyze()
  expect(report.violations.map((v) => v.id)).toEqual([])
  await recipient.close()
})

test("dual control, blocked self-approval and two lost reversal responses", async ({
  page,
  browser,
}) => {
  const checkerContext = await browser.newContext()
  const checker = await checkerContext.newPage()
  const own = await account(page, true)
  await account(checker, true)
  await button(page, "Simulate funding").click()
  await page.getByLabel("Funding currency").selectOption("USD")
  await page.getByLabel("Recipient wallet ID").fill(own)
  await page.getByLabel("Amount").fill("85.75")
  await button(page, "Review transaction").click()
  await button(page, "Confirm transaction").click()
  await expect(page.getByText("Confirmed · 85.75 USD")).toBeVisible()
  const id = await page.locator(".activity article code").first().innerText()
  await button(page, "Operations").click()
  await page.getByText("Request full reversal").click()
  await page.getByLabel("Original transaction ID").fill(id)
  await page
    .locator("form")
    .filter({ hasText: "Original transaction" })
    .getByLabel("Investigation note")
    .fill("Duplicate training deposit")
  await button(page, "Open case").click()
  const ownCase = page.locator(".ops article").filter({ hasText: id })
  await expect(ownCase).toBeVisible()
  await expect(ownCase.getByRole("button", { name: "Take review" })).toHaveCount(0)
  const api = "/api/v1/admin/operations"
  const token = await (await page.request.get("/api/v1/auth/csrf")).json()
  const snapshot = await (await page.request.get(api)).json()
  const ref = snapshot.cases.find((item: { original: string }) => item.original === id).id
  const denied = await page.request.post(api + "/cases", {
    headers: { "X-CSRF-TOKEN": token.token },
    data: { reference: ref, action: "APPROVE", note: "Independent review required" },
  })
  expect(denied.status()).toBe(403)
  await button(checker, "Operations").click()
  const row = checker.locator(".ops article").filter({ hasText: id })
  await row.getByLabel("Investigation note").fill("Reviewed synthetic funding evidence")
  await row.getByRole("button", { name: "Take review" }).click()
  await row.getByLabel("Investigation note").fill("Confirmed duplicate deposit")
  await row.getByRole("button", { name: "Approve reversal" }).click()
  const execute = row.getByRole("button", { name: "Execute full reversal" })
  await expect(execute).toBeVisible()
  if (process.env.CAPTURE)
    await checker.screenshot({ path: "../docs/verification7/operations.png", fullPage: true })
  const keys: string[] = []
  await checker.route(
    "**/cases/*/execute",
    async (route) => {
      const result = await route.fetch()
      expect(result.status()).toBe(200)
      keys.push(route.request().headers()["idempotency-key"])
      await route.abort()
    },
    { times: 2 },
  )
  for (let i = 0; i < 2; i++) {
    await execute.click()
    await expect(checker.getByRole("alert")).toContainText("No confirmation")
    await expect(execute).toBeEnabled()
  }
  expect(keys).toHaveLength(2)
  expect(keys[0]).toBe(keys[1])
  await execute.click()
  await expect(checker.getByText("Reversal committed.")).toBeVisible()
  await expect(row.locator(".state")).toHaveText("EXECUTED")
  await button(checker, "Reconciliation").click()
  await button(checker, "Run reconciliation").click()
  await expect(checker.getByText("CLEAN", { exact: true }).first()).toBeVisible()
  await checker.setViewportSize({ width: 390, height: 844 })
  expect(await checker.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(390)
  if (process.env.CAPTURE)
    await checker.screenshot({ path: "../docs/verification7/checks-mobile.png", fullPage: true })
  const report = await new AxeBuilder({ page: checker })
    .withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"])
    .analyze()
  expect(report.violations.map((v) => v.id)).toEqual([])
  await button(page, "Wallets").click()
  await expect(page.locator(".amount")).toContainText("0.00")
  await page.getByRole("button", { name: /^Reversal/ }).click()
  await expect(page.locator(".activity article").getByText(id)).toBeVisible()
  await page.getByRole("button", { name: /^Reversed/ }).click()
  await expect(page.getByText(/Reversed by/)).toBeVisible()
  await checkerContext.close()
})

test("independent risk review releases a transfer hold without posting", async ({ page, browser }) => {
  const recipient = await browser.newPage()
  const checker = await browser.newPage()
  const dest = await account(recipient, false)
  const own = await account(page, true)
  await account(checker, true)
  for (const [mode, wallet, amount] of [
    ["Simulate funding", own, "750"],
    ["Send funds", dest, "600"],
  ]) {
    await button(page, mode).click()
    if (mode === "Simulate funding") await page.getByLabel("Funding currency").selectOption("USD")
    await page.getByLabel("Recipient wallet ID").fill(wallet)
    await page.getByLabel("Amount").fill(amount)
    await button(page, "Review transaction").click()
    await button(page, "Confirm transaction").click()
    if (mode === "Simulate funding") await expect(page.getByText("Confirmed · 750.00 USD")).toBeVisible()
  }
  await expect(page.getByRole("alert")).toContainText("Pending independent review")
  await expect(page.locator(".availability")).toContainText("Available 150.00 · Held 600.00")
  await page.getByText("Instruction status and holds").first().click()
  await button(page, "Pending reviews only").first().click()
  await expect(page.locator(".instructions[open]")).toContainText("PENDING")
  await expect(page.locator(".instructions[open]")).not.toContainText("POSTED")
  if (process.env.RISK_CAPTURE)
    await page.screenshot({ path: "../docs/verification7/reservation.png", fullPage: true })
  await button(checker, "Operations").click()
  await button(checker, "Risk").click()
  const row = checker.locator(".review article").filter({ hasText: dest })
  await row.getByLabel("Decision evidence").fill("Review training sequence")
  await row.getByRole("button", { name: "Take investigation" }).click()
  await expect(row.locator(".state")).toHaveText("ASSIGNED")
  await button(page, "Pending reviews only").first().click()
  await expect(page.locator(".instructions[open]")).toContainText("ASSIGNED")
  await expect(page.locator(".instructions[open]")).not.toContainText("POSTED")
  if (process.env.RISK_CAPTURE)
    await checker.screenshot({ path: "../docs/verification7/risk.png", fullPage: true })
  await row.getByLabel("Decision evidence").fill("Training scenario declined")
  await row.getByRole("button", { name: "Decline and release" }).click()
  await expect(row.locator(".state")).toHaveText("RELEASE")
  await page.reload()
  await expect(page.locator(".availability")).toContainText("Available 750.00 · Held 0.00")
  await recipient.reload()
  await expect(recipient.locator(".amount")).toContainText("0.00")
  await checker.close()
  await recipient.close()
})
