CREATE TABLE member (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    email text NOT NULL UNIQUE CHECK (email = lower(btrim(email)) AND length(email) BETWEEN 3 AND 254),
    password_hash text NOT NULL CHECK (password_hash ~ '^\$2[aby]\$12\$[./A-Za-z0-9]{53}$'),
    role text NOT NULL DEFAULT 'USER' CHECK (role IN ('USER','ADMIN')),
    status text NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','DISABLED')),
    revision bigint NOT NULL DEFAULT 0 CHECK (revision >= 0),
    created_at timestamptz NOT NULL DEFAULT now()
);

-- Fail migration if legacy wallets cannot be attributed to a real member.
ALTER TABLE wallet
    ADD FOREIGN KEY (owner_id) REFERENCES member(id),
    ADD COLUMN status text NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','SUSPENDED'));
CREATE INDEX wallet_page ON wallet(owner_id, created_at, id);

CREATE TABLE security_event (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    occurred_at timestamptz NOT NULL DEFAULT now(),
    request_id uuid NOT NULL,
    action text NOT NULL,
    actor uuid,
    target uuid
);
CREATE INDEX security_event_time ON security_event(occurred_at);
CREATE TABLE auth_window (
    source inet PRIMARY KEY,
    started timestamptz NOT NULL,
    attempts integer NOT NULL CHECK (attempts > 0)
);
