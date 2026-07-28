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


INSERT INTO tb_usage_record (
    f_id, f_workspace_id, f_command_id, f_job_id, f_usage_category, f_usage_type,
    f_provider, f_model_name, f_unit, f_quantity, f_estimated_cost_units,
    f_actual_cost_units, f_source, f_payload_json, f_trace_id, f_status,
    f_create_user_id, f_update_user_id
)
SELECT
    1101000000009101,
    1101000000000101,
    1101000000007001,
    1101000000007101,
    'execution',
    'publish.prepare_package',
    'system_seed',
    'none',
    'unit',
    1,
    0,
    0,
    'seed',
    '{"seed":"module-baseline"}',
    'seed-v110',
    'recorded',
    1101000000000001,
    1101000000000001
WHERE NOT EXISTS (SELECT 1 FROM tb_usage_record WHERE f_id = 1101000000009101);


COMMIT;
