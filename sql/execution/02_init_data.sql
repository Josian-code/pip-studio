-- Pip Studio execution initialization data.
-- Module: Command 和 Job 执行模块
-- Source: module-first seed baseline split from the previous monolithic baseline.
-- Boundary: initialization data, dictionaries, default config and built-in seeds only.

BEGIN;

INSERT INTO tb_command_request (
    f_id, f_workspace_id, f_operator_user_id, f_active_platform_account_id,
    f_command_type, f_command_source, f_idempotency_key, f_status, f_risk_level,
    f_requires_confirmation, f_confirmed_time, f_request_json, f_policy_snapshot_json,
    f_result_json, f_trace_id, f_meta_json, f_create_user_id, f_update_user_id
)
SELECT
    1101000000007001,
    1101000000000101,
    1101000000000001,
    1101000000002101,
    'publish.prepare_package',
    'seed',
    'seed-v110-command',
    'completed',
    'low',
    false,
    CURRENT_TIMESTAMP,
    '{"action":"prepare wechat draft package"}',
    '{"requiresConfirmation":true}',
    '{"status":"prepared","publishPackageId":1101000000006001}',
    'seed-v110',
    '{"seed":"module-baseline"}',
    1101000000000001,
    1101000000000001
WHERE NOT EXISTS (SELECT 1 FROM tb_command_request WHERE f_id = 1101000000007001);


INSERT INTO tb_job (
    f_id, f_workspace_id, f_command_id, f_job_key, f_trace_id, f_user_id,
    f_account_id, f_article_id, f_type, f_status, f_input_json, f_output_json,
    f_message, f_attempts, f_max_attempts, f_timeout_seconds, f_cancel_requested,
    f_started_at, f_finished_at, f_worker_id
)
SELECT
    1101000000007101,
    1101000000000101,
    1101000000007001,
    'seed-v110-package-job',
    'seed-v110',
    1101000000000001,
    1101000000002101,
    1101000000004301,
    'publish.prepare_package',
    'completed',
    '{"publishPackageId":1101000000006001}',
    '{"status":"prepared","artifactCount":1}',
    '发布包准备完成',
    1,
    1,
    300,
    false,
    '2026-06-14 09:40:00',
    '2026-06-14 09:40:10',
    'seed'
WHERE NOT EXISTS (SELECT 1 FROM tb_job WHERE f_id = 1101000000007101);


INSERT INTO tb_job_event (
    f_id, f_workspace_id, f_command_id, f_job_id, f_event_seq, f_type,
    f_stage, f_message, f_payload_json, f_visibility,
    f_trace_id, f_status, f_create_user_id, f_update_user_id
)
SELECT *
FROM (
    VALUES
        (1101000000007201::bigint, 1101000000000101::bigint, 1101000000007001::bigint, 1101000000007101::bigint, 1::bigint, 'job.started', 'started', '发布包准备任务开始', '{"progress":10}', 'user', 'seed-v110', 'active', 1101000000000001::bigint, 1101000000000001::bigint),
        (1101000000007202::bigint, 1101000000000101::bigint, 1101000000007001::bigint, 1101000000007101::bigint, 2::bigint, 'job.finished', 'prepared', '发布包准备完成', '{"progress":100}', 'user', 'seed-v110', 'active', 1101000000000001::bigint, 1101000000000001::bigint)
) AS seed(
    f_id, f_workspace_id, f_command_id, f_job_id, f_event_seq, f_type,
    f_stage, f_message, f_payload_json, f_visibility,
    f_trace_id, f_status, f_create_user_id, f_update_user_id
)
WHERE NOT EXISTS (SELECT 1 FROM tb_job_event e WHERE e.f_id = seed.f_id);


INSERT INTO tb_job_artifact (
    f_id, f_workspace_id, f_command_id, f_job_id, f_artifact_type, f_artifact_name,
    f_storage_kind, f_storage_key, f_content_type, f_payload_json, f_summary_json,
    f_status, f_create_user_id, f_update_user_id
)
SELECT
    1101000000007301,
    1101000000000101,
    1101000000007001,
    1101000000007101,
    'publish_package',
    '微信草稿发布包',
    'database',
    'tb_publish_package:1101000000006001',
    'application/json',
    '{"publishPackageId":1101000000006001}',
    '{"title":"我用 Agent 重做了一套自媒体工作流","platform":"wechat_mp"}',
    'active',
    1101000000000001,
    1101000000000001
WHERE NOT EXISTS (SELECT 1 FROM tb_job_artifact WHERE f_id = 1101000000007301);


COMMIT;
