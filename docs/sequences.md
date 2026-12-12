# Authentication and authorization

## Browser sign-in

```mermaid
sequenceDiagram
  participant B as Browser
  participant S as Spring Security
  participant I as AuthController and Identity
  participant P as PostgreSQL
  B->>S: GET /api/v1/auth/csrf
  S-->>B: Session cookie and masked token
  B->>S: POST /auth/login with cookie and token
  S->>P: Increment source window
  S->>I: CSRF and rate checks passed
  I->>P: Lookup normalized email
  I->>I: bcrypt against saved or dummy hash
  alt Active and verified
    I->>P: Record LOGIN_SUCCESS
    I->>S: Replace session and save authenticated actor
    S-->>B: 204 and new session cookie
  else Invalid or disabled
    I->>P: Record LOGIN_FAILED
    S-->>B: 401 INVALID_CREDENTIALS
  end
```

## Resource authorization

```mermaid
sequenceDiagram
  participant B as Browser
  participant S as Spring Security
  participant W as Wallets
  participant P as PostgreSQL
  B->>S: GET /api/v1/wallets/{id}
  S->>P: Check active status, revision and role
  alt Expired or revoked
    S-->>B: 401
  else USER or ADMIN
    S->>W: Supply authenticated actor
    W->>P: Select by owner and wallet UUID
    alt Row visible
      W-->>B: 200 wallet
    else Missing or foreign
      W->>P: Record access denial
      W-->>B: 404
    end
  end
```

Mutations also require CSRF. Admin status writes require ADMIN. Password changes check the current hash under a row lock, increment revision, record the event and invalidate the calling session. Other sessions fail on their next request.

See [the posting and replay lifecycle](transactions.md) for financial authorization and commit order.
