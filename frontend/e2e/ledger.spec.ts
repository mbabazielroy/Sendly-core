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
          "WITH changed AS (UPDATE member SET role='ADMIN',revision=revision+1 WHERE email=:'email' AND role='USER' RETURNING id) INSERT INTO security_event(request_id,actor,action) SELECT gen_random_uuid(),id,'TEST_ADMIN' FROM changed;",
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
  if (process.env.CAPTURE) await page.screenshot({ path: "../docs/images/ledger.png", fullPage: true })
  await recipient.setViewportSize({ width: 390, height: 844 })
  expect(await recipient.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(390)
  if (process.env.CAPTURE)
    await recipient.screenshot({ path: "../docs/images/receipt.png", fullPage: true })
  const report = await new AxeBuilder({ page })
    .withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"])
    .analyze()
  expect(report.violations.map((v) => v.id)).toEqual([])
  await recipient.close()
})
