-- Pip Studio billing initialization data.
-- Module: 额度和用量模块
-- Source: module-first seed baseline split from the previous monolithic baseline.
-- Boundary: initialization data, dictionaries, default config and built-in seeds only.

BEGIN;

INSERT INTO tb_quota_wallet (
    f_id, f_workspace_id, f_wallet_type, f_currency, f_balance_units,
    f_reserved_units, f_consumed_units, f_status, f_meta_json, f_create_user_id, f_update_user_id
)
SELECT
    1101000000009001,
    1101000000000101,
    'demo',
    'unit',
    10000,
    0,
    0,
    'active',
    '{"seed":"module-baseline","usage":"demo_only"}',
    1101000000000001,
    1101000000000001
WHERE NOT EXISTS (SELECT 1 FROM tb_quota_wallet WHERE f_id = 1101000000009001);


COMMIT;
