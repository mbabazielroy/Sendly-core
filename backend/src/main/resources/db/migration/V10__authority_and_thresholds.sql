-- A service with revision UPDATE must never rewind authority or preserve it
-- across a credential or account-state change. Retain V7 entitlement semantics.
CREATE OR REPLACE FUNCTION invalidate_scope() RETURNS trigger LANGUAGE plpgsql
SET search_path=pg_catalog,public,pg_temp AS $$
BEGIN
 IF NEW.revision < OLD.revision THEN
   RAISE EXCEPTION 'Stale revision' USING ERRCODE='P3002';
 END IF;
 IF (OLD.scopes,OLD.role,OLD.status,OLD.password_hash)
      IS DISTINCT FROM (NEW.scopes,NEW.role,NEW.status,NEW.password_hash) THEN
   NEW.revision:=greatest(NEW.revision,OLD.revision+1);
 END IF;
 RETURN NEW;
END $$;

-- NULL denotes the historical all-currency policy. Keep its original ID.
ALTER TABLE risk_policy ADD COLUMN applies_to text REFERENCES currency;
CREATE TABLE policy_operator(
 login_name name PRIMARY KEY CHECK(login_name NOT IN ('sendly_app','sendly_poster','sendly')),
 member_id uuid UNIQUE NOT NULL REFERENCES member
);
CREATE TABLE threshold_request(
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
 maker uuid NOT NULL REFERENCES member, revision bigint NOT NULL,
 login_name name NOT NULL, currency text NOT NULL REFERENCES currency,
 previous bigint NOT NULL REFERENCES risk_policy,
 review_minor bigint NOT NULL CHECK(review_minor>0),
 reject_minor bigint NOT NULL CHECK(reject_minor>review_minor AND reject_minor<=1000000000),
 reason text NOT NULL CHECK(length(trim(reason)) BETWEEN 1 AND 300),
 requested_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE TABLE threshold_decision(
 request_id uuid PRIMARY KEY REFERENCES threshold_request,
 checker uuid NOT NULL REFERENCES member, revision bigint NOT NULL,
 login_name name NOT NULL, version bigint UNIQUE NOT NULL REFERENCES risk_policy,
 approved_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE TRIGGER fixed_request BEFORE UPDATE OR DELETE ON threshold_request FOR EACH ROW EXECUTE FUNCTION reject_change();
CREATE TRIGGER fixed_decision BEFORE UPDATE OR DELETE ON threshold_decision FOR EACH ROW EXECUTE FUNCTION reject_change();
GRANT SELECT ON policy_operator TO sendly_poster;
GRANT SELECT,INSERT ON threshold_request,threshold_decision,risk_policy TO sendly_poster;

-- The DBA provisions distinct SQL logins. The web login never receives these grants.
CREATE FUNCTION request_threshold(cur text,review_at bigint,reject_at bigint,reason text)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,public,pg_temp AS $$
DECLARE op uuid; rev bigint; result uuid;
BEGIN
 IF current_setting('transaction_isolation')<>'read committed' THEN RAISE EXCEPTION 'Isolation' USING ERRCODE='P3001'; END IF;
 PERFORM singleton FROM risk_epoch FOR SHARE;
 SELECT member_id,m.revision INTO op,rev FROM policy_operator o JOIN member m ON m.id=o.member_id
 WHERE o.login_name=session_user;
 PERFORM scoped(op,rev,'CONTROL');
 INSERT INTO threshold_request(maker,revision,login_name,currency,previous,review_minor,reject_minor,reason)
 VALUES(op,rev,session_user,cur,(SELECT max(version) FROM risk_policy WHERE applies_to IS NULL OR applies_to=cur),
 review_at,reject_at,reason) RETURNING id INTO result;
 RETURN result;
END $$;

CREATE FUNCTION approve_threshold(ref uuid) RETURNS bigint LANGUAGE plpgsql SECURITY DEFINER
SET search_path=pg_catalog,public,pg_temp AS $$
DECLARE r threshold_request%ROWTYPE; op uuid; rev bigint; prior risk_policy%ROWTYPE; result bigint;
BEGIN
 IF current_setting('transaction_isolation')<>'read committed' THEN RAISE EXCEPTION 'Isolation' USING ERRCODE='P3001'; END IF;
 PERFORM singleton FROM risk_epoch FOR UPDATE;
 SELECT * INTO STRICT r FROM threshold_request WHERE id=ref;
 SELECT member_id,m.revision INTO op,rev FROM policy_operator o JOIN member m ON m.id=o.member_id
 WHERE o.login_name=session_user;
 IF op=r.maker OR session_user=r.login_name OR NOT EXISTS
   (SELECT FROM policy_operator WHERE login_name=r.login_name AND member_id=r.maker)
 THEN RAISE EXCEPTION 'Independent operator required' USING ERRCODE='P3002'; END IF;
 PERFORM id FROM member WHERE id IN(op,r.maker) ORDER BY id FOR SHARE;
 PERFORM scoped(op,rev,'CONTROL');
 PERFORM scoped(r.maker,r.revision,'CONTROL');
 SELECT * INTO STRICT prior FROM risk_policy WHERE applies_to IS NULL OR applies_to=r.currency ORDER BY version DESC LIMIT 1;
 IF prior.version<>r.previous OR clock_timestamp()>=r.requested_at+interval '15 minutes'
 THEN RAISE EXCEPTION 'Obsolete proposal' USING ERRCODE='P4002'; END IF;
 INSERT INTO risk_policy(review_minor,reject_minor,velocity,lifetime,applies_to)
 VALUES(r.review_minor,r.reject_minor,prior.velocity,prior.lifetime,r.currency) RETURNING version INTO result;
 INSERT INTO threshold_decision(request_id,checker,revision,login_name,version)
 VALUES(ref,op,rev,session_user,result);
 RETURN result;
END $$;
ALTER FUNCTION request_threshold OWNER TO sendly_poster;
ALTER FUNCTION approve_threshold OWNER TO sendly_poster;
REVOKE ALL ON FUNCTION request_threshold,approve_threshold FROM PUBLIC;

-- Preserve the existing entry points and grants, selecting the newest applicable version.
CREATE OR REPLACE FUNCTION post_simulation(who uuid, rev bigint, kind text, idem uuid, origin uuid, src uuid, dst uuid, cur text, units bigint)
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
 SELECT * INTO STRICT pol FROM risk_policy WHERE applies_to IS NULL OR applies_to=cur ORDER BY version DESC LIMIT 1;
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
   IF i.policy<>(SELECT max(version) FROM risk_policy WHERE applies_to IS NULL OR applies_to=i.currency) THEN RAISE EXCEPTION 'Stale' USING ERRCODE='P4002'; END IF;
   IF i.kind='FUND' THEN PERFORM scoped(i.actor,i.revision,'ISSUE'); END IF;
   IF (SELECT available FROM spendable WHERE id=i.source)<i.amount THEN RAISE EXCEPTION 'Insufficient' USING ERRCODE='P3005'; END IF;
   result:=post_checked(i.actor,i.revision,i.kind,i.client_key,req,i.source,i.destination,i.currency,i.amount);
   IF i.expires<=clock_timestamp() THEN RAISE EXCEPTION 'Expired' USING ERRCODE='P4002'; END IF;
 END IF;
 RETURN result;
END $$;
