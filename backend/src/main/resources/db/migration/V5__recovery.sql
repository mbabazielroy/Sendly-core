CREATE TABLE financial_gate (
 singleton boolean PRIMARY KEY DEFAULT true CHECK(singleton),
 mode text NOT NULL CHECK(mode IN ('NORMAL','RESTRICTED','READ_ONLY')),
 changed_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
INSERT INTO financial_gate(mode) VALUES('NORMAL');
CREATE TABLE control_event (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 actor uuid REFERENCES member, action text NOT NULL, reason text NOT NULL,
 request_id uuid UNIQUE NOT NULL, created_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE TABLE issuance_policy (
 version bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 currency text NOT NULL REFERENCES currency,
 gross bigint NOT NULL CHECK(gross>0), daily bigint NOT NULL CHECK(daily>0),
 customer bigint NOT NULL CHECK(customer>0), issuer bigint NOT NULL CHECK(issuer>0),
 actor uuid REFERENCES member, reason text NOT NULL, created_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
INSERT INTO issuance_policy(currency,gross,daily,customer,issuer,reason)
 SELECT code,1000000000000,100000000000,1000000000,10000000000,'Initial simulation policy' FROM currency;
CREATE TABLE issuance_lock(currency text PRIMARY KEY REFERENCES currency);
INSERT INTO issuance_lock SELECT code FROM currency;
CREATE TABLE recovery_case (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(), original uuid NOT NULL REFERENCES journal,
 maker uuid NOT NULL REFERENCES member, maker_revision bigint NOT NULL,
 checker uuid REFERENCES member, checker_revision bigint,
 reason text NOT NULL CHECK(reason IN ('DUPLICATE','WRONG_RECIPIENT','ISSUANCE_ERROR','OTHER')),
 state text NOT NULL DEFAULT 'OPEN' CHECK(state IN ('OPEN','UNDER_REVIEW','APPROVED','REJECTED','BLOCKED','EXECUTED','CLOSED')),
 created_at timestamptz NOT NULL DEFAULT clock_timestamp(), resolved_at timestamptz,
 resolution uuid UNIQUE REFERENCES journal, execution_key uuid,
 CHECK(maker<>checker), UNIQUE(checker,execution_key)
);
CREATE UNIQUE INDEX one_live_case ON recovery_case(original) WHERE state<>'REJECTED';
CREATE TABLE case_event (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, case_id uuid NOT NULL REFERENCES recovery_case,
 action text NOT NULL, actor uuid NOT NULL REFERENCES member, revision bigint NOT NULL,
 note text NOT NULL CHECK(length(note) BETWEEN 1 AND 500), request_id uuid UNIQUE NOT NULL,
 created_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX case_history ON case_event(case_id,id);
ALTER TABLE journal DROP CONSTRAINT journal_category_check, DROP CONSTRAINT journal_check,
 ADD COLUMN original uuid UNIQUE REFERENCES journal,
 ADD COLUMN recovery uuid UNIQUE REFERENCES recovery_case,
 ADD COLUMN policy_version bigint REFERENCES issuance_policy,
 ADD CONSTRAINT journal_shape CHECK (
   (category='FUND' AND source IS NULL AND amount<=10000000 AND original IS NULL AND recovery IS NULL)
   OR (category='TRANSFER' AND source IS NOT NULL AND source<>destination AND original IS NULL AND recovery IS NULL AND policy_version IS NULL)
   OR (category='REVERSAL' AND original IS NOT NULL AND recovery IS NOT NULL AND policy_version IS NULL));
CREATE INDEX gross_issuance ON journal(currency,posted_at) INCLUDE(destination,actor,amount) WHERE category='FUND';
CREATE OR REPLACE VIEW receipt AS
 SELECT j.id,j.actor,j.category,j.source,j.destination,j.currency,j.amount,j.posted_at,j.request_id,
        j.original,r.id AS reversed_by FROM journal j LEFT JOIN journal r ON r.original=j.id;
CREATE VIEW current_policy AS
 SELECT DISTINCT ON(currency) * FROM issuance_policy ORDER BY currency,version DESC;
CREATE VIEW usage_report AS
 SELECT p.*,coalesce(sum(j.amount),0)::text AS used,
  coalesce(sum(j.amount) FILTER(WHERE (j.posted_at AT TIME ZONE 'UTC')::date=(statement_timestamp() AT TIME ZONE 'UTC')::date),0)::text AS today
 FROM current_policy p LEFT JOIN journal j ON j.category='FUND' AND j.currency=p.currency
 GROUP BY p.version,p.currency,p.gross,p.daily,p.customer,p.issuer,p.actor,p.reason,p.created_at;

GRANT SELECT,UPDATE ON financial_gate,issuance_lock TO sendly_poster;
GRANT SELECT,INSERT ON control_event,issuance_policy,case_event TO sendly_poster;
GRANT SELECT ON current_policy TO sendly_poster;
GRANT SELECT,INSERT,UPDATE ON recovery_case TO sendly_poster;
CREATE TRIGGER fixed_notes BEFORE UPDATE OR DELETE ON case_event FOR EACH ROW EXECUTE FUNCTION reject_change();
CREATE TRIGGER fixed_policy BEFORE UPDATE OR DELETE ON issuance_policy FOR EACH ROW EXECUTE FUNCTION reject_change();
CREATE TRIGGER fixed_controls BEFORE UPDATE OR DELETE ON control_event FOR EACH ROW EXECUTE FUNCTION reject_change();

CREATE FUNCTION check_operator(who uuid,rev bigint) RETURNS void
LANGUAGE plpgsql SET search_path=pg_catalog,public,pg_temp AS $$
BEGIN
 PERFORM id FROM member WHERE id=who AND role='ADMIN' AND status='ACTIVE' AND revision=rev FOR SHARE;
 IF NOT FOUND THEN RAISE EXCEPTION 'Denied' USING ERRCODE='P3002'; END IF;
END $$;
REVOKE ALL ON FUNCTION check_operator FROM PUBLIC;
GRANT EXECUTE ON FUNCTION check_operator TO sendly_poster;

CREATE FUNCTION set_budget(who uuid,rev bigint,req uuid,cur text,g bigint,d bigint,c bigint,i bigint,why text)
RETURNS bigint LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,public,pg_temp AS $$
DECLARE result bigint;
BEGIN
 PERFORM check_operator(who,rev);
 PERFORM currency FROM issuance_lock WHERE currency=cur FOR UPDATE;
 IF NOT FOUND OR least(g,d,c,i)<=0 OR length(btrim(why)) NOT BETWEEN 1 AND 500 THEN
   RAISE EXCEPTION 'Invalid policy' USING ERRCODE='P3001'; END IF;
 INSERT INTO issuance_policy(currency,gross,daily,customer,issuer,actor,reason)
 VALUES(cur,g,d,c,i,who,why) RETURNING version INTO result;
 INSERT INTO control_event(actor,action,reason,request_id) VALUES(who,'POLICY_'||result,why,req);
 RETURN result;
END $$;
ALTER FUNCTION set_budget OWNER TO sendly_poster;
REVOKE ALL ON FUNCTION set_budget FROM PUBLIC;

CREATE FUNCTION guard_issue() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog,public,pg_temp AS $$
DECLARE p issuance_policy%ROWTYPE; total numeric; day_total numeric; cust numeric; adm numeric;
BEGIN
 IF NEW.category='FUND' THEN
   PERFORM currency FROM issuance_lock WHERE currency=NEW.currency FOR UPDATE;
   IF NOT FOUND THEN RAISE EXCEPTION 'No budget' USING ERRCODE='P4001'; END IF;
   SELECT * INTO STRICT p FROM current_policy WHERE currency=NEW.currency;
   NEW.policy_version:=p.version;
   NEW.posted_at:=clock_timestamp();
   SELECT coalesce(sum(amount),0),
      coalesce(sum(amount) FILTER(WHERE (posted_at AT TIME ZONE 'UTC')::date=(NEW.posted_at AT TIME ZONE 'UTC')::date),0),
      coalesce(sum(amount) FILTER(WHERE destination=NEW.destination),0),
      coalesce(sum(amount) FILTER(WHERE actor=NEW.actor),0)
     INTO total,day_total,cust,adm FROM journal WHERE currency=NEW.currency AND category='FUND';
   IF total+NEW.amount>p.gross OR day_total+NEW.amount>p.daily OR cust+NEW.amount>p.customer OR adm+NEW.amount>p.issuer
   THEN RAISE EXCEPTION 'Budget exhausted' USING ERRCODE='P4001'; END IF;
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER issuance BEFORE INSERT ON journal FOR EACH ROW EXECUTE FUNCTION guard_issue();

CREATE FUNCTION case_step(who uuid,rev bigint,req uuid,ref uuid,op text,why text,note_text text)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,public,pg_temp AS $$
DECLARE c recovery_case%ROWTYPE; next_state text;
BEGIN
 IF length(btrim(note_text)) NOT BETWEEN 1 AND 500 OR note_text IS NULL THEN
   RAISE EXCEPTION 'Invalid note' USING ERRCODE='P3001'; END IF;
 IF op='OPEN' THEN
   PERFORM check_operator(who,rev);
   IF NOT EXISTS(SELECT FROM journal WHERE id=ref AND original IS NULL)
     OR EXISTS(SELECT FROM journal WHERE original=ref) THEN RAISE EXCEPTION 'Not eligible' USING ERRCODE='P4002'; END IF;
   INSERT INTO recovery_case(original,maker,maker_revision,reason) VALUES(ref,who,rev,why)
     ON CONFLICT DO NOTHING RETURNING * INTO c;
   IF NOT FOUND THEN RAISE EXCEPTION 'Case exists' USING ERRCODE='P4002'; END IF;
 ELSE
   SELECT * INTO c FROM recovery_case WHERE id=ref FOR UPDATE;
   IF NOT FOUND THEN RAISE EXCEPTION 'Case not found' USING ERRCODE='P4002'; END IF;
   PERFORM id FROM member WHERE id IN (who,c.maker) ORDER BY id FOR SHARE;
   PERFORM check_operator(who,rev);
   IF op IN ('REVIEW','APPROVE','REJECT') AND who=c.maker THEN
     RAISE EXCEPTION 'Independent checker required' USING ERRCODE='P3002'; END IF;
   IF op='REVIEW' AND c.state='OPEN' THEN
     next_state:='UNDER_REVIEW'; c.checker:=who; c.checker_revision:=rev;
   ELSIF op IN ('APPROVE','REJECT') AND c.state='UNDER_REVIEW' AND c.checker=who AND c.checker_revision=rev THEN
     IF op='APPROVE' THEN PERFORM check_operator(c.maker,c.maker_revision); END IF;
     next_state:=CASE WHEN op='APPROVE' THEN 'APPROVED' ELSE 'REJECTED' END;
   ELSIF op='CLOSE' AND c.state='EXECUTED' THEN next_state:='CLOSED';
   ELSIF op='NOTE' AND c.state NOT IN ('CLOSED','REJECTED') THEN next_state:=c.state;
   ELSE RAISE EXCEPTION 'Invalid transition' USING ERRCODE='P4002'; END IF;
   UPDATE recovery_case SET state=next_state,checker=c.checker,checker_revision=c.checker_revision,
     resolved_at=CASE WHEN next_state='REJECTED' THEN clock_timestamp() ELSE resolved_at END WHERE id=c.id;
 END IF;
 INSERT INTO case_event(case_id,action,actor,revision,note,request_id) VALUES(c.id,op,who,rev,note_text,req);
 RETURN c.id;
END $$;
ALTER FUNCTION case_step OWNER TO sendly_poster;
REVOKE ALL ON FUNCTION case_step FROM PUBLIC;

-- Preserve original signature, privileges and replay semantics.
CREATE OR REPLACE FUNCTION post_simulation(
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
  PERFORM singleton FROM financial_gate FOR SHARE;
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

  IF (SELECT mode FROM financial_gate) IS DISTINCT FROM 'NORMAL' THEN
    RAISE EXCEPTION 'Restricted' USING ERRCODE='P4003'; END IF;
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

CREATE FUNCTION execute_recovery(who uuid,rev bigint,req uuid,ref uuid,idem uuid) RETURNS uuid
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,public,pg_temp AS $$
DECLARE c recovery_case%ROWTYPE; j journal%ROWTYPE; prior recovery_case%ROWTYPE;
        result uuid; problem text; gate text;
BEGIN
 IF current_setting('transaction_isolation')<>'read committed' OR idem IS NULL THEN
    RAISE EXCEPTION 'Invalid execution' USING ERRCODE='P3001'; END IF;
 PERFORM pg_advisory_xact_lock(hashtextextended(who::text||'REVERSAL'||idem::text,0));
 SELECT mode INTO STRICT gate FROM financial_gate FOR SHARE;
 SELECT * INTO c FROM recovery_case WHERE id=ref FOR UPDATE;
 IF NOT FOUND THEN RAISE EXCEPTION 'Case unavailable' USING ERRCODE='P4002'; END IF;
 SELECT * INTO STRICT j FROM journal WHERE id=c.original;
 PERFORM id FROM member WHERE id IN (who,c.maker) OR id IN
   (SELECT owner_id FROM wallet WHERE id IN(j.source,j.destination)) ORDER BY id FOR SHARE;
 PERFORM check_operator(who,rev);
 SELECT * INTO prior FROM recovery_case WHERE checker=who AND execution_key=idem;
 IF FOUND AND prior.id<>ref THEN RAISE EXCEPTION 'Conflict' USING ERRCODE='P3003'; END IF;
 IF c.checker IS DISTINCT FROM who OR c.maker=who THEN RAISE EXCEPTION 'Denied' USING ERRCODE='P3002'; END IF;
 IF c.execution_key=idem AND c.resolution IS NOT NULL THEN RETURN c.resolution; END IF;
 IF c.state NOT IN ('APPROVED','BLOCKED') OR c.execution_key<>idem OR j.original IS NOT NULL THEN
   RAISE EXCEPTION 'Invalid execution' USING ERRCODE='P4002'; END IF;
 PERFORM check_operator(c.maker,c.maker_revision);
 PERFORM check_operator(who,c.checker_revision);
 IF gate='READ_ONLY' THEN RAISE EXCEPTION 'Restricted' USING ERRCODE='P4003'; END IF;
 PERFORM id FROM wallet WHERE id IN(j.source,j.destination) ORDER BY id FOR UPDATE;
 PERFORM id FROM ledger_account WHERE id IN(SELECT account_id FROM posting WHERE journal_id=j.id) ORDER BY id FOR UPDATE;
 IF EXISTS(SELECT FROM wallet w JOIN member m ON w.owner_id=m.id WHERE w.id IN(j.source,j.destination)
           AND (w.status<>'ACTIVE' OR m.status<>'ACTIVE')) THEN problem:='PARTICIPANT_RESTRICTED';
 ELSIF (SELECT balance FROM wallet_balance WHERE id=j.destination)<j.amount THEN problem:='INSUFFICIENT_RECIPIENT_FUNDS';
 ELSIF (SELECT balance FROM wallet_balance WHERE id=j.source)+j.amount>9223372036854775807 THEN problem:='BALANCE_LIMIT';
 END IF;
 IF problem IS NULL THEN
   INSERT INTO journal(actor,category,client_key,request_id,source,destination,currency,amount,original,recovery)
   VALUES(who,'REVERSAL',idem,req,j.source,j.destination,j.currency,j.amount,j.id,c.id) RETURNING id INTO result;
   INSERT INTO posting(journal_id,account_id,currency,signed_minor)
     SELECT result,account_id,currency,-signed_minor FROM posting WHERE journal_id=j.id;
   INSERT INTO security_event(request_id,action,actor,target) VALUES(req,'REVERSAL',who,result);
 END IF;
 UPDATE recovery_case SET state=CASE WHEN problem IS NULL THEN 'EXECUTED' ELSE 'BLOCKED' END,
   resolution=result,execution_key=idem,resolved_at=CASE WHEN result IS NOT NULL THEN clock_timestamp() END WHERE id=c.id;
 INSERT INTO case_event(case_id,action,actor,revision,note,request_id)
   VALUES(c.id,CASE WHEN problem IS NULL THEN 'EXECUTED' ELSE 'BLOCKED' END,who,rev,coalesce(problem,c.reason),req);
 RETURN result;
END $$;
ALTER FUNCTION execute_recovery OWNER TO sendly_poster;
REVOKE ALL ON FUNCTION execute_recovery FROM PUBLIC;

CREATE OR REPLACE FUNCTION validate_journal() RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER
SET search_path=pg_catalog,public,pg_temp AS $$
DECLARE j journal%ROWTYPE;
BEGIN
 IF TG_TABLE_NAME='journal' THEN j:=NEW;
 ELSE SELECT * INTO STRICT j FROM journal WHERE id=NEW.journal_id; END IF;
 IF EXISTS(SELECT FROM wallet_balance WHERE id IN(j.source,j.destination) AND balance NOT BETWEEN 0 AND 9223372036854775807)
   OR (SELECT count(*) FROM posting WHERE journal_id=j.id)<>2
   OR (SELECT sum(signed_minor) FROM posting WHERE journal_id=j.id)<>0
 THEN RAISE EXCEPTION 'Invalid journal' USING ERRCODE='23514'; END IF;
 IF j.category='REVERSAL' THEN
   IF NOT EXISTS(SELECT FROM journal o JOIN recovery_case c ON c.original=o.id
      WHERE o.id=j.original AND o.original IS NULL AND c.id=j.recovery AND c.resolution=j.id
      AND c.checker=j.actor AND c.execution_key=j.client_key AND c.state IN ('EXECUTED','CLOSED')
      AND (o.source,o.destination,o.currency,o.amount) IS NOT DISTINCT FROM (j.source,j.destination,j.currency,j.amount))
      OR (SELECT count(*) FROM posting p JOIN posting o ON p.account_id=o.account_id AND p.signed_minor::numeric= -o.signed_minor::numeric
          WHERE p.journal_id=j.id AND o.journal_id=j.original)<>2
   THEN RAISE EXCEPTION 'Invalid compensation' USING ERRCODE='23514'; END IF;
 ELSIF NOT EXISTS (
    SELECT FROM posting p JOIN ledger_account a ON a.id=p.account_id
    WHERE p.journal_id=j.id GROUP BY p.currency
    HAVING count(*) FILTER (WHERE p.signed_minor=j.amount AND
      ((j.category='FUND' AND a.platform_code='SIM_RESERVE') OR a.wallet_id=j.source))=1
    AND count(*) FILTER (WHERE p.signed_minor=-j.amount AND a.wallet_id=j.destination)=1
 ) THEN RAISE EXCEPTION 'Invalid journal' USING ERRCODE='23514'; END IF;
 RETURN NULL;
END $$;
