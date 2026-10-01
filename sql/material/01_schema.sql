-- Pip Studio material schema.
-- Module: 素材资产模块
-- Source: module-first SQL baseline split from the previous monolithic baseline.
-- Boundary: structure, indexes, sequences, functions and database comments only.

BEGIN;

CREATE TABLE IF NOT EXISTS tb_media_asset (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_content_item_id bigint, -- 内容资产 ID
    f_platform_account_id bigint, -- 平台账号 ID
    f_asset_type varchar(64), -- 素材类型
    f_source_type varchar(64), -- 来源类型
    f_storage_kind varchar(64), -- 存储类型
    f_storage_key text, -- MinIO 内部对象 key
    f_file_name text, -- 文件名
    f_content_type varchar(255), -- MIME 类型
    f_size_bytes bigint, -- 文件大小
    f_checksum varchar(255), -- 文件校验值
    f_immutable boolean NOT NULL DEFAULT false, -- 不可变创作资产
    f_ingest_request_id varchar(64), -- 原操作者的上传请求键
    f_ingest_request_hash varchar(64), -- 原请求摘要
    f_width integer, -- 图片宽度
    f_height integer, -- 图片高度
    f_prompt text, -- 生成提示词
    f_status varchar(32) DEFAULT 'active', -- 素材状态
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

ALTER TABLE tb_media_asset
    ADD COLUMN IF NOT EXISTS f_immutable boolean NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS f_ingest_request_id varchar(64),
    ADD COLUMN IF NOT EXISTS f_ingest_request_hash varchar(64);

COMMENT ON TABLE tb_media_asset IS '素材、图片、附件和对象存储资源引用表';
COMMENT ON COLUMN tb_media_asset.f_id IS '主键 ID';
COMMENT ON COLUMN tb_media_asset.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_media_asset.f_content_item_id IS '内容资产 ID';
COMMENT ON COLUMN tb_media_asset.f_platform_account_id IS '平台账号 ID';
COMMENT ON COLUMN tb_media_asset.f_asset_type IS '素材类型';
COMMENT ON COLUMN tb_media_asset.f_source_type IS '来源类型';
COMMENT ON COLUMN tb_media_asset.f_storage_kind IS '存储类型';
COMMENT ON COLUMN tb_media_asset.f_storage_key IS '稳定存储引用；MinIO 文件保存 pipfile/{workspaceId}/{业务场景}/{yyyy}/{MM}/{dd}/{文件}，公开 URL 由接口动态生成';
COMMENT ON COLUMN tb_media_asset.f_file_name IS '文件名';
COMMENT ON COLUMN tb_media_asset.f_content_type IS 'MIME 类型';
COMMENT ON COLUMN tb_media_asset.f_size_bytes IS '文件大小';
COMMENT ON COLUMN tb_media_asset.f_checksum IS '文件校验值';
COMMENT ON COLUMN tb_media_asset.f_immutable IS '不可变创作资产；原对象和核心元数据禁止覆盖与直接删除，旧素材默认为 false';
COMMENT ON COLUMN tb_media_asset.f_ingest_request_id IS '当前空间和原操作者范围的永久图片上传请求键；旧素材为空，逻辑删除后仍保留占用';
COMMENT ON COLUMN tb_media_asset.f_ingest_request_hash IS '原图片摘要、文件名、类型、大小和首帧尺寸的上传请求 SHA-256；由服务端计算';
COMMENT ON COLUMN tb_media_asset.f_width IS '图片宽度';
COMMENT ON COLUMN tb_media_asset.f_height IS '图片高度';
COMMENT ON COLUMN tb_media_asset.f_prompt IS '生成提示词';
COMMENT ON COLUMN tb_media_asset.f_status IS '素材状态';
COMMENT ON COLUMN tb_media_asset.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_media_asset.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_media_asset.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_media_asset.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_media_asset.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_media_asset.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_media_asset.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_media_asset.f_update_time IS '更新时间';

ALTER TABLE tb_media_asset DROP COLUMN IF EXISTS f_public_url;

-- 将早期完整公开 URL 收敛为稳定对象 Key，后续公开地址由接口动态生成。
UPDATE tb_media_asset
SET f_storage_key = regexp_replace(
        f_storage_key,
        $re$https?://[^/"'[:space:]<>]+/([^/"'[:space:]<>]+/)*(pipfile/[^"'[:space:]<>)?#]+)([?#][^"'[:space:]<>)]*)?$re$,
        $replacement$\2$replacement$,
        'g'
    )
WHERE f_storage_key LIKE 'http%'
  AND f_storage_key LIKE '%/pipfile/%';

UPDATE tb_media_asset
SET f_meta_json = regexp_replace(
        f_meta_json,
        $re$https?://[^/"'[:space:]<>]+/([^/"'[:space:]<>]+/)*(pipfile/[^"'[:space:]<>)?#]+)([?#][^"'[:space:]<>)]*)?$re$,
        $replacement$\2$replacement$,
        'g'
    )
WHERE f_meta_json LIKE '%http%'
  AND f_meta_json LIKE '%/pipfile/%';


CREATE TABLE IF NOT EXISTS tb_template_asset (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL DEFAULT 0, -- 工作空间 ID
    f_owner_user_id bigint, -- 操作者用户 ID
    f_account_id bigint, -- 平台账号 ID
    f_template_id varchar(128), -- 模板 ID
    f_template_name varchar(255), -- 模板名称
    f_category varchar(128), -- 模板分类
    f_source_type varchar(64), -- 来源类型
    f_source_value text, -- 来源值
    f_source_format varchar(32), -- 来源格式
    f_source_hash varchar(64), -- 来源摘要
    f_source_content text, -- 模板源码
    f_style_pack_json text, -- 组件包 JSON
    f_summary_json text, -- 组件包摘要 JSON
    f_preview_html text, -- 预览 HTML
    f_extraction_mode varchar(64), -- 提取模式
    f_engine_version varchar(128), -- 引擎版本
    f_status varchar(32) DEFAULT 'source_saved', -- 模板资产状态
    f_meta_json text DEFAULT '{}', -- 扩展元数据 JSON
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_template_asset IS '导入模板源码、组件包和预览快照表';
COMMENT ON COLUMN tb_template_asset.f_id IS '主键 ID';
COMMENT ON COLUMN tb_template_asset.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_template_asset.f_owner_user_id IS '操作者用户 ID';
COMMENT ON COLUMN tb_template_asset.f_account_id IS '平台账号 ID';
COMMENT ON COLUMN tb_template_asset.f_template_id IS '模板 ID';
COMMENT ON COLUMN tb_template_asset.f_template_name IS '模板名称';
COMMENT ON COLUMN tb_template_asset.f_category IS '模板分类';
COMMENT ON COLUMN tb_template_asset.f_source_type IS '来源类型';
COMMENT ON COLUMN tb_template_asset.f_source_value IS '来源值';
COMMENT ON COLUMN tb_template_asset.f_source_format IS '来源格式';
COMMENT ON COLUMN tb_template_asset.f_source_hash IS '来源摘要';
COMMENT ON COLUMN tb_template_asset.f_source_content IS '模板源码';
COMMENT ON COLUMN tb_template_asset.f_style_pack_json IS '组件包 JSON';
COMMENT ON COLUMN tb_template_asset.f_summary_json IS '组件包摘要 JSON';
COMMENT ON COLUMN tb_template_asset.f_preview_html IS '预览 HTML';
COMMENT ON COLUMN tb_template_asset.f_extraction_mode IS '提取模式';
COMMENT ON COLUMN tb_template_asset.f_engine_version IS '引擎版本';
COMMENT ON COLUMN tb_template_asset.f_status IS '模板资产状态';
COMMENT ON COLUMN tb_template_asset.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_template_asset.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_template_asset.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_template_asset.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_template_asset.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_template_asset.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_persona_preset (
    f_id bigint NOT NULL, -- 主键 ID
    f_name varchar(128), -- 人格标识
    f_label varchar(128), -- 展示名称
    f_description text, -- 描述
    f_profile_json text DEFAULT '{}', -- 人格配置 JSON
    f_enabled boolean NOT NULL DEFAULT true, -- 是否启用
    f_built_in boolean NOT NULL DEFAULT false, -- 是否系统内置
    f_sort_order integer NOT NULL DEFAULT 0, -- 排序值
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_persona_preset IS '写作人格预设和内置人格配置表';
COMMENT ON COLUMN tb_persona_preset.f_id IS '主键 ID';
COMMENT ON COLUMN tb_persona_preset.f_name IS '人格标识';
COMMENT ON COLUMN tb_persona_preset.f_label IS '展示名称';
COMMENT ON COLUMN tb_persona_preset.f_description IS '描述';
COMMENT ON COLUMN tb_persona_preset.f_profile_json IS '人格配置 JSON';
COMMENT ON COLUMN tb_persona_preset.f_enabled IS '是否启用';
COMMENT ON COLUMN tb_persona_preset.f_built_in IS '是否系统内置';
COMMENT ON COLUMN tb_persona_preset.f_sort_order IS '排序值';
COMMENT ON COLUMN tb_persona_preset.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_persona_preset.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_persona_preset.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_persona_preset.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_persona_preset.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_style_library (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL DEFAULT 0, -- 工作空间 ID
    f_owner_user_id bigint, -- 所有者用户 ID
    f_account_id bigint, -- 平台账号 ID
    f_name varchar(255), -- 风格名称
    f_source_type varchar(64), -- 来源类型
    f_source_value text, -- 来源值
    f_theme_key varchar(128), -- 主题 key
    f_status varchar(32) DEFAULT 'active', -- 风格状态
    f_notes text, -- 备注
    f_theme_css text, -- 学习主题 CSS
    f_snapshot_html text, -- 学习模板骨架 HTML
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_style_library IS 'Workspace 风格资产、学习主题和模板骨架表';
COMMENT ON COLUMN tb_style_library.f_id IS '主键 ID';
COMMENT ON COLUMN tb_style_library.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_style_library.f_owner_user_id IS '所有者用户 ID';
COMMENT ON COLUMN tb_style_library.f_account_id IS '平台账号 ID';
COMMENT ON COLUMN tb_style_library.f_name IS '风格名称';
COMMENT ON COLUMN tb_style_library.f_source_type IS '来源类型';
COMMENT ON COLUMN tb_style_library.f_source_value IS '来源值';
COMMENT ON COLUMN tb_style_library.f_theme_key IS '主题 key';
COMMENT ON COLUMN tb_style_library.f_status IS '风格状态';
COMMENT ON COLUMN tb_style_library.f_notes IS '备注';
COMMENT ON COLUMN tb_style_library.f_theme_css IS '学习主题 CSS';
COMMENT ON COLUMN tb_style_library.f_snapshot_html IS '学习模板骨架 HTML';
COMMENT ON COLUMN tb_style_library.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_style_library.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_style_library.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_style_library.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_style_library.f_update_time IS '更新时间';


CREATE INDEX IF NOT EXISTS idx_tb_media_asset_workspace_content ON tb_media_asset (f_workspace_id, f_content_item_id, f_asset_type);
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_media_asset_ingest_request
    ON tb_media_asset (f_workspace_id, f_create_user_id, f_ingest_request_id)
    WHERE f_ingest_request_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_tb_media_asset_immutable_directory
    ON tb_media_asset (f_workspace_id, f_id DESC)
    WHERE f_immutable = true AND f_deleted = 0;

CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_template_asset_template ON tb_template_asset (f_workspace_id, f_template_id) WHERE f_deleted = 0;

CREATE INDEX IF NOT EXISTS idx_tb_template_asset_workspace_status ON tb_template_asset (f_workspace_id, f_status, f_update_time DESC);

CREATE INDEX IF NOT EXISTS idx_tb_style_library_workspace_account ON tb_style_library (f_workspace_id, f_account_id, f_status);

COMMIT;
