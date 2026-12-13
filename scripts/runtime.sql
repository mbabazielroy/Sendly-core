-- Execute as the development database owner after migration.
SELECT 'CREATE ROLE sendly_app LOGIN' WHERE NOT EXISTS
 (SELECT FROM pg_roles WHERE rolname = 'sendly_app') \gexec
\password sendly_app
GRANT USAGE ON SCHEMA public TO sendly_app;
GRANT SELECT ON member, currency, wallet TO sendly_app;
GRANT INSERT (email,password_hash), UPDATE (password_hash,status,revision) ON member TO sendly_app;
GRANT INSERT (owner_id,currency_code), UPDATE (status) ON wallet TO sendly_app;
GRANT INSERT ON security_event TO sendly_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON auth_window TO sendly_app;
REVOKE ALL ON journal,posting,ledger_account FROM sendly_app;
GRANT SELECT ON wallet_balance,receipt TO sendly_app;
GRANT EXECUTE ON FUNCTION post_simulation(uuid,bigint,text,uuid,uuid,uuid,uuid,text,bigint) TO sendly_app;
DO $$
BEGIN
 IF EXISTS(SELECT FROM (VALUES ('journal'),('posting'),('ledger_account')) AS t(name)
     WHERE has_table_privilege('sendly_app',name,'INSERT,UPDATE,DELETE,TRUNCATE'))
   OR pg_has_role('sendly_app','sendly_poster','MEMBER')
   OR has_schema_privilege('sendly_app','public','CREATE')
 THEN RAISE EXCEPTION 'Unsafe application grants'; END IF;
END $$;
-- Exercise the real privilege boundary without changing a single row.
BEGIN;
SET LOCAL ROLE sendly_app;
DO $$
BEGIN
 BEGIN
   DELETE FROM posting WHERE false;
   RAISE EXCEPTION 'Unexpected posting delete permission';
 EXCEPTION WHEN insufficient_privilege THEN NULL;
 END;
 BEGIN
   UPDATE posting SET signed_minor=1 WHERE false;
   RAISE EXCEPTION 'Unexpected posting update permission';
 EXCEPTION WHEN insufficient_privilege THEN NULL;
 END;
END $$;
ROLLBACK;
REVOKE ALL ON financial_gate,control_event,recovery_case,case_event,usage_report,issuance_policy,issuance_lock,
 reconciliation_run,finding,investigation FROM sendly_app;
GRANT SELECT ON financial_gate,control_event,recovery_case,case_event,usage_report,issuance_policy,
 reconciliation_run,finding,investigation TO sendly_app;
GRANT EXECUTE ON FUNCTION begin_scan,finish_scan,case_step,execute_recovery,propose,decide_proposal,review_risk TO sendly_app;
DO $$
BEGIN
 IF EXISTS(SELECT FROM unnest(ARRAY['financial_gate','control_event','recovery_case','case_event',
   'issuance_policy','issuance_lock','reconciliation_run','finding','investigation']) t(name)
   WHERE has_table_privilege('sendly_app',name,'INSERT,UPDATE,DELETE,TRUNCATE'))
 THEN RAISE EXCEPTION 'Unsafe recovery grants'; END IF;
END $$;
GRANT SELECT ON proposal,proposal_result,risk_status,risk_event,spendable TO sendly_app;
DO $$ BEGIN
 IF EXISTS(SELECT FROM pg_proc WHERE proname IN ('post_checked','compensate','advance_case','operational_control','set_budget','request_threshold','approve_threshold') AND has_function_privilege('sendly_app',oid,'EXECUTE'))
 OR has_column_privilege('sendly_app','member','scopes','UPDATE')
 THEN RAISE EXCEPTION 'Unsafe governance permissions'; END IF;
END $$;
