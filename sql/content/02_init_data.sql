-- Pip Studio content initialization data.
-- Module: 内容资产模块
-- Source: module-first baseline split from the previous monolithic baseline.
-- Boundary: initialization data, compatibility data repair and built-in seeds only.

BEGIN;

-- 将历史正文、结构化载荷和封面中的完整公开 URL 收敛为稳定对象 Key。
-- 该修复保持幂等，只处理仍包含旧式 /pipfile/ 公共 URL 的数据。
UPDATE tb_article
SET f_source_payload_json = regexp_replace(
        f_source_payload_json,
        $re$https?://[^/"'[:space:]<>]+/([^/"'[:space:]<>]+/)*(pipfile/[^"'[:space:]<>)?#]+)([?#][^"'[:space:]<>)]*)?$re$,
        $replacement$\2$replacement$,
        'g'
    ),
    f_html_content = regexp_replace(
        f_html_content,
        $re$https?://[^/"'[:space:]<>]+/([^/"'[:space:]<>]+/)*(pipfile/[^"'[:space:]<>)?#]+)([?#][^"'[:space:]<>)]*)?$re$,
        $replacement$\2$replacement$,
        'g'
    ),
    f_cover_image_path = regexp_replace(
        f_cover_image_path,
        $re$https?://[^/"'[:space:]<>]+/([^/"'[:space:]<>]+/)*(pipfile/[^"'[:space:]<>)?#]+)([?#][^"'[:space:]<>)]*)?$re$,
        $replacement$\2$replacement$,
        'g'
    )
WHERE COALESCE(f_source_payload_json, '') LIKE '%/pipfile/%'
   OR COALESCE(f_html_content, '') LIKE '%/pipfile/%'
   OR COALESCE(f_cover_image_path, '') LIKE '%/pipfile/%';

UPDATE tb_article_version
SET f_markdown_content = regexp_replace(
        f_markdown_content,
        $re$https?://[^/"'[:space:]<>]+/([^/"'[:space:]<>]+/)*(pipfile/[^"'[:space:]<>)?#]+)([?#][^"'[:space:]<>)]*)?$re$,
        $replacement$\2$replacement$,
        'g'
    )
WHERE COALESCE(f_markdown_content, '') LIKE '%/pipfile/%';

UPDATE tb_content_item
SET f_source_json = regexp_replace(
        f_source_json,
        $re$https?://[^/"'[:space:]<>]+/([^/"'[:space:]<>]+/)*(pipfile/[^"'[:space:]<>)?#]+)([?#][^"'[:space:]<>)]*)?$re$,
        $replacement$\2$replacement$,
        'g'
    ),
    f_meta_json = regexp_replace(
        f_meta_json,
        $re$https?://[^/"'[:space:]<>]+/([^/"'[:space:]<>]+/)*(pipfile/[^"'[:space:]<>)?#]+)([?#][^"'[:space:]<>)]*)?$re$,
        $replacement$\2$replacement$,
        'g'
    )
WHERE COALESCE(f_source_json, '') LIKE '%/pipfile/%'
   OR COALESCE(f_meta_json, '') LIKE '%/pipfile/%';

UPDATE tb_content_body
SET f_markdown_content = regexp_replace(
        f_markdown_content,
        $re$https?://[^/"'[:space:]<>]+/([^/"'[:space:]<>]+/)*(pipfile/[^"'[:space:]<>)?#]+)([?#][^"'[:space:]<>)]*)?$re$,
        $replacement$\2$replacement$,
        'g'
    ),
    f_html_content = regexp_replace(
        f_html_content,
        $re$https?://[^/"'[:space:]<>]+/([^/"'[:space:]<>]+/)*(pipfile/[^"'[:space:]<>)?#]+)([?#][^"'[:space:]<>)]*)?$re$,
        $replacement$\2$replacement$,
        'g'
    ),
    f_plan_json = regexp_replace(
        f_plan_json,
        $re$https?://[^/"'[:space:]<>]+/([^/"'[:space:]<>]+/)*(pipfile/[^"'[:space:]<>)?#]+)([?#][^"'[:space:]<>)]*)?$re$,
        $replacement$\2$replacement$,
        'g'
    ),
    f_payload_json = regexp_replace(
        f_payload_json,
        $re$https?://[^/"'[:space:]<>]+/([^/"'[:space:]<>]+/)*(pipfile/[^"'[:space:]<>)?#]+)([?#][^"'[:space:]<>)]*)?$re$,
        $replacement$\2$replacement$,
        'g'
    )
WHERE COALESCE(f_markdown_content, '') LIKE '%/pipfile/%'
   OR COALESCE(f_html_content, '') LIKE '%/pipfile/%'
   OR COALESCE(f_plan_json, '') LIKE '%/pipfile/%'
   OR COALESCE(f_payload_json, '') LIKE '%/pipfile/%';

UPDATE tb_platform_content_variant
SET f_body_json = regexp_replace(
        f_body_json,
        $re$https?://[^/"'[:space:]<>]+/([^/"'[:space:]<>]+/)*(pipfile/[^"'[:space:]<>)?#]+)([?#][^"'[:space:]<>)]*)?$re$,
        $replacement$\2$replacement$,
        'g'
    )
