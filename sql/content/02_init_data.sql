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

COMMIT;
