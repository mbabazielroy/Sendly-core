export type Member = { id: string; email: string; role: string }
export type Wallet = {
  id: string
  currency: string
  balanceMinor: string
  reservedMinor: string
  availableMinor: string
  status: string
}
export type Currency = { code: string; minorDigits: number }

const messages: Record<string, string> = {
  RISK_REVIEW: "Pending independent review. No funds have been posted.",
  RISK_REJECTED: "Instruction declined or closed. Check instruction status.",
  ISSUANCE_LIMIT: "Funding would exceed the current gross budget.",
  INVALID_TRANSITION: "This action is no longer available. Refresh operations.",
  RESTRICTED: "Financial controls prevent this change. Check the mode and latest reconciliation.",
  SCAN_BUSY: "A reconciliation is already running.",
  INSUFFICIENT_FUNDS: "Insufficient funds. Choose a smaller amount.",
  WALLET_UNAVAILABLE: "Wallet unavailable. Check the recipient and wallet status.",
  INVALID_OPERATION: "Check the amount, currency and wallet status.",
  KEY_CONFLICT: "This reference already identifies another transaction.",
  INVALID_REQUEST: "Check your email and the required fields.",
  PASSWORD_POLICY: "Use at least 12 characters and at most 72 UTF-8 bytes.",
  PASSWORD_REUSE: "Choose a different password.",
  INVALID_CREDENTIALS: "Check your credentials and try again.",
  WALLET_EXISTS: "You already have this wallet. Refresh to see it.",
  RATE_LIMITED: "Too many attempts. Please wait one minute.",
  FORBIDDEN: "Your security check failed. Refresh and try again.",
  AUTH_REQUIRED: "Please sign in again.",
}

export class ApiError extends Error {
  constructor(
    public status: number,
    code: string,
  ) {
    super(messages[code] || "Request failed. Please try again.")
  }
}

export async function api<T>(path: string, data?: object, key?: string): Promise<T> {
  const options: RequestInit = { cache: "no-store" }
  if (data) {
    const { token } = await api<{ token: string }>("/auth/csrf")
    options.method = "POST"
    options.headers = { "Content-Type": "application/json", "X-CSRF-TOKEN": token }
    if (key) options.headers["Idempotency-Key"] = key
    options.body = JSON.stringify(data)
  }
  const response = await fetch("/api/v1" + path, options)
  if (!response.ok) throw new ApiError(response.status, (await response.json()).code)
  return response.status === 204 || response.status === 202 ? (undefined as T) : response.json()
}
