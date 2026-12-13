-- Owner-only scope provisioning. Changing entitlements invalidates active sessions.
ALTER TABLE member ADD COLUMN scopes text[] NOT NULL DEFAULT '{}'
 CHECK(scopes <@ ARRAY['RECOVERY','CONTROL','RISK','ISSUE'] AND (role='ADMIN' OR cardinality(scopes)=0));
CREATE FUNCTION invalidate_scope() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog,public,pg_temp AS $$
BEGIN
 IF (OLD.scopes,OLD.role) IS DISTINCT FROM (NEW.scopes,NEW.role) THEN
   NEW.revision:=greatest(NEW.revision,OLD.revision+1);
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER scope_revision BEFORE UPDATE ON member FOR EACH ROW EXECUTE FUNCTION invalidate_scope();
CREATE FUNCTION scoped(who uuid,rev bigint,cap text) RETURNS void LANGUAGE plpgsql SET search_path=pg_catalog,public,pg_temp AS $$
BEGIN
 PERFORM check_operator(who,rev);
 IF NOT EXISTS(SELECT FROM member WHERE id=who AND cap=ANY(scopes)) THEN
   RAISE EXCEPTION 'Permission required' USING ERRCODE='P3002'; END IF;
END $$;
REVOKE ALL ON FUNCTION scoped FROM PUBLIC;
GRANT EXECUTE ON FUNCTION scoped TO sendly_poster;

CREATE TABLE proposal(
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(), maker uuid NOT NULL REFERENCES member, revision bigint NOT NULL,
 request_id uuid UNIQUE NOT NULL, desired text NOT NULL CHECK(desired IN ('BUDGET','NORMAL','RESTRICTED')),
 currency text REFERENCES currency, limits bigint[], baseline text NOT NULL,
 reason text NOT NULL CHECK(length(btrim(reason)) BETWEEN 1 AND 500),
 opened timestamptz NOT NULL DEFAULT clock_timestamp(), expires timestamptz NOT NULL DEFAULT clock_timestamp()+interval '15 minutes'
);
CREATE TABLE proposal_result(
 proposal_id uuid PRIMARY KEY REFERENCES proposal, actor uuid NOT NULL REFERENCES member, revision bigint NOT NULL,
 request_id uuid UNIQUE NOT NULL, action text NOT NULL CHECK(action IN ('APPROVE','WITHDRAW')),
 note text NOT NULL CHECK(length(btrim(note)) BETWEEN 1 AND 500), decided timestamptz DEFAULT clock_timestamp()
);
CREATE TRIGGER proposal_fixed BEFORE UPDATE OR DELETE ON proposal FOR EACH ROW EXECUTE FUNCTION reject_change();
CREATE TRIGGER result_fixed BEFORE UPDATE OR DELETE ON proposal_result FOR EACH ROW EXECUTE FUNCTION reject_change();
GRANT SELECT,INSERT ON proposal,proposal_result TO sendly_poster;

-- Remove direct execution even during a rolling privilege refresh.
DO $$ BEGIN
 IF EXISTS(SELECT FROM pg_roles WHERE rolname='sendly_app') THEN
 REVOKE EXECUTE ON FUNCTION set_budget,operational_control,case_step,execute_recovery FROM sendly_app;
 END IF;
END $$;
ALTER FUNCTION case_step RENAME TO advance_case;
ALTER FUNCTION execute_recovery RENAME TO compensate;
CREATE FUNCTION propose(who uuid,rev bigint,req uuid,desired text,why text,issue uuid,cur text,limits bigint[])
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,public,pg_temp AS $$
DECLARE g financial_gate%ROWTYPE; base text; ref uuid;
BEGIN
 SELECT * INTO STRICT g FROM financial_gate FOR UPDATE;
 PERFORM scoped(who,rev,'CONTROL');
 IF desired='BUDGET' THEN
   SELECT version::text INTO base FROM current_policy WHERE currency=cur;
   IF base IS NULL OR cardinality(limits) IS DISTINCT FROM 4 OR array_ndims(limits)<>1 OR array_lower(limits,1)<>1
      OR EXISTS(SELECT FROM unnest(limits) n WHERE n IS NULL OR n<=0) THEN RAISE EXCEPTION 'Limits' USING ERRCODE='P3001'; END IF;
 ELSIF desired='NORMAL' OR (desired='RESTRICTED' AND g.mode='READ_ONLY') THEN
   IF desired=g.mode OR NOT EXISTS(SELECT FROM reconciliation_run WHERE status='CLEAN' AND started>g.changed_at)
     THEN RAISE EXCEPTION 'Check required' USING ERRCODE='P4003'; END IF;
   base:=extract(epoch FROM g.changed_at)::text;
 ELSE
   PERFORM operational_control(who,rev,req,desired,why,issue);
   RETURN NULL;
 END IF;
 INSERT INTO proposal(maker,revision,request_id,desired,currency,limits,baseline,reason)
 VALUES(who,rev,req,desired,cur,limits,base,why) RETURNING id INTO ref;
 RETURN ref;
