-- Pip Studio publish initialization data.
-- Module: 发布包模块
-- Source: module-first seed baseline split from the previous monolithic baseline.
-- Boundary: initialization data, dictionaries, default config and built-in seeds only.

BEGIN;

INSERT INTO tb_publish_package (
    f_id, f_workspace_id, f_content_item_id, f_platform_account_id, f_command_id,
    f_job_id, f_package_type, f_platform_key, f_content_type, f_title,
    f_status, f_idempotency_key, f_package_json, f_policy_snapshot_json,
    f_trace_id, f_meta_json, f_create_user_id, f_update_user_id
)
SELECT
    1101000000006001,
    1101000000000101,
    1101000000004001,
    1101000000002101,
    1101000000007001,
    1101000000007101,
    'wechat_draft',
    'wechat_mp',
    'article',
    '我用 Agent 重做了一套自媒体工作流',
    'prepared',
    'seed-v110-publish-package',
    '{"title":"我用 Agent 重做了一套自媒体工作流","platform":"wechat_mp","draftSupported":true}',
    '{"requiresConfirmation":true,"autoPublish":false}',
    'seed-v110',
    '{"seed":"module-baseline"}',
    1101000000000001,
    1101000000000001
WHERE NOT EXISTS (SELECT 1 FROM tb_publish_package WHERE f_id = 1101000000006001);


INSERT INTO tb_publish_draft (
    f_id, f_workspace_id, f_publish_package_id, f_publish_attempt_id, f_content_item_id,
    f_platform_account_id, f_platform_key, f_draft_type, f_external_draft_id,
    f_external_media_id, f_title, f_status, f_draft_json, f_external_url,
    f_submitted_time, f_expire_time, f_meta_json, f_create_user_id, f_update_user_id
)
SELECT
    1101000000006101,
    1101000000000101,
    1101000000006001,
    NULL,
    1101000000004001,
    1101000000002101,
    'wechat_mp',
    'wechatArticleDraft',
    'seed-wechat-draft-media',
    'seed-wechat-draft-media',
    '我用 Agent 重做了一套自媒体工作流',
    'succeeded',
    '{"media_id":"seed-wechat-draft-media","platform":"wechat_mp","seed":"module-baseline"}',
    '',
    '2026-06-14 09:40:10',
    NULL,
    '{"seed":"module-baseline","source":"init_data"}',
    1101000000000001,
    1101000000000001
WHERE NOT EXISTS (SELECT 1 FROM tb_publish_draft WHERE f_id = 1101000000006101);


COMMIT;
