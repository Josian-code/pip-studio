-- Pip Studio audit initialization data.
-- Module: 审计模块
-- Source: module-first seed baseline split from the previous monolithic baseline.
-- Boundary: initialization data, dictionaries, default config and built-in seeds only.

BEGIN;

INSERT INTO tb_audit_log (
    f_id, f_workspace_id, f_operator_user_id, f_request_source, f_resource_type,
    f_resource_id, f_action, f_result, f_code, f_trace_id, f_command_id,
    f_job_id, f_summary_json, f_status, f_create_user_id, f_update_user_id
)
SELECT
    1101000000011001,
    1101000000000101,
    1101000000000001,
    'seed',
    'workspace',
    1101000000000101,
    'v110.seed.initialized',
    'success',
    'OK',
    'seed-v110',
    1101000000007001,
    1101000000007101,
    '{"message":"module SQL baseline initialized"}',
    'active',
    1101000000000001,
    1101000000000001
WHERE NOT EXISTS (SELECT 1 FROM tb_audit_log WHERE f_id = 1101000000011001);

COMMIT;

COMMIT;
