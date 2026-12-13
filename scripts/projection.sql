-- Disposable evaluation only. No application grant or admission dependency.
CREATE TABLE candidate(account uuid PRIMARY KEY REFERENCES ledger_account,
 total numeric NOT NULL,version bigint NOT NULL CHECK(version>0));
CREATE FUNCTION accumulate_line() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 INSERT INTO candidate VALUES(NEW.account_id,NEW.signed_minor,1)
 ON CONFLICT(account) DO UPDATE SET total=candidate.total+excluded.total,version=candidate.version+1;
 RETURN NEW;
END $$;
CREATE TRIGGER project AFTER INSERT ON posting FOR EACH ROW EXECUTE FUNCTION accumulate_line();
CREATE VIEW drift AS
 SELECT coalesce(account,account_id) account FROM candidate FULL JOIN
 (SELECT account_id,sum(signed_minor) amount,count(*) n FROM posting GROUP BY account_id) p
 ON account=account_id WHERE (total,version) IS DISTINCT FROM (amount,n);
GRANT SELECT,INSERT,UPDATE ON candidate TO sendly_poster;
