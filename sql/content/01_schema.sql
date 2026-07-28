-- Pip Studio content schema.
-- Module: 内容资产模块
-- Source: module-first SQL baseline split from the previous monolithic baseline.
-- Boundary: structure, indexes, sequences, functions and database comments only.

BEGIN;

CREATE TABLE IF NOT EXISTS tb_content_item (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_platform_account_id bigint, -- 平台账号 ID
    f_content_type varchar(64), -- 内容类型
    f_title text, -- 标题
    f_summary text, -- 摘要
    f_status varchar(32) DEFAULT 'draft', -- 内容状态
    f_source_type varchar(64), -- 来源类型
    f_source_json text DEFAULT '{}', -- 来源 JSON
    f_last_job_id bigint, -- 最近任务 ID
    f_meta_json text DEFAULT '{}', -- 扩展元数据 JSON
    f_create_user_id bigint DEFAULT 0, -- 创建用户 ID
    f_update_user_id bigint DEFAULT 0, -- 更新用户 ID
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_content_item IS '平台中立内容资产、草稿和作品状态表';
COMMENT ON COLUMN tb_content_item.f_id IS '主键 ID';
COMMENT ON COLUMN tb_content_item.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_content_item.f_platform_account_id IS '平台账号 ID';
COMMENT ON COLUMN tb_content_item.f_content_type IS '内容类型';
COMMENT ON COLUMN tb_content_item.f_title IS '标题';
COMMENT ON COLUMN tb_content_item.f_summary IS '摘要';
COMMENT ON COLUMN tb_content_item.f_status IS '内容状态';
COMMENT ON COLUMN tb_content_item.f_source_type IS '来源类型';
COMMENT ON COLUMN tb_content_item.f_source_json IS '来源 JSON';
COMMENT ON COLUMN tb_content_item.f_last_job_id IS '最近任务 ID';
COMMENT ON COLUMN tb_content_item.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_content_item.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_content_item.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_content_item.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_content_item.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_content_item.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_content_item.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_content_item.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_content_body (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_content_item_id bigint NOT NULL, -- 内容资产 ID
    f_body_type varchar(64), -- 正文类型
    f_content_format varchar(64), -- 正文格式
    f_title text, -- 标题
    f_summary text, -- 摘要
    f_markdown_content text, -- Markdown 正文
    f_html_content text, -- HTML 正文
    f_caption text, -- 贴图文案
    f_tags_json text DEFAULT '[]', -- 标签 JSON
    f_plan_json text DEFAULT '{}', -- 规划 JSON
    f_payload_json text DEFAULT '{}', -- 载荷 JSON
    f_version_no integer NOT NULL DEFAULT 1, -- 内容版本号
    f_status varchar(32) DEFAULT 'draft', -- 正文状态
    f_meta_json text DEFAULT '{}', -- 扩展元数据 JSON
    f_create_user_id bigint DEFAULT 0, -- 创建用户 ID
    f_update_user_id bigint DEFAULT 0, -- 更新用户 ID
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_content_body IS '内容正文、版本正文和结构化内容载荷表';
COMMENT ON COLUMN tb_content_body.f_id IS '主键 ID';
COMMENT ON COLUMN tb_content_body.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_content_body.f_content_item_id IS '内容资产 ID';
COMMENT ON COLUMN tb_content_body.f_body_type IS '正文类型';
COMMENT ON COLUMN tb_content_body.f_content_format IS '正文格式';
COMMENT ON COLUMN tb_content_body.f_title IS '标题';
COMMENT ON COLUMN tb_content_body.f_summary IS '摘要';
COMMENT ON COLUMN tb_content_body.f_markdown_content IS 'Markdown 正文';
COMMENT ON COLUMN tb_content_body.f_html_content IS 'HTML 正文';
COMMENT ON COLUMN tb_content_body.f_caption IS '贴图文案';
COMMENT ON COLUMN tb_content_body.f_tags_json IS '标签 JSON';
COMMENT ON COLUMN tb_content_body.f_plan_json IS '规划 JSON';
COMMENT ON COLUMN tb_content_body.f_payload_json IS '载荷 JSON';
COMMENT ON COLUMN tb_content_body.f_version_no IS '内容版本号';
COMMENT ON COLUMN tb_content_body.f_status IS '正文状态';
COMMENT ON COLUMN tb_content_body.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_content_body.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_content_body.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_content_body.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_content_body.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_content_body.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_content_body.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_content_body.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_platform_content_variant (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_content_item_id bigint NOT NULL, -- 内容资产 ID
    f_platform_account_id bigint, -- 平台账号 ID
    f_platform_key varchar(64), -- 平台标识
    f_variant_type varchar(64), -- 变体类型
    f_title text, -- 变体标题
    f_body_format varchar(64), -- 正文格式
    f_body_json text DEFAULT '{}', -- 结构化正文 JSON
    f_status varchar(32) DEFAULT 'draft', -- 变体状态
    f_external_ref_id varchar(255), -- 外部引用 ID
    f_meta_json text DEFAULT '{}', -- 扩展元数据 JSON
    f_create_user_id bigint DEFAULT 0, -- 创建用户 ID
    f_update_user_id bigint DEFAULT 0, -- 更新用户 ID
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_platform_content_variant IS '面向具体平台账号的内容变体表';
COMMENT ON COLUMN tb_platform_content_variant.f_id IS '主键 ID';
COMMENT ON COLUMN tb_platform_content_variant.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_platform_content_variant.f_content_item_id IS '内容资产 ID';
COMMENT ON COLUMN tb_platform_content_variant.f_platform_account_id IS '平台账号 ID';
COMMENT ON COLUMN tb_platform_content_variant.f_platform_key IS '平台标识';
COMMENT ON COLUMN tb_platform_content_variant.f_variant_type IS '变体类型';
COMMENT ON COLUMN tb_platform_content_variant.f_title IS '变体标题';
COMMENT ON COLUMN tb_platform_content_variant.f_body_format IS '正文格式';
COMMENT ON COLUMN tb_platform_content_variant.f_body_json IS '结构化正文 JSON';
COMMENT ON COLUMN tb_platform_content_variant.f_status IS '变体状态';
COMMENT ON COLUMN tb_platform_content_variant.f_external_ref_id IS '外部引用 ID';
COMMENT ON COLUMN tb_platform_content_variant.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_platform_content_variant.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_platform_content_variant.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_platform_content_variant.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_platform_content_variant.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_platform_content_variant.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_platform_content_variant.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_platform_content_variant.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_content_relation (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_source_content_item_id bigint, -- 源内容资产 ID
    f_target_content_item_id bigint, -- 目标内容资产 ID
    f_relation_type varchar(64), -- 关系类型
    f_relation_json text DEFAULT '{}', -- 关系 JSON
    f_status varchar(32) DEFAULT 'active', -- 关系状态
    f_meta_json text DEFAULT '{}', -- 扩展元数据 JSON
    f_create_user_id bigint DEFAULT 0, -- 创建用户 ID
    f_update_user_id bigint DEFAULT 0, -- 更新用户 ID
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_content_relation IS '内容资产之间的来源、派生和复用关系表';
COMMENT ON COLUMN tb_content_relation.f_id IS '主键 ID';
COMMENT ON COLUMN tb_content_relation.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_content_relation.f_source_content_item_id IS '源内容资产 ID';
COMMENT ON COLUMN tb_content_relation.f_target_content_item_id IS '目标内容资产 ID';
COMMENT ON COLUMN tb_content_relation.f_relation_type IS '关系类型';
COMMENT ON COLUMN tb_content_relation.f_relation_json IS '关系 JSON';
COMMENT ON COLUMN tb_content_relation.f_status IS '关系状态';
COMMENT ON COLUMN tb_content_relation.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_content_relation.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_content_relation.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_content_relation.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_content_relation.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_content_relation.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_content_relation.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_content_relation.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_work_library_folder (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_folder_key varchar(96) NOT NULL, -- 前端稳定文件夹标识
    f_name varchar(255) NOT NULL, -- 文件夹名称
    f_parent_key varchar(96) DEFAULT '', -- 父文件夹标识
    f_pinned boolean NOT NULL DEFAULT false, -- 是否置顶
    f_sort_order integer NOT NULL DEFAULT 0, -- 排序值
    f_create_user_id bigint DEFAULT 0, -- 创建用户 ID
    f_update_user_id bigint DEFAULT 0, -- 更新用户 ID
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_work_library_folder IS '作品库文件夹表';
COMMENT ON COLUMN tb_work_library_folder.f_id IS '主键 ID';
COMMENT ON COLUMN tb_work_library_folder.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_work_library_folder.f_folder_key IS '前端稳定文件夹标识';
COMMENT ON COLUMN tb_work_library_folder.f_name IS '文件夹名称';
COMMENT ON COLUMN tb_work_library_folder.f_parent_key IS '父文件夹标识';
COMMENT ON COLUMN tb_work_library_folder.f_pinned IS '是否置顶';
COMMENT ON COLUMN tb_work_library_folder.f_sort_order IS '排序值';
COMMENT ON COLUMN tb_work_library_folder.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_work_library_folder.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_work_library_folder.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_work_library_folder.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_work_library_folder.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_work_library_folder.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_work_library_folder.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_work_library_item_state (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_work_key varchar(128) NOT NULL, -- 作品稳定标识
    f_folder_key varchar(96) DEFAULT '', -- 所在文件夹标识
    f_favorite boolean NOT NULL DEFAULT false, -- 是否收藏
    f_sort_order integer NOT NULL DEFAULT 0, -- 自定义排序值
    f_archived boolean NOT NULL DEFAULT false, -- 是否归档
    f_create_user_id bigint DEFAULT 0, -- 创建用户 ID
    f_update_user_id bigint DEFAULT 0, -- 更新用户 ID
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_work_library_item_state IS '作品库作品视图状态表';
COMMENT ON COLUMN tb_work_library_item_state.f_id IS '主键 ID';
COMMENT ON COLUMN tb_work_library_item_state.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_work_library_item_state.f_work_key IS '作品稳定标识';
COMMENT ON COLUMN tb_work_library_item_state.f_folder_key IS '所在文件夹标识';
COMMENT ON COLUMN tb_work_library_item_state.f_favorite IS '是否收藏';
COMMENT ON COLUMN tb_work_library_item_state.f_sort_order IS '自定义排序值';
COMMENT ON COLUMN tb_work_library_item_state.f_archived IS '是否归档';
COMMENT ON COLUMN tb_work_library_item_state.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_work_library_item_state.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_work_library_item_state.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_work_library_item_state.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_work_library_item_state.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_work_library_item_state.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_work_library_item_state.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_article (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL DEFAULT 0, -- 工作空间 ID
    f_user_id bigint, -- 操作者用户 ID
    f_account_id bigint, -- 平台账号 ID
    f_title text, -- 文章标题
    f_status varchar(32) DEFAULT 'draft', -- 文章状态
    f_source_type varchar(64), -- 来源类型
    f_source_payload_json text DEFAULT '{}', -- 来源载荷 JSON
    f_theme_name varchar(128), -- 主题名称
    f_style_name varchar(128), -- 风格名称
    f_markdown_content text, -- Markdown 正文
    f_html_content text, -- HTML 正文
    f_summary text, -- 摘要
    f_quality_json text DEFAULT '{}', -- 质量检测 JSON
    f_cover_image_path text, -- 封面图片对象存储 Key
    f_published_media_id varchar(255), -- 已上传媒体 ID
    f_last_task_id bigint, -- 最近任务 ID
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_article IS '兼容文章工作台的文章草稿和发布准备表';
COMMENT ON COLUMN tb_article.f_id IS '主键 ID';
COMMENT ON COLUMN tb_article.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_article.f_user_id IS '操作者用户 ID';
COMMENT ON COLUMN tb_article.f_account_id IS '平台账号 ID';
COMMENT ON COLUMN tb_article.f_title IS '文章标题';
COMMENT ON COLUMN tb_article.f_status IS '文章状态';
COMMENT ON COLUMN tb_article.f_source_type IS '来源类型';
COMMENT ON COLUMN tb_article.f_source_payload_json IS '来源载荷 JSON';
COMMENT ON COLUMN tb_article.f_theme_name IS '主题名称';
COMMENT ON COLUMN tb_article.f_style_name IS '风格名称';
COMMENT ON COLUMN tb_article.f_markdown_content IS 'Markdown 正文';
COMMENT ON COLUMN tb_article.f_html_content IS 'HTML 正文';
COMMENT ON COLUMN tb_article.f_summary IS '摘要';
COMMENT ON COLUMN tb_article.f_quality_json IS '质量检测 JSON';
COMMENT ON COLUMN tb_article.f_cover_image_path IS '封面图片稳定对象 Key，格式为 pipfile/{workspaceId}/{业务场景}/{yyyy}/{MM}/{dd}/{文件}，公开 URL 由接口动态生成';
COMMENT ON COLUMN tb_article.f_published_media_id IS '已上传媒体 ID';
COMMENT ON COLUMN tb_article.f_last_task_id IS '最近任务 ID';
COMMENT ON COLUMN tb_article.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_article.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_article.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_article.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_article.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_article_version (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL DEFAULT 0, -- 工作空间 ID
    f_article_id bigint, -- 文章 ID
    f_version_no integer NOT NULL DEFAULT 1, -- 版本号
    f_markdown_content text, -- Markdown 正文
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_article_version IS '兼容文章工作台的文章正文版本表';
COMMENT ON COLUMN tb_article_version.f_id IS '主键 ID';
COMMENT ON COLUMN tb_article_version.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_article_version.f_article_id IS '文章 ID';
COMMENT ON COLUMN tb_article_version.f_version_no IS '版本号';
COMMENT ON COLUMN tb_article_version.f_markdown_content IS 'Markdown 正文';
COMMENT ON COLUMN tb_article_version.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_article_version.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_article_version.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_article_version.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_article_version.f_update_time IS '更新时间';

-- 将正文、结构化载荷和封面中的早期完整公开 URL 收敛为稳定对象 Key。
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


CREATE INDEX IF NOT EXISTS idx_tb_content_item_workspace_status ON tb_content_item (f_workspace_id, f_status, f_update_time DESC);

CREATE INDEX IF NOT EXISTS idx_tb_content_body_item ON tb_content_body (f_workspace_id, f_content_item_id, f_version_no DESC);

CREATE INDEX IF NOT EXISTS idx_tb_platform_content_variant_item ON tb_platform_content_variant (f_workspace_id, f_content_item_id, f_platform_key);

CREATE INDEX IF NOT EXISTS idx_tb_work_library_folder_workspace ON tb_work_library_folder (f_workspace_id, f_sort_order, f_update_time DESC);

CREATE INDEX IF NOT EXISTS idx_tb_work_library_item_workspace ON tb_work_library_item_state (f_workspace_id, f_sort_order, f_update_time DESC);

CREATE INDEX IF NOT EXISTS idx_tb_article_workspace_account ON tb_article (f_workspace_id, f_account_id, f_status, f_update_time DESC);

COMMIT;
