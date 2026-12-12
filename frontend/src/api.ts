export type Member = { id: string; email: string; role: string }
export type Wallet = { id: string; currency: string; balanceMinor: string; status: string }
export type Currency = { code: string; minorDigits: number }

const messages: Record<string, string> = {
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

export async function api<T>(path: string, data?: object): Promise<T> {
  const options: RequestInit = { cache: "no-store" }
  if (data) {
    const { token } = await api<{ token: string }>("/auth/csrf")
    options.method = "POST"
    options.headers = { "Content-Type": "application/json", "X-CSRF-TOKEN": token }
    options.body = JSON.stringify(data)
  }
  const response = await fetch("/api/v1" + path, options)
  if (!response.ok) throw new ApiError(response.status, (await response.json()).code)
  return response.status === 204 || response.status === 202 ? (undefined as T) : response.json()
}