WHERE COALESCE(f_body_json, '') LIKE '%/pipfile/%';

UPDATE tb_content_relation
SET f_relation_json = regexp_replace(
        f_relation_json,
        $re$https?://[^/"'[:space:]<>]+/([^/"'[:space:]<>]+/)*(pipfile/[^"'[:space:]<>)?#]+)([?#][^"'[:space:]<>)]*)?$re$,
        $replacement$\2$replacement$,
        'g'
    )
WHERE COALESCE(f_relation_json, '') LIKE '%/pipfile/%';

INSERT INTO tb_content_item (
    f_id, f_workspace_id, f_platform_account_id, f_content_type, f_title,
    f_summary, f_status, f_source_type, f_source_json, f_last_job_id,
    f_meta_json, f_create_user_id, f_update_user_id
)
SELECT
    1101000000004001,
    1101000000000101,
    1101000000002101,
    'article',
    '我用 Agent 重做了一套自媒体工作流',
    'v1.1 演示文章草稿，用于串通灵感、内容、发布包和任务。',
    'ready_to_publish',
    'topic_idea',
    '{"topicIdeaId":1101000000003301}',
    1101000000007101,
    '{"demoPath":"idea_to_wechat_draft"}',
    1101000000000001,
    1101000000000001
WHERE NOT EXISTS (SELECT 1 FROM tb_content_item WHERE f_id = 1101000000004001);


INSERT INTO tb_content_body (
    f_id, f_workspace_id, f_content_item_id, f_body_type, f_content_format,
    f_title, f_summary, f_markdown_content, f_html_content, f_caption,
    f_tags_json, f_plan_json, f_payload_json, f_version_no, f_status,
    f_create_user_id, f_update_user_id
)
SELECT
    1101000000004101,
    1101000000000101,
    1101000000004001,
    'primary',
    'markdown',
    '我用 Agent 重做了一套自媒体工作流',
    '这是一篇 v1.1 演示草稿。',
    '# 我用 Agent 重做了一套自媒体工作流' || E'\n\n' || '这是一篇 v1.1 演示草稿，用于验证个人 IP Agent SaaS 的核心闭环。',
    '<h1>我用 Agent 重做了一套自媒体工作流</h1><p>这是一篇 v1.1 演示草稿，用于验证个人 IP Agent SaaS 的核心闭环。</p>',
    '',
    '["Agent","个人 IP","自媒体工作流"]',
    '{"outline":["问题","方法","落地路径"]}',
    '{"blocks":[{"type":"heading","text":"我用 Agent 重做了一套自媒体工作流"},{"type":"paragraph","text":"这是一篇 v1.1 演示草稿。"}]}',
    1,
    'active',
    1101000000000001,
    1101000000000001
WHERE NOT EXISTS (SELECT 1 FROM tb_content_body WHERE f_id = 1101000000004101);


INSERT INTO tb_platform_content_variant (
    f_id, f_workspace_id, f_content_item_id, f_platform_account_id, f_platform_key,
    f_variant_type, f_title, f_body_format, f_body_json, f_status,
    f_external_ref_id, f_meta_json, f_create_user_id, f_update_user_id
)
SELECT
    1101000000004201,
    1101000000000101,
    1101000000004001,
    1101000000002101,
    'wechat_mp',
    'wechat_article',
    '我用 Agent 重做了一套自媒体工作流',
    'html',
    '{"title":"我用 Agent 重做了一套自媒体工作流","draftSupported":true,"mediaReady":false}',
    'prepared',
    '',
    '{"seed":"module-baseline"}',
    1101000000000001,
    1101000000000001
WHERE NOT EXISTS (SELECT 1 FROM tb_platform_content_variant WHERE f_id = 1101000000004201);


INSERT INTO tb_article (
    f_id, f_workspace_id, f_user_id, f_account_id, f_title, f_status,
    f_source_type, f_source_payload_json, f_theme_name, f_style_name,
    f_markdown_content, f_html_content, f_summary, f_quality_json,
    f_cover_image_path, f_last_task_id
)
SELECT
    1101000000004301,
    1101000000000101,
    1101000000000001,
    1101000000002101,
    '我用 Agent 重做了一套自媒体工作流',
    'ready_to_publish',
    'topic_idea',
    '{"topicIdeaId":1101000000003301,"contentItemId":1101000000004001}',
    'professional-clean',
    'neutral-workbench',
    '# 我用 Agent 重做了一套自媒体工作流',
    '<h1>我用 Agent 重做了一套自媒体工作流</h1>',
    'v1.1 演示文章草稿。',
    '{"summary":"结构清晰，适合作为演示草稿。","risk":"low"}',
    '',
    1101000000007101
WHERE NOT EXISTS (SELECT 1 FROM tb_article WHERE f_id = 1101000000004301);


INSERT INTO tb_article_version (f_id, f_workspace_id, f_article_id, f_version_no, f_markdown_content)
SELECT
    1101000000004311,
    1101000000000101,
    1101000000004301,
    1,
    '# 我用 Agent 重做了一套自媒体工作流'
WHERE NOT EXISTS (SELECT 1 FROM tb_article_version WHERE f_id = 1101000000004311);


COMMIT;
