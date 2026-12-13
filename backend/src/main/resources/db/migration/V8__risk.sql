CREATE TABLE risk_policy(
 version bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, created_at timestamptz DEFAULT clock_timestamp(),
 review_minor bigint NOT NULL CHECK(review_minor>0), reject_minor bigint NOT NULL CHECK(reject_minor>review_minor),
 velocity integer NOT NULL CHECK(velocity>0), lifetime interval NOT NULL CHECK(lifetime>interval '0')
);
INSERT INTO risk_policy(review_minor,reject_minor,velocity,lifetime) VALUES(100000,9000000,10,interval '15 minutes');
CREATE TRIGGER fixed_risk_policy BEFORE UPDATE OR DELETE ON risk_policy FOR EACH ROW EXECUTE FUNCTION reject_change();

CREATE TABLE instruction(
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(), actor uuid NOT NULL REFERENCES member, revision bigint NOT NULL,
 kind text NOT NULL CHECK(kind IN ('FUND','TRANSFER')), client_key uuid NOT NULL, request_id uuid NOT NULL UNIQUE,
 source uuid REFERENCES wallet, destination uuid NOT NULL REFERENCES wallet, currency text NOT NULL REFERENCES currency,
 amount bigint NOT NULL CHECK(amount>0), CHECK((kind='FUND')=(source IS NULL)), CHECK(source<>destination),
 evaluated timestamptz NOT NULL, expires timestamptz NOT NULL, policy bigint NOT NULL REFERENCES risk_policy,
 features jsonb NOT NULL, rules text[] NOT NULL, outcome text NOT NULL CHECK(outcome IN ('ALLOW','REVIEW','REJECT')),
 UNIQUE(actor,kind,client_key)
);
CREATE INDEX risk_window ON instruction(actor,evaluated);
CREATE INDEX hold_lookup ON instruction(source,expires) WHERE outcome='REVIEW';
CREATE TRIGGER fixed_instruction BEFORE UPDATE OR DELETE ON instruction FOR EACH ROW EXECUTE FUNCTION reject_change();
CREATE TABLE risk_event(
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, decision uuid NOT NULL REFERENCES instruction,
 actor uuid NOT NULL REFERENCES member, revision bigint NOT NULL, request_id uuid UNIQUE NOT NULL,
 action text NOT NULL CHECK(action IN ('CLAIM','NOTE','RELEASE','CONSUME','FALSE_POSITIVE','CONFIRMED','EXPIRE')),
 note text NOT NULL CHECK(length(btrim(note)) BETWEEN 1 AND 500), recorded timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE UNIQUE INDEX assigned_once ON risk_event(decision) WHERE action='CLAIM';
CREATE UNIQUE INDEX resolve_once ON risk_event(decision) WHERE action IN ('RELEASE','CONSUME','EXPIRE');
CREATE INDEX risk_timeline ON risk_event(decision,id);
CREATE TRIGGER fixed_risk_event BEFORE UPDATE OR DELETE ON risk_event FOR EACH ROW EXECUTE FUNCTION reject_change();
CREATE VIEW risk_status AS
 SELECT i.*,a.actor investigator,coalesce(e.action,CASE WHEN outcome='ALLOW' THEN 'POSTED'
 WHEN outcome='REJECT' THEN 'REJECTED' WHEN expires<=statement_timestamp() THEN 'EXPIRED'
 WHEN a.actor IS NOT NULL THEN 'ASSIGNED' ELSE 'PENDING' END) state,j.id journal_id
 FROM instruction i LEFT JOIN risk_event a ON a.decision=i.id AND a.action='CLAIM'
 LEFT JOIN risk_event e ON e.decision=i.id AND e.action IN ('RELEASE','CONSUME','EXPIRE')
 LEFT JOIN journal j ON j.actor=i.actor AND j.category=i.kind AND j.client_key=i.client_key;
CREATE VIEW spendable AS
 SELECT w.*,h.reserved,w.balance-h.reserved available FROM wallet_balance w CROSS JOIN LATERAL
 (SELECT coalesce(sum(i.amount),0) reserved FROM instruction i WHERE i.source=w.id AND i.outcome='REVIEW'
  AND i.expires>statement_timestamp() AND NOT EXISTS(SELECT FROM risk_event e WHERE e.decision=i.id
    AND e.action IN ('RELEASE','CONSUME','EXPIRE'))) h;
GRANT SELECT ON risk_policy,spendable,risk_status TO sendly_poster;
GRANT SELECT,INSERT ON instruction,risk_event TO sendly_poster;
GRANT UPDATE(id) ON instruction TO sendly_poster;
-- Serialise policy changes against each evaluation without granting policy writes.
CREATE TABLE risk_epoch(singleton boolean PRIMARY KEY CHECK(singleton));
INSERT INTO risk_epoch VALUES(true);
GRANT SELECT,UPDATE ON risk_epoch TO sendly_poster;
CREATE FUNCTION risk_version_lock() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog,public,pg_temp AS $$
BEGIN PERFORM singleton FROM risk_epoch FOR UPDATE; RETURN NEW; END $$;
CREATE TRIGGER risk_version BEFORE INSERT ON risk_policy FOR EACH ROW EXECUTE FUNCTION risk_version_lock();

DO $$ BEGIN
 IF EXISTS(SELECT FROM pg_roles WHERE rolname='sendly_app') THEN
 REVOKE EXECUTE ON FUNCTION post_simulation FROM sendly_app;
 END IF;
END $$;
ALTER FUNCTION post_simulation RENAME TO post_checked;

CREATE FUNCTION post_simulation(who uuid, rev bigint, kind text, idem uuid, origin uuid, src uuid, dst uuid, cur text, units bigint)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,public,pg_temp AS $$
DECLARE prev instruction%ROWTYPE; pol risk_policy%ROWTYPE; moment timestamptz; hits text[]:='{}';
 n int; repeat_count int; rejected int; typical numeric; recent boolean; fresh boolean; recoveries int; verdict text; result uuid;
BEGIN
 IF current_setting('transaction_isolation')<>'read committed' OR kind IS NULL OR kind NOT IN ('TRANSFER','FUND')
 OR units IS NULL OR units NOT BETWEEN 1 AND 1000000000 OR (kind='FUND' AND units>10000000)
 OR (kind='FUND')<>(src IS NULL) OR src=dst OR idem IS NULL OR origin IS NULL OR cur IS NULL OR dst IS NULL THEN
 RAISE EXCEPTION 'Invalid intent' USING ERRCODE='P3001'; END IF;
 PERFORM pg_advisory_xact_lock(hashtextextended(who::text||kind||idem::text,0));
 PERFORM singleton FROM financial_gate FOR SHARE;
 PERFORM pg_advisory_xact_lock(503,hashtext(who::text));
 PERFORM singleton FROM risk_epoch FOR SHARE;
 PERFORM id FROM member WHERE id=who OR id IN(SELECT owner_id FROM wallet WHERE id IN(src,dst)) ORDER BY id FOR SHARE;
 IF NOT EXISTS(SELECT FROM member WHERE id=who AND revision=rev AND status='ACTIVE') THEN
 RAISE EXCEPTION 'Denied' USING ERRCODE='P3002'; END IF;
 IF kind='FUND' THEN PERFORM scoped(who,rev,'ISSUE'); END IF;
 IF EXISTS(SELECT FROM journal j WHERE j.actor=who AND j.category=kind AND j.client_key=idem) THEN
    RETURN post_checked(who,rev,kind,idem,origin,src,dst,cur,units);
 END IF;
 SELECT * INTO prev FROM instruction i WHERE i.actor=who AND i.kind=post_simulation.kind AND i.client_key=idem;
 IF FOUND THEN
   IF (prev.source,prev.destination,prev.currency,prev.amount) IS DISTINCT FROM (src,dst,cur,units)
    THEN RAISE EXCEPTION 'Key conflict' USING ERRCODE='P3003'; END IF;
   RETURN NULL;
 END IF;
 IF (SELECT mode FROM financial_gate)<>'NORMAL' THEN RAISE EXCEPTION 'Restricted' USING ERRCODE='P4003'; END IF;
 PERFORM id FROM wallet WHERE id IN(src,dst) ORDER BY id FOR UPDATE;
 IF (src IS NOT NULL AND NOT EXISTS(SELECT FROM wallet WHERE id=src AND owner_id=who))
 OR NOT EXISTS(SELECT FROM wallet w JOIN member m ON m.id=w.owner_id WHERE w.id=dst AND m.status='ACTIVE' AND w.status='ACTIVE')
 THEN RAISE EXCEPTION 'Unavailable' USING ERRCODE='P3004'; END IF;
 IF EXISTS(SELECT FROM wallet WHERE id IN(src,dst) AND (currency_code<>cur OR status<>'ACTIVE'))
 THEN RAISE EXCEPTION 'Invalid' USING ERRCODE='P3001'; END IF;
 IF src IS NOT NULL AND (SELECT available FROM spendable WHERE id=src)<units THEN
 RAISE EXCEPTION 'Insufficient' USING ERRCODE='P3005'; END IF;
 SELECT * INTO STRICT pol FROM risk_policy ORDER BY version DESC LIMIT 1;
 moment:=clock_timestamp();
 SELECT count(*) FILTER(WHERE evaluated>moment-interval '1 minute'),
 count(*) FILTER(WHERE destination=dst),count(*) FILTER(WHERE outcome='REJECT'),avg(amount) FILTER(WHERE currency=cur AND outcome='ALLOW')
 INTO n,repeat_count,rejected,typical FROM instruction i WHERE i.actor=who AND i.kind=post_simulation.kind AND evaluated>moment-interval '1 hour';
 SELECT EXISTS(SELECT FROM journal WHERE category='FUND' AND destination=src AND posted_at>moment-interval '5 minutes') INTO recent;
 SELECT created_at>moment-interval '1 day' INTO fresh FROM member WHERE id=who;
 SELECT count(*) INTO recoveries FROM journal WHERE category='REVERSAL' AND destination IN(src,dst) AND posted_at>moment-interval '1 hour';
 IF units>=pol.reject_minor THEN hits:=hits||ARRAY['R01']; END IF;
 IF units>=pol.review_minor THEN hits:=hits||ARRAY['R02']; END IF;
 IF n>=pol.velocity THEN hits:=hits||ARRAY[CASE WHEN kind='FUND' THEN 'R03' ELSE 'R04' END]; END IF;
 IF recent THEN hits:=hits||ARRAY['R05']; END IF;
 IF fresh THEN hits:=hits||ARRAY['R06']; END IF;
 IF rejected>=3 THEN hits:=hits||ARRAY['R07']; END IF;
 IF units>10*typical THEN hits:=hits||ARRAY['R08']; END IF;
 IF repeat_count>=5 THEN hits:=hits||ARRAY['R09']; END IF;
 IF recoveries>=2 THEN hits:=hits||ARRAY['R10']; END IF;
 verdict:=CASE WHEN 'R01'=ANY(hits) OR 'R07'=ANY(hits) THEN 'REJECT'
 WHEN 'R02'=ANY(hits) OR (units>=10000 AND hits && ARRAY['R03','R04','R08','R09','R10'])
 OR (units>=50000 AND fresh AND recent) THEN 'REVIEW' ELSE 'ALLOW' END;
 INSERT INTO instruction(actor,revision,kind,client_key,request_id,source,destination,currency,amount,evaluated,expires,policy,features,rules,outcome)
 VALUES(who,rev,kind,idem,origin,src,dst,cur,units,moment,moment+pol.lifetime,pol.version,
 jsonb_build_object('minute',n,'recipientHour',repeat_count,'rejectedHour',rejected,'meanMinor',typical::text,
 'recentFunding',recent,'newActor',fresh,'recoveries',recoveries),hits,verdict);
 IF verdict='ALLOW' THEN
   result:=post_checked(who,rev,kind,idem,origin,src,dst,cur,units);
 END IF;
 RETURN result;
END $$;
ALTER FUNCTION post_simulation OWNER TO sendly_poster;
REVOKE ALL ON FUNCTION post_simulation FROM PUBLIC;

CREATE FUNCTION review_risk(who uuid,rev bigint,req uuid,ref uuid,op text,why text)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,public,pg_temp AS $$
DECLARE i instruction%ROWTYPE; assigned uuid; result uuid; resolved text;
BEGIN
 SELECT * INTO i FROM instruction WHERE id=ref;
 IF NOT FOUND OR i.outcome='ALLOW' OR current_setting('transaction_isolation')<>'read committed'
 THEN RAISE EXCEPTION 'Not reviewable' USING ERRCODE='P4002'; END IF;
 PERFORM pg_advisory_xact_lock(hashtextextended(i.actor::text||i.kind||i.client_key::text,0));
 PERFORM singleton FROM financial_gate FOR SHARE;
 PERFORM pg_advisory_xact_lock(503,hashtext(i.actor::text));
 PERFORM singleton FROM risk_epoch FOR SHARE;
 PERFORM id FROM instruction WHERE id=ref FOR UPDATE;
 PERFORM id FROM member WHERE id IN(who,i.actor) OR id IN
   (SELECT owner_id FROM wallet WHERE id IN(i.source,i.destination)) ORDER BY id FOR SHARE;
 PERFORM scoped(who,rev,'RISK');
 IF who=i.actor OR EXISTS(SELECT FROM wallet WHERE id IN(i.source,i.destination) AND owner_id=who)
 THEN RAISE EXCEPTION 'Independent review' USING ERRCODE='P3002'; END IF;
 SELECT actor INTO assigned FROM risk_event WHERE decision=ref AND action='CLAIM';
 SELECT action INTO resolved FROM risk_event WHERE decision=ref AND action IN ('RELEASE','CONSUME');
 IF (op='CLAIM' AND assigned IS NOT NULL) OR (op<>'CLAIM' AND assigned IS DISTINCT FROM who)
 OR op NOT IN ('CLAIM','NOTE','FALSE_POSITIVE','CONFIRMED','RELEASE','CONSUME')
 THEN RAISE EXCEPTION 'Assignment' USING ERRCODE='P4002'; END IF;
 IF op IN ('CONSUME','RELEASE') THEN
   IF resolved=op THEN
     RETURN (SELECT journal_id FROM risk_status WHERE id=ref);
   END IF;
   PERFORM id FROM wallet WHERE id IN(i.source,i.destination) ORDER BY id FOR UPDATE;
   IF resolved IS NOT NULL OR i.outcome<>'REVIEW' OR i.expires<=clock_timestamp()
    THEN RAISE EXCEPTION 'Closed' USING ERRCODE='P4002'; END IF;
 END IF;
 INSERT INTO risk_event(decision,actor,revision,request_id,action,note) VALUES(ref,who,rev,req,op,why);
 IF op='CONSUME' THEN
   IF i.policy<>(SELECT max(version) FROM risk_policy) THEN RAISE EXCEPTION 'Stale' USING ERRCODE='P4002'; END IF;
   IF i.kind='FUND' THEN PERFORM scoped(i.actor,i.revision,'ISSUE'); END IF;
   IF (SELECT available FROM spendable WHERE id=i.source)<i.amount THEN RAISE EXCEPTION 'Insufficient' USING ERRCODE='P3005'; END IF;
   result:=post_checked(i.actor,i.revision,i.kind,i.client_key,req,i.source,i.destination,i.currency,i.amount);
   IF i.expires<=clock_timestamp() THEN RAISE EXCEPTION 'Expired' USING ERRCODE='P4002'; END IF;
 END IF;
 RETURN result;
END $$;
ALTER FUNCTION review_risk OWNER TO sendly_poster;
REVOKE ALL ON FUNCTION review_risk FROM PUBLIC;

CREATE FUNCTION execute_recovery(who uuid,rev bigint,req uuid,ref uuid,idem uuid)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,public,pg_temp AS $$
DECLARE c recovery_case%ROWTYPE; j journal%ROWTYPE; result uuid;
BEGIN
 PERFORM pg_advisory_xact_lock(hashtextextended(who::text||'REVERSAL'||idem::text,0));
 PERFORM singleton FROM financial_gate FOR SHARE;
 SELECT * INTO c FROM recovery_case WHERE id=ref FOR UPDATE;
 IF NOT FOUND THEN RAISE EXCEPTION 'Unknown' USING ERRCODE='P4002'; END IF;
 SELECT * INTO STRICT j FROM journal WHERE id=c.original;
 PERFORM id FROM member WHERE id IN(who,c.maker) OR id IN
   (SELECT owner_id FROM wallet WHERE id IN(j.source,j.destination)) ORDER BY id FOR SHARE;
 PERFORM scoped(who,rev,'RECOVERY');
 IF EXISTS(SELECT FROM recovery_binding b WHERE b.checker=who AND b.execution_key=idem
 AND (b.case_id<>ref OR c.execution_key IS DISTINCT FROM idem)) THEN RAISE EXCEPTION 'Key conflict' USING ERRCODE='P3003'; END IF;
 IF c.resolution IS NULL THEN
   IF c.approval_until IS NULL OR c.approval_until<=clock_timestamp() THEN RAISE EXCEPTION 'Expired' USING ERRCODE='P4002'; END IF;
   PERFORM scoped(c.maker,c.maker_revision,'RECOVERY');
 END IF;
 result:=compensate(who,rev,req,ref,idem);
 IF c.resolution IS NULL AND c.approval_until<=clock_timestamp() THEN RAISE EXCEPTION 'Expired' USING ERRCODE='P4002'; END IF;
 INSERT INTO recovery_binding VALUES(who,idem,ref) ON CONFLICT DO NOTHING;
 RETURN result;
END $$;
ALTER FUNCTION execute_recovery OWNER TO sendly_poster;
REVOKE ALL ON FUNCTION execute_recovery FROM PUBLIC;
CREATE OR REPLACE FUNCTION compensate(who uuid,rev bigint,req uuid,ref uuid,idem uuid) RETURNS uuid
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
 ELSIF (SELECT available FROM spendable WHERE id=j.destination)<j.amount THEN problem:='INSUFFICIENT_RECIPIENT_FUNDS';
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
ALTER VIEW accounting_fault RENAME TO ledger_fault;
CREATE VIEW accounting_fault AS
 SELECT * FROM ledger_fault
 UNION ALL SELECT 'OVER_RESERVED','CRITICAL',NULL,a.id,a.currency FROM spendable s JOIN ledger_account a ON a.wallet_id=s.id WHERE s.available<0
 UNION ALL SELECT 'RISK_LINK','CRITICAL',journal_id,NULL,currency FROM risk_status
 WHERE (journal_id IS NOT NULL)<>(state IN ('POSTED','CONSUME'));
GRANT SELECT ON accounting_fault TO sendly_poster;
