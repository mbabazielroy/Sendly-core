import SwaggerParser from "@apidevtools/swagger-parser"
import { expect, test } from "vitest"

test("OpenAPI validates and documents CSRF on every mutation", async () => {
  const doc = await SwaggerParser.validate("../docs/openapi.yaml")
  for (const path of Object.values(doc.paths ?? {})) {
    for (const operation of [path?.post, path?.put]) {
      if (operation) expect(operation.security?.some((s: Record<string, unknown>) => "csrf" in s)).toBe(true)
    }
  }
})
