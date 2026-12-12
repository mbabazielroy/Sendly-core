CREATE TABLE currency (
    code text PRIMARY KEY CHECK (code ~ '^[A-Z]{3}$'),
    minor_digits smallint NOT NULL CHECK (minor_digits BETWEEN 0 AND 4)
);
INSERT INTO currency VALUES ('USD',2), ('EUR',2), ('JPY',0), ('KWD',3);

CREATE TABLE wallet (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_id uuid NOT NULL,
    currency_code text NOT NULL REFERENCES currency(code),
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (owner_id, currency_code)
);
