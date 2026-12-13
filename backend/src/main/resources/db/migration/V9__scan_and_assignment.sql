-- Avoid compiling the combined diagnostic on every run. Preserve every check.
ALTER FUNCTION finish_scan(uuid,boolean) SET jit=off;

-- Keep all assignment events. The latest claim alone is eligible and only
-- while its captured authority remains current. Serialize claims on instruction.
DROP INDEX assigned_once;
CREATE UNIQUE INDEX claim_revision ON risk_event(decision,actor,revision) WHERE action='CLAIM';
CREATE VIEW active_investigator AS
 SELECT last_claim.decision,last_claim.actor FROM
 (SELECT DISTINCT ON(decision) decision,actor,revision FROM risk_event
  WHERE action='CLAIM' ORDER BY decision,id DESC) last_claim
 JOIN member m ON m.id=last_claim.actor AND m.revision=last_claim.revision
 WHERE m.status='ACTIVE' AND m.role='ADMIN' AND 'RISK'=ANY(m.scopes);
GRANT SELECT ON active_investigator TO sendly_poster;
CREATE OR REPLACE VIEW risk_status AS
 SELECT i.*,a.actor investigator,coalesce(e.action,CASE WHEN outcome='ALLOW' THEN 'POSTED'
 WHEN outcome='REJECT' THEN 'REJECTED' WHEN expires<=statement_timestamp() THEN 'EXPIRED'
 WHEN a.actor IS NOT NULL THEN 'ASSIGNED' ELSE 'PENDING' END) state,j.id journal_id
 FROM instruction i LEFT JOIN active_investigator a ON a.decision=i.id
 LEFT JOIN risk_event e ON e.decision=i.id AND e.action IN ('RELEASE','CONSUME','EXPIRE')
 LEFT JOIN journal j ON j.actor=i.actor AND j.category=i.kind AND j.client_key=i.client_key;
CREATE OR REPLACE FUNCTION review_risk(who uuid,rev bigint,req uuid,ref uuid,op text,why text)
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
 -- Lock the previous claimant as well as the incoming reviewer before testing validity.
 SELECT actor INTO assigned FROM risk_event WHERE decision=ref AND action='CLAIM' ORDER BY id DESC LIMIT 1;
 PERFORM id FROM member WHERE id IN(who,i.actor,assigned) OR id IN
   (SELECT owner_id FROM wallet WHERE id IN(i.source,i.destination)) ORDER BY id FOR SHARE;
 PERFORM scoped(who,rev,'RISK');
 IF who=i.actor OR EXISTS(SELECT FROM wallet WHERE id IN(i.source,i.destination) AND owner_id=who)
 THEN RAISE EXCEPTION 'Independent review' USING ERRCODE='P3002'; END IF;
 SELECT actor INTO assigned FROM active_investigator WHERE decision=ref;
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
