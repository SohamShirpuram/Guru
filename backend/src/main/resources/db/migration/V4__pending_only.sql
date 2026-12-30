-- Only the trusted schema owner can provision verified or active identities.
-- Step 2 application writes are limited to pending claims and creation events.
DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='municipal_app') THEN
        REVOKE UPDATE (status,version) ON foundation.users FROM municipal_app;
        REVOKE INSERT ON foundation.users, foundation.user_contacts, foundation.account_status_history FROM municipal_app;
        GRANT INSERT (id,version,status,credential_version) ON foundation.users TO municipal_app;
        GRANT INSERT (id,version,user_id,kind,identifier,display_value,expires_at) ON foundation.user_contacts TO municipal_app;
        GRANT INSERT (id,version,user_id,actor_id,previous_status,new_status,reason_code)
            ON foundation.account_status_history TO municipal_app;
    END IF;
END;
$$;

ALTER TABLE foundation.users ENABLE ROW LEVEL SECURITY;
CREATE POLICY read_users ON foundation.users FOR SELECT USING (true);
CREATE POLICY start_pending ON foundation.users FOR INSERT
    WITH CHECK (status='PENDING_ACTIVATION' AND credential_version=0 AND version=0);

ALTER TABLE foundation.account_status_history ENABLE ROW LEVEL SECURITY;
CREATE POLICY read_history ON foundation.account_status_history FOR SELECT USING (true);
CREATE POLICY first_event ON foundation.account_status_history FOR INSERT
    WITH CHECK (new_status='PENDING_ACTIVATION' AND previous_status IS NULL AND actor_id IS NULL
        AND reason_code='CREATED' AND version=0);
CREATE UNIQUE INDEX one_initial_status ON foundation.account_status_history(user_id)
    WHERE previous_status IS NULL;
