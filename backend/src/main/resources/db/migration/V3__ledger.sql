-- The application login never owns these tables or elevated entry points.
DO $$
BEGIN
  IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname='sendly_poster') THEN
    CREATE ROLE sendly_poster NOLOGIN;
  END IF;
  IF EXISTS (SELECT FROM pg_roles WHERE rolname='sendly_poster' AND
      (rolcanlogin OR rolsuper OR rolcreaterole OR rolcreatedb OR rolbypassrls))
    OR EXISTS (SELECT FROM pg_auth_members WHERE roleid='sendly_poster'::regrole OR member='sendly_poster'::regrole)
  THEN RAISE EXCEPTION 'Unsafe ledger role'; END IF;
END $$;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO sendly_poster;
ALTER TABLE wallet ADD UNIQUE(id,currency_code);

CREATE TABLE ledger_account (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  currency text NOT NULL REFERENCES currency(code),
  classification text NOT NULL CHECK(classification IN ('ASSET','LIABILITY','EQUITY','REVENUE','EXPENSE')),
  wallet_id uuid UNIQUE,
  platform_code text,
  UNIQUE(id,currency),
  UNIQUE(platform_code,currency),
  FOREIGN KEY(wallet_id,currency) REFERENCES wallet(id,currency_code),
  CHECK((wallet_id IS NOT NULL AND platform_code IS NULL AND classification='LIABILITY')
     OR (wallet_id IS NULL AND platform_code IS NOT NULL)),
  CHECK(platform_code IS DISTINCT FROM 'SIM_RESERVE' OR classification='ASSET')
);
INSERT INTO ledger_account(currency,classification,platform_code)
 SELECT code,'ASSET','SIM_RESERVE' FROM currency;
INSERT INTO ledger_account(currency,classification,wallet_id)
 SELECT currency_code,'LIABILITY',id FROM wallet;

CREATE FUNCTION create_liability() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,public,pg_temp AS $$
BEGIN
  INSERT INTO ledger_account(currency,classification,wallet_id)
    VALUES(NEW.currency_code,'LIABILITY',NEW.id);
  RETURN NEW;
END $$;
ALTER FUNCTION create_liability() OWNER TO sendly_poster;
REVOKE ALL ON FUNCTION create_liability() FROM PUBLIC;
CREATE TRIGGER wallet_account AFTER INSERT ON wallet FOR EACH ROW EXECUTE FUNCTION create_liability();

-- A successful journal IS the permanent idempotency record. Typed columns form its fingerprint.
CREATE TABLE journal (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  actor uuid NOT NULL REFERENCES member(id),
  category text NOT NULL CHECK(category IN ('FUND','TRANSFER')),
  client_key uuid NOT NULL,
  request_id uuid NOT NULL UNIQUE,
  source uuid,
  destination uuid NOT NULL,
  currency text NOT NULL,
  amount bigint NOT NULL CHECK(amount BETWEEN 1 AND 1000000000),
  posted_at timestamptz NOT NULL DEFAULT clock_timestamp(),
  UNIQUE(actor,category,client_key),
  UNIQUE(id,currency),
  FOREIGN KEY(source,currency) REFERENCES wallet(id,currency_code),
  FOREIGN KEY(destination,currency) REFERENCES wallet(id,currency_code),
  CHECK((category='FUND' AND source IS NULL AND amount<=10000000)
     OR (category='TRANSFER' AND source IS NOT NULL AND source<>destination))
);
CREATE INDEX journal_from ON journal(source,posted_at DESC,id);
CREATE INDEX journal_to ON journal(destination,posted_at DESC,id);
CREATE INDEX journal_actor ON journal(actor,posted_at DESC,id);
CREATE TABLE posting (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  journal_id uuid NOT NULL,
  account_id uuid NOT NULL,
  currency text NOT NULL,
  signed_minor bigint NOT NULL CHECK(signed_minor<>0),
  UNIQUE(journal_id,account_id),
  FOREIGN KEY(journal_id,currency) REFERENCES journal(id,currency),
  FOREIGN KEY(account_id,currency) REFERENCES ledger_account(id,currency)
);
CREATE INDEX posting_account ON posting(account_id) INCLUDE(signed_minor);

CREATE VIEW wallet_balance AS
 SELECT w.*, -coalesce((SELECT sum(p.signed_minor) FROM posting p WHERE p.account_id=a.id),0) AS balance
 FROM wallet w JOIN ledger_account a ON a.wallet_id=w.id;

CREATE FUNCTION reject_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'Immutable ledger' USING ERRCODE='23514'; END $$;
CREATE TRIGGER immutable_journal BEFORE UPDATE OR DELETE ON journal FOR EACH ROW EXECUTE FUNCTION reject_change();
CREATE TRIGGER immutable_posting BEFORE UPDATE OR DELETE ON posting FOR EACH ROW EXECUTE FUNCTION reject_change();
CREATE TRIGGER immutable_account BEFORE UPDATE OR DELETE ON ledger_account FOR EACH ROW EXECUTE FUNCTION reject_change();
CREATE TRIGGER immutable_scale BEFORE UPDATE OF minor_digits ON currency FOR EACH ROW EXECUTE FUNCTION reject_change();

