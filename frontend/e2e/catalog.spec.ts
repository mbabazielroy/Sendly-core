import { test, expect } from "@playwright/test"

test("catalog renders exact units from PostgreSQL", async ({page}) => {
  await page.goto("/")
  await expect(page.getByRole("row", {name: "KWD 3 0.001"})).toBeVisible()
})
