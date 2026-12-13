CREATE TABLE reconciliation_run(
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(), actor uuid REFERENCES member,
 started timestamptz NOT NULL DEFAULT clock_timestamp(), finished timestamptz,
 status text NOT NULL DEFAULT 'RUNNING' CHECK(status IN ('RUNNING','CLEAN','DISCREPANCY','FAILED','INTERRUPTED')),
 examined bigint, findings bigint
);
CREATE INDEX run_history ON reconciliation_run(started DESC);
CREATE TABLE finding(
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(), run_id uuid NOT NULL REFERENCES reconciliation_run,
 problem text NOT NULL, severity text NOT NULL, journal_id uuid, account_id uuid, currency text
);
CREATE INDEX finding_run ON finding(run_id);
CREATE TABLE investigation(
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(), finding_id uuid NOT NULL REFERENCES finding,
 actor uuid NOT NULL REFERENCES member, note text NOT NULL CHECK(length(btrim(note)) BETWEEN 1 AND 500),
 created_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE TRIGGER fixed_investigation BEFORE UPDATE OR DELETE ON investigation FOR EACH ROW EXECUTE FUNCTION reject_change();
CREATE INDEX event_target ON security_event(target,request_id);
GRANT SELECT ON security_event TO sendly_poster;
GRANT SELECT,INSERT,UPDATE ON reconciliation_run TO sendly_poster;
GRANT SELECT,INSERT ON finding,investigation TO sendly_poster;

CREATE VIEW accounting_fault AS
 WITH lines AS (
 SELECT j.id,j.currency,j.category,j.amount,j.source,j.destination,j.original,
   count(p.id) n,sum(p.signed_minor) net,
   bool_and(p.currency=j.currency AND a.currency=j.currency) consistent,
   count(*) FILTER(WHERE p.signed_minor=j.amount AND
     ((j.category='FUND' AND a.platform_code='SIM_RESERVE') OR a.wallet_id=j.source)) debits,
   count(*) FILTER(WHERE p.signed_minor=-j.amount AND a.wallet_id=j.destination) credits
 FROM journal j LEFT JOIN posting p ON p.journal_id=j.id LEFT JOIN ledger_account a ON a.id=p.account_id GROUP BY j.id
 ), totals AS (
   SELECT a.currency,sum(p.signed_minor) FILTER(WHERE a.classification='LIABILITY') liability,
          sum(p.signed_minor) FILTER(WHERE a.platform_code='SIM_RESERVE') reserve
   FROM ledger_account a JOIN posting p ON p.account_id=a.id GROUP BY a.currency
 ), gross AS (
   SELECT j.*,sum(amount) OVER (PARTITION BY currency ORDER BY posted_at,id) total,
    sum(amount) OVER (PARTITION BY currency,(posted_at AT TIME ZONE 'UTC')::date ORDER BY posted_at,id) daily,
    sum(amount) OVER (PARTITION BY currency,destination ORDER BY posted_at,id) customer,
    sum(amount) OVER (PARTITION BY currency,actor ORDER BY posted_at,id) issuer
   FROM journal j WHERE category='FUND'
 )
 SELECT 'JOURNAL_SHAPE'::text problem,'CRITICAL'::text severity,id journal_id,NULL::uuid account_id,currency
 FROM lines WHERE n<>2 OR (category<>'REVERSAL' AND (debits<>1 OR credits<>1))
 UNION ALL SELECT 'IMBALANCE','CRITICAL',journal_id,NULL,currency FROM posting GROUP BY journal_id,currency HAVING sum(signed_minor)<>0
 UNION ALL SELECT 'CURRENCY','CRITICAL',id,NULL,currency FROM lines WHERE NOT consistent
 UNION ALL SELECT 'CLASSIFICATION','CRITICAL',NULL,id,currency FROM ledger_account WHERE
  (wallet_id IS NOT NULL AND classification<>'LIABILITY') OR (platform_code='SIM_RESERVE' AND classification<>'ASSET')
 UNION ALL SELECT 'CUSTOMER_BALANCE','CRITICAL',NULL,a.id,w.currency_code FROM wallet w
  LEFT JOIN wallet_balance v ON v.id=w.id LEFT JOIN ledger_account a ON a.wallet_id=w.id
  WHERE v.id IS NULL OR v.balance NOT BETWEEN 0 AND 9223372036854775807
 UNION ALL SELECT 'RESERVE','CRITICAL',NULL,NULL,currency FROM totals WHERE reserve IS DISTINCT FROM -liability
 UNION ALL SELECT 'COMPENSATION','CRITICAL',r.id,NULL,r.currency FROM journal r
   LEFT JOIN journal o ON o.id=r.original LEFT JOIN recovery_case c ON c.id=r.recovery
   WHERE r.category='REVERSAL' AND (o.id IS NULL OR o.original IS NOT NULL OR c.original IS DISTINCT FROM o.id
    OR c.resolution IS DISTINCT FROM r.id OR c.checker IS DISTINCT FROM r.actor OR c.maker=c.checker
    OR c.state NOT IN ('EXECUTED','CLOSED') OR c.execution_key IS DISTINCT FROM r.client_key
    OR (o.source,o.destination,o.currency,o.amount) IS DISTINCT FROM (r.source,r.destination,r.currency,r.amount)
    OR NOT EXISTS(SELECT FROM case_event e WHERE e.case_id=c.id AND e.action='APPROVE' AND e.actor=c.checker)
    OR (SELECT count(*) FROM posting p JOIN posting q ON p.account_id=q.account_id AND p.signed_minor::numeric= -q.signed_minor::numeric
        WHERE p.journal_id=r.id AND q.journal_id=o.id)<>2)
 UNION ALL SELECT 'DUPLICATE_REVERSAL','CRITICAL',original,NULL,NULL FROM journal
    WHERE original IS NOT NULL GROUP BY original HAVING count(*)>1
 UNION ALL SELECT 'AUDIT_LINK','CRITICAL',j.id,NULL,j.currency FROM journal j
    WHERE (SELECT count(*) FROM security_event e WHERE e.target=j.id AND e.action IN ('FUND','TRANSFER','REVERSAL'))<>1
    OR NOT EXISTS(SELECT FROM security_event e WHERE e.target=j.id AND e.request_id=j.request_id AND e.actor=j.actor AND e.action=j.category)
 UNION ALL SELECT 'BUDGET','CRITICAL',g.id,NULL,g.currency FROM gross g LEFT JOIN issuance_policy p ON p.version=g.policy_version
    WHERE (g.policy_version IS NOT NULL AND (g.total>p.gross OR g.daily>p.daily OR g.customer>p.customer OR g.issuer>p.issuer
      OR p.currency IS DISTINCT FROM g.currency))
      OR (g.policy_version IS NULL AND g.posted_at>=(SELECT min(created_at) FROM issuance_policy WHERE currency=g.currency));
GRANT SELECT ON accounting_fault TO sendly_poster;

-- One transaction-scoped advisory lock spans the durable RUNNING record and the scan.
CREATE FUNCTION begin_scan(who uuid,rev bigint) RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER
SET search_path=pg_catalog,public,pg_temp AS $$
DECLARE result uuid;
BEGIN
 IF who IS NOT NULL THEN PERFORM check_operator(who,rev); END IF;
 UPDATE reconciliation_run SET status='INTERRUPTED',finished=clock_timestamp() WHERE status='RUNNING';
 INSERT INTO reconciliation_run(actor) VALUES(who) RETURNING id INTO result;
 RETURN result;
END $$;

CREATE FUNCTION finish_scan(ref uuid,failed boolean) RETURNS bigint LANGUAGE plpgsql SECURITY DEFINER
SET search_path=pg_catalog,public,pg_temp AS $$
DECLARE n bigint; total bigint;
BEGIN
 PERFORM id FROM reconciliation_run WHERE id=ref AND status='RUNNING' FOR UPDATE;
 IF NOT FOUND THEN RAISE EXCEPTION 'Invalid run' USING ERRCODE='P4002'; END IF;
 IF failed THEN
   UPDATE reconciliation_run SET status='FAILED',finished=clock_timestamp() WHERE id=ref;
   RETURN -1;
 END IF;
 -- This one statement supplies one MVCC snapshot for all checks and counts.
 WITH problems AS (
   INSERT INTO finding(run_id,problem,severity,journal_id,account_id,currency)
   SELECT ref,problem,severity,journal_id,account_id,currency FROM accounting_fault RETURNING id
 )
 SELECT count(*),(SELECT count(*) FROM journal)+(SELECT count(*) FROM ledger_account)+(SELECT count(*) FROM posting)
 INTO n,total FROM problems;
 IF n>0 THEN
   UPDATE financial_gate SET mode='READ_ONLY',changed_at=clock_timestamp();
   INSERT INTO control_event(action,reason,request_id) VALUES('READ_ONLY','Critical reconciliation discrepancy',ref);
 END IF;
 UPDATE reconciliation_run SET status=CASE WHEN n>0 THEN 'DISCREPANCY' ELSE 'CLEAN' END,
   examined=total,findings=n,finished=clock_timestamp() WHERE id=ref;
 RETURN n;
END $$;

CREATE FUNCTION operational_control(who uuid,rev bigint,req uuid,desired text,why text,issue uuid)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,public,pg_temp AS $$
DECLARE g financial_gate%ROWTYPE;
BEGIN
 SELECT * INTO STRICT g FROM financial_gate FOR UPDATE;
 PERFORM check_operator(who,rev);
 IF length(btrim(why)) NOT BETWEEN 1 AND 500 OR why IS NULL THEN RAISE EXCEPTION 'Note required' USING ERRCODE='P3001'; END IF;
 IF desired='INVESTIGATE' THEN
   INSERT INTO investigation(finding_id,actor,note) VALUES(issue,who,why);
 ELSE
   IF desired NOT IN ('NORMAL','RESTRICTED','READ_ONLY') OR desired=g.mode THEN
      RAISE EXCEPTION 'Invalid mode' USING ERRCODE='P4002'; END IF;
   IF (g.mode='READ_ONLY' OR desired='NORMAL') AND NOT EXISTS
      (SELECT FROM reconciliation_run WHERE started>g.changed_at AND status='CLEAN') THEN
     RAISE EXCEPTION 'Clean check required' USING ERRCODE='P4003'; END IF;
   UPDATE financial_gate SET mode=desired,changed_at=clock_timestamp();
 END IF;
 INSERT INTO control_event(actor,action,reason,request_id) VALUES(who,desired,why,req);
END $$;
ALTER FUNCTION begin_scan OWNER TO sendly_poster;
ALTER FUNCTION finish_scan OWNER TO sendly_poster;
ALTER FUNCTION operational_control OWNER TO sendly_poster;
REVOKE ALL ON FUNCTION begin_scan,finish_scan,operational_control FROM PUBLIC;
