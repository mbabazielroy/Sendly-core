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
GRANT SELECT ON wallet_balance,receipt TO sendly_app;
GRANT EXECUTE ON FUNCTION post_simulation(uuid,bigint,text,uuid,uuid,uuid,uuid,text,bigint) TO sendly_app;
