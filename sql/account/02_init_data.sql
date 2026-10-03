-- Pip Studio account initialization data.
-- Module: 账号和发布偏好模块
-- Source: module-first seed baseline split from the previous monolithic baseline.
-- Boundary: initialization data, dictionaries, default config and built-in seeds only.

BEGIN;

-- 新目录仅登记真实平台身份和待验证场景，不激活新发布链路，不覆盖已有配置。
INSERT INTO tb_social_platform (
    f_id, f_platform_key, f_name, f_catalog_stage, f_status, f_allow_add_account, f_allow_prepare, f_allow_submit
) VALUES (
    1101000000002001, 'wechat_mp', '微信公众号', 'recordable', 'active', true, false, false
) ON CONFLICT (f_platform_key) DO NOTHING;

INSERT INTO tb_platform_scene (
    f_id, f_platform_key, f_scene_key, f_name, f_content_type, f_presentation_subtype,
    f_delivery_mode, f_delivery_action, f_current_rule_bundle_id, f_next_version_no, f_disabled
) VALUES
    (1101000000002011, 'wechat_mp', 'wechat_mp.article.draft', '公众号文章草稿',
     'article', 'richArticle', 'serverApi', 'saveDraft', NULL, 1, true),
    (1101000000002012, 'wechat_mp', 'wechat_mp.newspic.draft', '公众号贴图草稿',
     'image', 'imageGallery', 'serverApi', 'saveDraft', NULL, 1, true)
ON CONFLICT (f_scene_key) DO NOTHING;

-- 平台应用只登记受控引用，默认保持停用；真实应用凭据和授权由受控维护链路完成。
INSERT INTO tb_platform_application (
    f_id, f_platform_key, f_application_key, f_application_name, f_credential_ref,
    f_auth_type, f_scopes_json, f_callback_policy, f_token_refresh_policy,
    f_revoke_policy, f_external_identity_mapping_json, f_app_version, f_status,
    f_disabled_reason, f_create_user_id, f_update_user_id
)
SELECT
    1101000000002051, 'wechat_mp', 'wechat_mp_default', '微信公众号默认接入应用',
    'env:WECHAT_MP_DEMO_CREDENTIAL', 'appCredential', '[]', NULL, NULL, NULL,
    '{"externalAccountId":"externalAccountId"}', NULL, 'disabled',
    '示例应用仅用于结构验证，未完成真实平台应用审核与授权', 1101000000000001, 1101000000000001
WHERE NOT EXISTS (
    SELECT 1 FROM tb_platform_application
    WHERE f_platform_key = 'wechat_mp' AND f_application_key = 'wechat_mp_default'
);

-- 默认资源只描述两个已存在微信场景的交付边界，不激活场景规则。
INSERT INTO tb_platform_media_policy (
    f_id, f_scene_key, f_rule_bundle_id, f_role, f_mime_types_json,
    f_container_types_json, f_codecs_json, f_min_count, f_max_count,
    f_acquisition_mode, f_processing_policy_json, f_rights_policy_json,
    f_status, f_create_user_id, f_update_user_id
)
SELECT
    seed.id, seed.scene_key, NULL, seed.role, seed.mime_types::jsonb,
    '[]'::jsonb, '[]'::jsonb, seed.min_count, seed.max_count,
    'platformUpload', '{}'::jsonb, '{}'::jsonb, 'active',
    1101000000000001, 1101000000000001
FROM (
    VALUES
        (1101000000002301::bigint, 'wechat_mp.article.draft', 'cover', '["image/jpeg","image/png"]', 0, 1),
        (1101000000002302::bigint, 'wechat_mp.article.draft', 'inlineImages', '["image/jpeg","image/png"]', 0, 20),
        (1101000000002303::bigint, 'wechat_mp.newspic.draft', 'images', '["image/jpeg","image/png"]', 1, 20)
) AS seed(id, scene_key, role, mime_types, min_count, max_count)
WHERE NOT EXISTS (
    SELECT 1 FROM tb_platform_media_policy existing
    WHERE existing.f_scene_key = seed.scene_key
      AND existing.f_rule_bundle_id IS NULL
      AND existing.f_role = seed.role
);

INSERT INTO tb_platform_style_template (
    f_id, f_platform_key, f_scene_key, f_content_type, f_template_key,
    f_template_version, f_schema_json, f_preview_json, f_adapter_key,
    f_min_adapter_version, f_max_adapter_version, f_status,
    f_create_user_id, f_update_user_id
)
SELECT
    seed.id, 'wechat_mp', seed.scene_key, seed.content_type, 'professional-clean',
    1, seed.schema_json::jsonb, seed.preview_json::jsonb, 'wechat_mp_draft_adapter',
    1, 1, 'draft', 1101000000000001, 1101000000000001
FROM (
    VALUES
        (1101000000002351::bigint, 'wechat_mp.article.draft', 'article',
         '{"allowedBlocks":["heading","paragraph","quote","list","image","link"],"externalScripts":false}',
         '{"notes":["微信公众号文章样式预览，不代表平台最终渲染"]}'),
        (1101000000002352::bigint, 'wechat_mp.newspic.draft', 'image',
         '{"allowedBlocks":["title","caption","image"],"externalScripts":false}',
         '{"notes":["微信公众号图集样式预览，不代表平台最终渲染"]}')
) AS seed(id, scene_key, content_type, schema_json, preview_json)
WHERE NOT EXISTS (
    SELECT 1 FROM tb_platform_style_template existing
    WHERE existing.f_scene_key = seed.scene_key
      AND existing.f_template_key = 'professional-clean'
      AND existing.f_template_version = 1
);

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
