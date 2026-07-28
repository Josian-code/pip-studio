-- Pip Studio account initialization data.
-- Module: 账号和发布偏好模块
-- Source: module-first seed baseline split from the previous monolithic baseline.
-- Boundary: initialization data, dictionaries, default config and built-in seeds only.

BEGIN;

INSERT INTO tb_platform_account (
    f_id, f_workspace_id, f_platform_key, f_account_name, f_display_name,
    f_external_account_id, f_author_name, f_auth_status, f_credential_ref,
    f_active, f_status, f_meta_json, f_create_user_id, f_update_user_id
)
SELECT
    1101000000002101,
    1101000000000101,
    'wechat_mp',
    '演示公众号',
    'Pip Studio 演示号',
    'demo-wechat-account',
    'Pip Studio',
    'unconfigured',
    'env:WECHAT_MP_DEMO_CREDENTIAL',
    true,
    'active',
    '{"seed":"module-baseline","platformLabel":"微信公众号","draftSupported":true}',
    1101000000000001,
    1101000000000001
WHERE NOT EXISTS (SELECT 1 FROM tb_platform_account WHERE f_id = 1101000000002101);


INSERT INTO tb_workspace_credential (
    f_id, f_workspace_id, f_credential_ref, f_credential_type, f_credential_name,
    f_secret_value, f_status, f_meta_json, f_create_user_id, f_update_user_id
)
SELECT
    1101000000002151,
    1101000000000101,
    'env:WECHAT_MP_DEMO_CREDENTIAL',
    'wechat_mp_secret',
    '演示公众号凭据引用',
    'placeholder_ref_only',
    'inactive',
    '{"seed":"module-baseline","secret":"placeholder_ref_only"}',
    1101000000000001,
    1101000000000001
WHERE NOT EXISTS (SELECT 1 FROM tb_workspace_credential WHERE f_id = 1101000000002151);


INSERT INTO tb_account_profile (
    f_id, f_workspace_id, f_platform_account_id, f_ip_positioning, f_domain,
    f_content_columns_json, f_target_audience, f_persona, f_writing_style,
    f_visual_style, f_constraint_json, f_meta_json, f_create_user_id, f_update_user_id
)
SELECT
    1101000000002201,
    1101000000000101,
    1101000000002101,
    '把复杂 AI 工具拆成普通人可执行的效率方法',
    'AI 工具与个人效率',
    '["AI 工具测评","Agent 工作流","自媒体效率","个人知识管理"]',
    '想用 AI 提升表达、工作流和内容产出的普通用户',
    'industry-observer',
    '克制、结构化、少夸张，多给操作步骤',
    '苹果级中性工作台、黑白灰、少量系统蓝',
    '{"avoid":["过度营销","空泛口号","未经验证的收益承诺"]}',
    '{"tone":"clear and pragmatic","defaultTheme":"professional-clean"}',
    1101000000000001,
    1101000000000001
WHERE NOT EXISTS (SELECT 1 FROM tb_account_profile WHERE f_id = 1101000000002201);


INSERT INTO tb_publish_preference (
    f_id, f_workspace_id, f_platform_account_id, f_publish_mode, f_frequency_rule,
    f_auto_publish_enabled, f_require_confirmation, f_risk_rule_json, f_time_window_json,
    f_meta_json, f_create_user_id, f_update_user_id
)
SELECT
    1101000000002401,
    1101000000000101,
    1101000000002101,
    'wechat_draft',
    'weekly:3',
    false,
    true,
    '{"highCostRequiresCommand":true,"draftSubmitRequiresJob":true}',
    '{"preferred":["09:00-11:00","20:00-22:00"]}',
    '{}',
    1101000000000001,
    1101000000000001
WHERE NOT EXISTS (SELECT 1 FROM tb_publish_preference WHERE f_id = 1101000000002401);


COMMIT;
