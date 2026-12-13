-- Owner-operated diagnostic on a consistent snapshot. Empty result means no listed discrepancy.
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;
WITH lines AS (
 SELECT j.id, j.currency, j.amount, j.source, j.destination, j.category,
        count(p.id) n, sum(p.signed_minor) net,
        count(*) FILTER (WHERE p.signed_minor=j.amount AND
         ((j.category='FUND' AND a.platform_code='SIM_RESERVE') OR a.wallet_id=j.source)) debits,
        count(*) FILTER (WHERE p.signed_minor=-j.amount AND a.wallet_id=j.destination) credits
 FROM journal j LEFT JOIN posting p ON p.journal_id=j.id
 LEFT JOIN ledger_account a ON a.id=p.account_id
 GROUP BY j.id,p.currency
), totals AS (
 SELECT a.currency, sum(p.signed_minor) FILTER (WHERE a.classification='LIABILITY') liability,
        sum(p.signed_minor) FILTER (WHERE a.platform_code='SIM_RESERVE') reserve
 FROM ledger_account a JOIN posting p ON p.account_id=a.id GROUP BY a.currency
)
SELECT 'journal' AS problem,id::text AS reference FROM lines
 WHERE n<>2 OR net<>0 OR debits<>1 OR credits<>1
UNION ALL SELECT 'reserve',currency FROM totals WHERE reserve IS DISTINCT FROM -liability
UNION ALL SELECT 'wallet',w.id::text FROM wallet w LEFT JOIN wallet_balance v ON v.id=w.id
 WHERE v.id IS NULL OR v.balance<0
UNION ALL SELECT 'audit',j.id::text FROM journal j WHERE
  (SELECT count(*) FROM security_event e WHERE e.request_id=j.request_id AND e.target=j.id
   AND e.actor=j.actor AND e.action=j.category)<>1;
COMMIT;