CREATE FUNCTION validate_journal() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog,public,pg_temp AS $$
DECLARE j journal%ROWTYPE;
BEGIN
  IF TG_TABLE_NAME='journal' THEN j:=NEW;
  ELSE SELECT * INTO STRICT j FROM journal WHERE id=NEW.journal_id; END IF;
  IF NOT EXISTS (
    SELECT FROM posting p JOIN ledger_account a ON a.id=p.account_id
    WHERE p.journal_id=j.id GROUP BY p.currency
    HAVING count(*)=2 AND sum(p.signed_minor)=0
      AND count(*) FILTER (WHERE p.signed_minor=j.amount AND
        ((j.category='FUND' AND a.platform_code='SIM_RESERVE') OR a.wallet_id=j.source))=1
      AND count(*) FILTER (WHERE p.signed_minor=-j.amount AND a.wallet_id=j.destination)=1
  ) OR EXISTS (SELECT FROM wallet_balance WHERE id IN (j.source,j.destination)
                AND balance NOT BETWEEN 0 AND 9223372036854775807)
  THEN RAISE EXCEPTION 'Invalid journal' USING ERRCODE='23514'; END IF;
  RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER complete_journal AFTER INSERT ON journal
 DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION validate_journal();
CREATE CONSTRAINT TRIGGER complete_posting AFTER INSERT ON posting
 DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION validate_journal();

GRANT SELECT ON member,wallet,ledger_account,journal,posting,wallet_balance TO sendly_poster;
GRANT UPDATE(id) ON member,wallet,ledger_account TO sendly_poster;
GRANT INSERT ON ledger_account,journal,posting,security_event TO sendly_poster;

CREATE FUNCTION post_simulation(
  who uuid, rev bigint, kind text, idem uuid, origin uuid, src uuid, dst uuid, cur text, units bigint
) RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,public,pg_temp AS $$
DECLARE
  old journal%ROWTYPE;
  result uuid;
  debit uuid;
  credit uuid;
  m member%ROWTYPE;
BEGIN
  IF current_setting('transaction_isolation') <> 'read committed' THEN
    RAISE EXCEPTION 'Use read committed' USING ERRCODE='P3001';
  END IF;
  IF kind NOT IN ('FUND','TRANSFER') OR kind IS NULL OR dst IS NULL OR cur IS NULL OR units IS NULL
    OR units NOT BETWEEN 1 AND 1000000000 OR src=dst OR (kind='FUND' AND (src IS NOT NULL OR units>10000000))
    OR (kind='TRANSFER' AND src IS NULL) THEN
    RAISE EXCEPTION 'Invalid operation' USING ERRCODE='P3001';
  END IF;

  -- A hash collision merely serializes unrelated calls. Identity uses the full tuple.
  PERFORM pg_advisory_xact_lock(hashtextextended(who::text||kind||idem::text,0));
  PERFORM id FROM member WHERE id=who OR id IN
    (SELECT owner_id FROM wallet WHERE id IN (src,dst)) ORDER BY id FOR SHARE;
  SELECT * INTO m FROM member WHERE id=who;
  IF NOT FOUND OR m.status<>'ACTIVE' OR m.revision<>rev OR rev IS NULL
    OR (kind='FUND' AND m.role<>'ADMIN') THEN
    RAISE EXCEPTION 'Denied' USING ERRCODE='P3002';
  END IF;
  SELECT * INTO old FROM journal WHERE actor=who AND category=kind AND client_key=idem;
  IF FOUND THEN
    IF (old.source,old.destination,old.currency,old.amount) IS DISTINCT FROM (src,dst,cur,units)
      THEN RAISE EXCEPTION 'Key conflict' USING ERRCODE='P3003'; END IF;
    RETURN old.id;
  END IF;

  PERFORM id FROM wallet WHERE id IN (src,dst) ORDER BY id FOR UPDATE;
  IF (src IS NOT NULL AND NOT EXISTS (SELECT FROM wallet WHERE id=src AND owner_id=who))
    OR NOT EXISTS (SELECT FROM wallet w JOIN member u ON u.id=w.owner_id
       WHERE w.id=dst AND u.status='ACTIVE' AND w.status='ACTIVE') THEN
    RAISE EXCEPTION 'Wallet unavailable' USING ERRCODE='P3004';
  END IF;
  IF EXISTS (SELECT FROM wallet WHERE id IN (src,dst) AND (currency_code<>cur OR status<>'ACTIVE'))
    THEN RAISE EXCEPTION 'Currency or status' USING ERRCODE='P3001'; END IF;
  SELECT id INTO STRICT debit FROM ledger_account WHERE currency=cur AND
    (wallet_id=src OR (kind='FUND' AND platform_code='SIM_RESERVE'));
  SELECT id INTO STRICT credit FROM ledger_account WHERE wallet_id=dst;
  PERFORM id FROM ledger_account WHERE id IN (debit,credit) ORDER BY id FOR UPDATE;

  -- Fresh statements after lock acquisition observe commits by the previous holder.
  IF src IS NOT NULL AND (SELECT balance FROM wallet_balance WHERE id=src)<units THEN
    RAISE EXCEPTION 'Insufficient funds' USING ERRCODE='P3005';
  END IF;
  IF (SELECT balance FROM wallet_balance WHERE id=dst)+units>9223372036854775807 THEN
    RAISE EXCEPTION 'Amount overflow' USING ERRCODE='P3001';
  END IF;
  INSERT INTO journal(actor,category,client_key,request_id,source,destination,currency,amount)
    VALUES(who,kind,idem,origin,src,dst,cur,units) RETURNING id INTO result;
  INSERT INTO posting(journal_id,account_id,currency,signed_minor)
    VALUES(result,debit,cur,units),(result,credit,cur,-units);
  INSERT INTO security_event(request_id,action,actor,target) VALUES(origin,kind,who,result);
  RETURN result;
END $$;
ALTER FUNCTION post_simulation(uuid,bigint,text,uuid,uuid,uuid,uuid,text,bigint) OWNER TO sendly_poster;
REVOKE ALL ON FUNCTION post_simulation(uuid,bigint,text,uuid,uuid,uuid,uuid,text,bigint) FROM PUBLIC;
