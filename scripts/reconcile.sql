-- Read-only independent operator inspection using the same reversal-aware rules as scheduled runs.
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;
SELECT * FROM accounting_fault ORDER BY problem,journal_id;
COMMIT;