END $$;

CREATE FUNCTION decide_proposal(who uuid,rev bigint,req uuid,ref uuid,op text,why text)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,public,pg_temp AS $$
DECLARE p proposal%ROWTYPE; g financial_gate%ROWTYPE;
BEGIN
 SELECT * INTO STRICT g FROM financial_gate FOR UPDATE;
 SELECT * INTO p FROM proposal WHERE id=ref;
 IF NOT FOUND OR EXISTS(SELECT FROM proposal_result WHERE proposal_id=ref) THEN RAISE EXCEPTION 'Closed' USING ERRCODE='P4002'; END IF;
 PERFORM id FROM member WHERE id IN(who,p.maker) ORDER BY id FOR SHARE;
 PERFORM scoped(who,rev,'CONTROL');
 IF op='APPROVE' AND who<>p.maker THEN
   PERFORM scoped(p.maker,p.revision,'CONTROL');
   IF clock_timestamp()>=p.expires THEN RAISE EXCEPTION 'Expired' USING ERRCODE='P4002'; END IF;
   IF p.desired='BUDGET' THEN
     IF p.baseline IS DISTINCT FROM (SELECT version::text FROM current_policy WHERE currency=p.currency)
       THEN RAISE EXCEPTION 'Obsolete' USING ERRCODE='P4002'; END IF;
     PERFORM set_budget(who,rev,req,p.currency,p.limits[1],p.limits[2],p.limits[3],p.limits[4],p.reason);
   ELSE
     IF p.baseline<>extract(epoch FROM g.changed_at)::text THEN RAISE EXCEPTION 'Obsolete' USING ERRCODE='P4002'; END IF;
     PERFORM operational_control(who,rev,req,p.desired,why,NULL);
   END IF;
 ELSIF op IS DISTINCT FROM 'WITHDRAW' OR who<>p.maker THEN RAISE EXCEPTION 'Independent approval required' USING ERRCODE='P3002';
 END IF;
 INSERT INTO proposal_result(proposal_id,actor,revision,request_id,action,note) VALUES(ref,who,rev,req,op,why);
END $$;

ALTER TABLE recovery_case ADD COLUMN approval_until timestamptz;
-- Preserve historical key bindings even when a blocked case changes assignment.
CREATE TABLE recovery_binding(checker uuid, execution_key uuid, case_id uuid REFERENCES recovery_case,
 PRIMARY KEY(checker,execution_key));
INSERT INTO recovery_binding SELECT checker,execution_key,id FROM recovery_case WHERE execution_key IS NOT NULL;
GRANT SELECT,INSERT ON recovery_binding TO sendly_poster;

CREATE FUNCTION case_step(who uuid,rev bigint,req uuid,ref uuid,op text,why text,note_text text)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,public,pg_temp AS $$
DECLARE c recovery_case%ROWTYPE; result uuid;
BEGIN
 IF op<>'OPEN' THEN SELECT * INTO c FROM recovery_case WHERE id=ref FOR UPDATE; END IF;
 PERFORM id FROM member WHERE id IN(who,c.maker,c.checker) ORDER BY id FOR SHARE;
 PERFORM scoped(who,rev,'RECOVERY');
 IF op IN ('WITHDRAW','REASSIGN') THEN
   IF c.state NOT IN ('UNDER_REVIEW','APPROVED','BLOCKED') OR c.id IS NULL OR length(btrim(note_text))=0 THEN
     RAISE EXCEPTION 'Transition' USING ERRCODE='P4002'; END IF;
   IF op='WITHDRAW' AND who NOT IN(c.maker,c.checker) THEN RAISE EXCEPTION 'Denied' USING ERRCODE='P3002'; END IF;
   -- Return to queue. A stale maker must be replaced by a new case with a separate maker.
   IF NOT EXISTS(SELECT FROM member WHERE id=c.maker AND revision=c.maker_revision AND status='ACTIVE') THEN
     UPDATE recovery_case SET state='REJECTED',resolved_at=clock_timestamp(),approval_until=NULL WHERE id=ref;
   ELSE
     UPDATE recovery_case SET state='OPEN',checker=NULL,checker_revision=NULL,execution_key=NULL,approval_until=NULL WHERE id=ref;
   END IF;
   INSERT INTO case_event(case_id,action,actor,revision,note,request_id) VALUES(ref,op,who,rev,note_text,req);
   RETURN ref;
 END IF;
 result:=advance_case(who,rev,req,ref,op,why,note_text);
 IF op='APPROVE' THEN UPDATE recovery_case SET approval_until=clock_timestamp()+interval '15 minutes' WHERE id=ref; END IF;
 RETURN result;
END $$;
ALTER FUNCTION propose OWNER TO sendly_poster;
ALTER FUNCTION decide_proposal OWNER TO sendly_poster;
ALTER FUNCTION case_step OWNER TO sendly_poster;
REVOKE ALL ON FUNCTION propose,decide_proposal,case_step FROM PUBLIC;
