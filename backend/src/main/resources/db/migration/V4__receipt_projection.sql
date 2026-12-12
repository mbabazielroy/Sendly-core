-- Deferred triggers run at commit, after the caller has left post_simulation.
-- Keep the underlying posting table and client keys out of runtime read grants.
ALTER FUNCTION validate_journal() SECURITY DEFINER;
ALTER FUNCTION validate_journal() OWNER TO sendly_poster;
REVOKE ALL ON FUNCTION validate_journal() FROM PUBLIC;
CREATE VIEW receipt AS
  SELECT id,actor,category,source,destination,currency,amount,posted_at,request_id FROM journal;
