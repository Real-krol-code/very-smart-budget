ALTER TABLE users
DROP CONSTRAINT IF EXISTS chk_users_role;

ALTER TABLE users
DROP COLUMN role;

ALTER TABLE bank_connections
    ADD COLUMN external_user_id VARCHAR(255);

ALTER TABLE bank_connections
    ADD CONSTRAINT chk_bank_connections_external_user
        CHECK (
            external_user_id IS NULL
                OR BTRIM(external_user_id) <> ''
            );