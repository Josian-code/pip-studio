-- Pip Studio content schema.
-- Module: 内容资产模块
-- Source: module-first SQL baseline split from the previous monolithic baseline.
-- Boundary: structure, indexes, sequences, functions and database comments only.

BEGIN;

CREATE TABLE IF NOT EXISTS tb_content_source_snapshot (
    f_id bigint NOT NULL PRIMARY KEY,
    f_workspace_id bigint NOT NULL,
    f_brief_id bigint NOT NULL,
    f_brief_version bigint NOT NULL,
    f_job_id bigint NOT NULL,
    f_source_input_hash varchar(64) NOT NULL,
    f_snapshot_hash varchar(64) NOT NULL,
    f_reader_version varchar(64) NOT NULL,
    f_snapshot_json jsonb NOT NULL,
    f_create_user_id bigint NOT NULL,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_content_source_snapshot IS '按原草稿头版本保存的不可变来源读取证据；任务状态仍归 Job，不是生成授权';
COMMENT ON COLUMN tb_content_source_snapshot.f_id IS '来源快照 ID';
COMMENT ON COLUMN tb_content_source_snapshot.f_workspace_id IS '证据所属空间';
COMMENT ON COLUMN tb_content_source_snapshot.f_brief_id IS '原创作草稿 ID';
COMMENT ON COLUMN tb_content_source_snapshot.f_brief_version IS '原草稿头 CAS 版本，不是冻结生成版本';
COMMENT ON COLUMN tb_content_source_snapshot.f_job_id IS '产生证据的唯一来源 Job ID';
COMMENT ON COLUMN tb_content_source_snapshot.f_source_input_hash IS '原有序来源与读取器版本 SHA-256';
COMMENT ON COLUMN tb_content_source_snapshot.f_snapshot_hash IS '完整证据规范 JSON 的 SHA-256';
COMMENT ON COLUMN tb_content_source_snapshot.f_reader_version IS '读取、截断与媒体引用的语义版本';
COMMENT ON COLUMN tb_content_source_snapshot.f_snapshot_json IS '有界片段、实际读取范围、警告和独立图片引用，写入后不可编辑';
COMMENT ON COLUMN tb_content_source_snapshot.f_create_user_id IS '原始读取操作者，不能用来替代空间归属';
COMMENT ON COLUMN tb_content_source_snapshot.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_content_source_snapshot.f_version IS '基础行版本，证据不提供原位更新';
COMMENT ON COLUMN tb_content_source_snapshot.f_deleted IS '逻辑删除标记，不释放任务唯一键';
COMMENT ON COLUMN tb_content_source_snapshot.f_create_time IS '快照提交时间';
COMMENT ON COLUMN tb_content_source_snapshot.f_update_time IS '基础行更新时间';

CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_content_source_snapshot_job
    ON tb_content_source_snapshot (f_workspace_id, f_job_id);
CREATE INDEX IF NOT EXISTS idx_tb_content_source_snapshot_brief
    ON tb_content_source_snapshot (f_workspace_id, f_brief_id, f_brief_version, f_create_time DESC, f_id DESC)
    WHERE f_deleted = 0;

CREATE TABLE IF NOT EXISTS tb_creative_brief (
    f_id bigint NOT NULL PRIMARY KEY,
    f_workspace_id bigint NOT NULL,
    f_creation_request_id varchar(128) NOT NULL,
    f_creation_request_hash varchar(64) NOT NULL,
    f_schema_version integer NOT NULL DEFAULT 1,
    f_creation_mode varchar(32) NOT NULL,
    f_creation_method varchar(32),
    f_content_type varchar(32),
    f_platform_account_id bigint,
    f_source_snapshot_id bigint,
    f_next_version_no bigint NOT NULL DEFAULT 1,
    f_status varchar(32) NOT NULL DEFAULT 'incomplete',
    f_input_json jsonb NOT NULL,
    f_account_profile_json jsonb NOT NULL DEFAULT 'null'::jsonb,
    f_create_user_id bigint NOT NULL,
    f_update_user_id bigint NOT NULL,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_creative_brief IS '平台中立的可编辑创作草稿头，不是冻结输入、作品或发送授权';
COMMENT ON COLUMN tb_creative_brief.f_id IS '草稿 ID';
COMMENT ON COLUMN tb_creative_brief.f_workspace_id IS '资产所属空间';
COMMENT ON COLUMN tb_creative_brief.f_creation_request_id IS '创建请求幂等键，按空间和初始操作者永久保留';
COMMENT ON COLUMN tb_creative_brief.f_creation_request_hash IS '规范化初始请求 SHA-256，不随后续编辑改变';
COMMENT ON COLUMN tb_creative_brief.f_schema_version IS '输入结构版本，当前为 1';
COMMENT ON COLUMN tb_creative_brief.f_creation_mode IS 'social 社交媒体或 general 通用创作';
COMMENT ON COLUMN tb_creative_brief.f_creation_method IS 'inspiration/replica/material/independent；未选择可空';
COMMENT ON COLUMN tb_creative_brief.f_content_type IS '目标 article/image/video/audio，与来源类型独立；未选择可空';
COMMENT ON COLUMN tb_creative_brief.f_platform_account_id IS '明确账号引用，通用模式为空';
COMMENT ON COLUMN tb_creative_brief.f_source_snapshot_id IS '明确采用的来源证据 ID；来源列表变化时清除，不代表生成或使用权确认';
COMMENT ON COLUMN tb_creative_brief.f_next_version_no IS '下一不可变输入业务版本号，从 1 开始，在草稿行锁内分配，与头 CAS 独立';
COMMENT ON COLUMN tb_creative_brief.f_status IS 'incomplete/ready/archived；当前只保存 incomplete，不据此启动生成';
COMMENT ON COLUMN tb_creative_brief.f_input_json IS '规范化草稿输入，不包含凭据或客户端授权证明';
COMMENT ON COLUMN tb_creative_brief.f_account_profile_json IS '服务端采用画像快照，通用模式使用 JSON null；GET 不自动刷新';
COMMENT ON COLUMN tb_creative_brief.f_create_user_id IS '初始操作者，编辑不可更换创建身份';
COMMENT ON COLUMN tb_creative_brief.f_update_user_id IS '最近编辑操作者';
COMMENT ON COLUMN tb_creative_brief.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_creative_brief.f_version IS '草稿头 CAS 版本，不是不可变生成输入版本';
COMMENT ON COLUMN tb_creative_brief.f_deleted IS '逻辑删除标记，删除不释放创建幂等键';
COMMENT ON COLUMN tb_creative_brief.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_creative_brief.f_update_time IS '最近编辑时间';

CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_creative_brief_creation
    ON tb_creative_brief (f_workspace_id, f_create_user_id, f_creation_request_id);
CREATE INDEX IF NOT EXISTS idx_tb_creative_brief_workspace_status
    ON tb_creative_brief (f_workspace_id, f_status, f_update_time DESC, f_id DESC) WHERE f_deleted = 0;
CREATE INDEX IF NOT EXISTS idx_tb_creative_brief_recent
    ON tb_creative_brief (f_workspace_id, f_schema_version, f_update_time DESC, f_id DESC) WHERE f_deleted = 0;
COMMENT ON INDEX idx_tb_creative_brief_recent IS '最近保存条件的空间/格式及时间-ID游标索引，不按创建人分割租户资产';

CREATE TABLE IF NOT EXISTS tb_creative_brief_adoption (
    f_id bigint NOT NULL PRIMARY KEY,
    f_workspace_id bigint NOT NULL,
    f_create_user_id bigint NOT NULL,
    f_request_id varchar(36) NOT NULL,
    f_request_hash varchar(64) NOT NULL,
    f_brief_id bigint,
    f_hotspot_item_id bigint,
    f_session_id varchar(36),
    f_candidate_id bigint,
    f_selected_json jsonb,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_creative_brief_adoption_request
    ON tb_creative_brief_adoption (f_workspace_id, f_create_user_id, f_request_id);
CREATE INDEX IF NOT EXISTS idx_tb_creative_brief_adoption_brief
    ON tb_creative_brief_adoption (f_workspace_id, f_brief_id) WHERE f_deleted = 0;
COMMENT ON TABLE tb_creative_brief_adoption IS '只追加的灵感采用回执；Brief 和选中来源均在同一事务提交，未选候选不入库';
COMMENT ON COLUMN tb_creative_brief_adoption.f_request_id IS '空间及原操作者范围内永久幂等键';
COMMENT ON COLUMN tb_creative_brief_adoption.f_request_hash IS '原采用请求摘要，不随 Brief 后续编辑改变';
COMMENT ON COLUMN tb_creative_brief_adoption.f_selected_json IS '仅选中方向与必要来源证据，不含未采用候选或原始资料全文';

CREATE TABLE IF NOT EXISTS tb_creative_brief_version (
    f_id bigint NOT NULL PRIMARY KEY,
    f_workspace_id bigint NOT NULL,
    f_brief_id bigint NOT NULL,
    f_version_no bigint NOT NULL,
    f_brief_head_version bigint NOT NULL,
    f_request_id varchar(128) NOT NULL,
    f_request_hash varchar(64) NOT NULL,
    f_schema_version integer NOT NULL,
    f_content_type varchar(32) NOT NULL,
    f_platform_account_id bigint,
    f_source_snapshot_id bigint,
    f_input_hash varchar(64) NOT NULL,
    f_input_json text NOT NULL,
    f_create_user_id bigint NOT NULL,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_creative_brief_version IS '只插入的不可变创作输入版本；不是作品、费用确认或发送授权';
COMMENT ON COLUMN tb_creative_brief_version.f_id IS '冻结版本 ID，后续受控执行引用';
COMMENT ON COLUMN tb_creative_brief_version.f_workspace_id IS '资产所属空间';
COMMENT ON COLUMN tb_creative_brief_version.f_brief_id IS '原可编辑草稿 ID';
COMMENT ON COLUMN tb_creative_brief_version.f_version_no IS '草稿内不可变业务版本号，从 1 开始，与头 CAS 独立';
COMMENT ON COLUMN tb_creative_brief_version.f_brief_head_version IS '本次冻结前的草稿头 CAS，不随后续草稿编辑改变';
COMMENT ON COLUMN tb_creative_brief_version.f_request_id IS '空间及原操作者范围的永久冻结幂等键';
COMMENT ON COLUMN tb_creative_brief_version.f_request_hash IS '原准备引用及用户查看摘要的请求 SHA-256';
COMMENT ON COLUMN tb_creative_brief_version.f_schema_version IS '完整冻结输入格式版本';
COMMENT ON COLUMN tb_creative_brief_version.f_content_type IS '目标内容形式 article/image/video/audio，不由来源类型限制';
COMMENT ON COLUMN tb_creative_brief_version.f_platform_account_id IS '原明确社交账号 ID；通用模式为空';
COMMENT ON COLUMN tb_creative_brief_version.f_source_snapshot_id IS '明确采用的原来源证据 ID；零来源为空';
COMMENT ON COLUMN tb_creative_brief_version.f_input_hash IS '完整原样输入 JSON 的 UTF-8 SHA-256，不以当前默认配置回算';
COMMENT ON COLUMN tb_creative_brief_version.f_input_json IS '原样 JSON 文本，保留来源、画像、要求、规则、Prompt 和模型策略；不用 jsonb 改变原始表示，不含密钥';
COMMENT ON COLUMN tb_creative_brief_version.f_create_user_id IS '原冻结操作者，不替代空间归属';
COMMENT ON COLUMN tb_creative_brief_version.f_refresh_time IS '基础刷新时间戳';
COMMENT ON COLUMN tb_creative_brief_version.f_version IS '基础行版本；冻结事实不提供原位编辑';
COMMENT ON COLUMN tb_creative_brief_version.f_deleted IS '逻辑删除标记，删除不释放请求键或业务版本号';
COMMENT ON COLUMN tb_creative_brief_version.f_create_time IS '首次冻结提交时间';
COMMENT ON COLUMN tb_creative_brief_version.f_update_time IS '基础行更新时间';

CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_creative_brief_version_request
    ON tb_creative_brief_version (f_workspace_id, f_create_user_id, f_request_id);
CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_creative_brief_version_no
    ON tb_creative_brief_version (f_workspace_id, f_brief_id, f_version_no);
CREATE INDEX IF NOT EXISTS idx_tb_creative_brief_version_list
    ON tb_creative_brief_version (f_workspace_id, f_brief_id, f_version_no DESC) WHERE f_deleted = 0;

CREATE TABLE IF NOT EXISTS tb_creative_replica_analysis_input (
    f_id bigint NOT NULL PRIMARY KEY,
    f_workspace_id bigint NOT NULL,
    f_create_user_id bigint NOT NULL,
    f_request_id varchar(128) NOT NULL,
    f_request_hash varchar(64) NOT NULL,
    f_brief_id bigint NOT NULL,
    f_brief_head_version bigint NOT NULL,
    f_source_snapshot_id bigint NOT NULL,
    f_source_snapshot_hash varchar(64) NOT NULL,
    f_context_hash varchar(64) NOT NULL,
    f_text_input_hash varchar(64) NOT NULL,
    f_input_hash varchar(64) NOT NULL,
    f_input_json text NOT NULL,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_creative_replica_analysis_input_request
    ON tb_creative_replica_analysis_input (f_workspace_id, f_create_user_id, f_request_id);
CREATE INDEX IF NOT EXISTS idx_tb_creative_replica_analysis_input_brief
    ON tb_creative_replica_analysis_input (f_workspace_id, f_brief_id, f_create_time DESC) WHERE f_deleted = 0;
COMMENT ON TABLE tb_creative_replica_analysis_input IS '复刻分析不可变输入；不是收费确认或成品';
COMMENT ON COLUMN tb_creative_replica_analysis_input.f_input_json IS '受限原样 JSON，包含已读片段；不能进入 Command 或 Job';
COMMENT ON COLUMN tb_creative_replica_analysis_input.f_input_hash IS '原样 JSON 的 SHA-256';
COMMENT ON COLUMN tb_creative_replica_analysis_input.f_request_hash IS '准备请求摘要，同键不得换条件';

CREATE TABLE IF NOT EXISTS tb_creative_replica_analysis_candidate (
    f_id bigint NOT NULL PRIMARY KEY,
    f_workspace_id bigint NOT NULL,
    f_analysis_input_id bigint NOT NULL,
    f_job_id bigint NOT NULL,
    f_candidate_json jsonb NOT NULL,
    f_create_user_id bigint NOT NULL,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_creative_replica_analysis_candidate_input
    ON tb_creative_replica_analysis_candidate (f_workspace_id, f_analysis_input_id);
CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_creative_replica_analysis_candidate_job
    ON tb_creative_replica_analysis_candidate (f_workspace_id, f_job_id);
COMMENT ON TABLE tb_creative_replica_analysis_candidate IS '待用户审阅的不可变 AI 分析结果，不代表已采用';
COMMENT ON COLUMN tb_creative_replica_analysis_candidate.f_candidate_json IS '分栏事实线索、观点、结构推断和待核实项';

CREATE TABLE IF NOT EXISTS tb_content_edit_input (
    f_id bigint NOT NULL PRIMARY KEY,
    f_workspace_id bigint NOT NULL,
    f_create_user_id bigint NOT NULL,
    f_request_id varchar(128) NOT NULL,
    f_request_hash varchar(64) NOT NULL,
    f_content_item_id bigint NOT NULL,
    f_base_body_id bigint NOT NULL,
    f_base_item_version bigint NOT NULL,
    f_base_body_version bigint NOT NULL,
    f_base_body_hash varchar(64) NOT NULL,
    f_command_id bigint,
    f_input_hash varchar(64) NOT NULL,
    f_input_json text NOT NULL,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_content_edit_input_request
    ON tb_content_edit_input (f_workspace_id, f_create_user_id, f_request_id);
CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_content_edit_input_command
    ON tb_content_edit_input (f_workspace_id, f_command_id) WHERE f_command_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_tb_content_edit_input_item
    ON tb_content_edit_input (f_workspace_id, f_content_item_id, f_create_time DESC) WHERE f_deleted = 0;
COMMENT ON TABLE tb_content_edit_input IS '不可变图文编辑输入；模型任务与费用确认不属于此表';
COMMENT ON COLUMN tb_content_edit_input.f_input_json IS '含原样正文的受限输入，不能放入 Command、Job 载荷或日志';
COMMENT ON COLUMN tb_content_edit_input.f_input_hash IS '原样输入 JSON 的 SHA-256';
COMMENT ON COLUMN tb_content_edit_input.f_command_id IS '一次性绑定的受控确认 Command ID';

CREATE TABLE IF NOT EXISTS tb_content_edit_candidate (
    f_id bigint NOT NULL PRIMARY KEY,
    f_workspace_id bigint NOT NULL,
    f_edit_input_id bigint NOT NULL,
    f_job_id bigint NOT NULL,
    f_document_hash varchar(64) NOT NULL,
    f_document_json text NOT NULL,
    f_adopted_body_id bigint,
    f_create_user_id bigint NOT NULL,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_content_edit_candidate_input
    ON tb_content_edit_candidate (f_workspace_id, f_edit_input_id);
CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_content_edit_candidate_job
    ON tb_content_edit_candidate (f_workspace_id, f_job_id);
CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_content_edit_candidate_adopted
    ON tb_content_edit_candidate (f_workspace_id, f_adopted_body_id) WHERE f_adopted_body_id IS NOT NULL;
COMMENT ON TABLE tb_content_edit_candidate IS '独立于生成候选的图文编辑结果；正文不可变，采用回执仅写一次';
COMMENT ON COLUMN tb_content_edit_candidate.f_adopted_body_id IS '采用后新工作行 ID，不改变候选正文';

CREATE TABLE IF NOT EXISTS tb_content_item (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_platform_account_id bigint, -- 平台账号 ID
    f_creation_scene_key varchar(128), -- 作品创建时选定的原社交场景
    f_content_type varchar(64), -- 内容类型
    f_title text, -- 标题
    f_summary text, -- 摘要
    f_status varchar(32) DEFAULT 'draft', -- 内容状态
    f_source_type varchar(64), -- 来源类型
    f_source_json text DEFAULT '{}', -- 来源 JSON
    f_last_job_id bigint, -- 最近任务 ID
    f_revision_schema_version integer,
    f_brief_id bigint,
    f_presentation_subtype varchar(64),
    f_distribution_identity bigint,
    f_working_body_id bigint,
    f_frozen_body_id bigint,
    f_next_version_no integer,
    f_creation_request_id varchar(128),
    f_creation_request_hash varchar(64),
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

ALTER TABLE tb_content_item
    ADD COLUMN IF NOT EXISTS f_revision_schema_version integer,
    ADD COLUMN IF NOT EXISTS f_creation_scene_key varchar(128),
    ADD COLUMN IF NOT EXISTS f_brief_id bigint,
    ADD COLUMN IF NOT EXISTS f_presentation_subtype varchar(64),
    ADD COLUMN IF NOT EXISTS f_distribution_identity bigint,
    ADD COLUMN IF NOT EXISTS f_working_body_id bigint,
    ADD COLUMN IF NOT EXISTS f_frozen_body_id bigint,
    ADD COLUMN IF NOT EXISTS f_next_version_no integer,
    ADD COLUMN IF NOT EXISTS f_creation_request_id varchar(128),
    ADD COLUMN IF NOT EXISTS f_creation_request_hash varchar(64);

COMMENT ON TABLE tb_content_item IS '平台中立内容资产、草稿和作品状态表';
COMMENT ON COLUMN tb_content_item.f_id IS '主键 ID';
COMMENT ON COLUMN tb_content_item.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_content_item.f_platform_account_id IS '平台账号 ID';
COMMENT ON COLUMN tb_content_item.f_creation_scene_key IS '创建作品时选定的原社交场景；历史和通用创作为空，不代表当前交付资格';
COMMENT ON COLUMN tb_content_item.f_content_type IS '内容类型';
COMMENT ON COLUMN tb_content_item.f_title IS '标题';
COMMENT ON COLUMN tb_content_item.f_summary IS '摘要';
COMMENT ON COLUMN tb_content_item.f_status IS '内容状态';
COMMENT ON COLUMN tb_content_item.f_source_type IS '来源类型';
COMMENT ON COLUMN tb_content_item.f_source_json IS '来源 JSON';
COMMENT ON COLUMN tb_content_item.f_last_job_id IS '最近任务 ID';
COMMENT ON COLUMN tb_content_item.f_revision_schema_version IS '中立作品头格式版本，当前为 1；历史行保留空，不自动升级';
COMMENT ON COLUMN tb_content_item.f_brief_id IS '原创作草稿 ID，不从当前激活账号推断';
COMMENT ON COLUMN tb_content_item.f_presentation_subtype IS '表现子型，不是平台键；历史行保留空';
COMMENT ON COLUMN tb_content_item.f_distribution_identity IS '分发身份，普通编辑和复制继承；不表示已完成跨作品重复检测或平台占用';
COMMENT ON COLUMN tb_content_item.f_working_body_id IS '当前可编辑工作行 ID；冻结后清空，不原位解冻';
COMMENT ON COLUMN tb_content_item.f_frozen_body_id IS '最近冻结的正文 ID；继续编辑不覆盖该行';
COMMENT ON COLUMN tb_content_item.f_next_version_no IS '下一正文业务版本号，在作品头行锁中分配；与头 CAS 独立';
COMMENT ON COLUMN tb_content_item.f_creation_request_id IS '空间及原创建操作者范围的永久创建请求键，删除不释放';
COMMENT ON COLUMN tb_content_item.f_creation_request_hash IS '首次创建或复制请求的 SHA-256，不随编辑改变';
COMMENT ON COLUMN tb_content_item.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_content_item.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_content_item.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_content_item.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_content_item.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_content_item.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_content_item.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_content_item.f_update_time IS '更新时间';

CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_content_item_revision_request
    ON tb_content_item (f_workspace_id, f_create_user_id, f_creation_request_id)
    WHERE f_creation_request_id IS NOT NULL;
COMMENT ON INDEX uk_tb_content_item_revision_request IS '新作品永久创建幂等键；逻辑删除不释放，旧空键不参与';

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
    f_schema_version integer,
    f_body_hash varchar(64),
    f_media_manifest_json text,
    f_brief_version_id bigint,
    f_base_body_id bigint,
    f_frozen_from_item_version bigint,
    f_generation_job_id bigint,
    f_generation_json text,
    f_generation_hash varchar(64),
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

ALTER TABLE tb_content_body
    ADD COLUMN IF NOT EXISTS f_schema_version integer,
    ADD COLUMN IF NOT EXISTS f_body_hash varchar(64),
    ADD COLUMN IF NOT EXISTS f_media_manifest_json text,
    ADD COLUMN IF NOT EXISTS f_brief_version_id bigint,
    ADD COLUMN IF NOT EXISTS f_base_body_id bigint,
    ADD COLUMN IF NOT EXISTS f_frozen_from_item_version bigint,
    ADD COLUMN IF NOT EXISTS f_generation_job_id bigint,
    ADD COLUMN IF NOT EXISTS f_generation_json text,
    ADD COLUMN IF NOT EXISTS f_generation_hash varchar(64);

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
COMMENT ON COLUMN tb_content_body.f_schema_version IS '中立正文封装版本：1 原样 Markdown，2 纯文字富文本，3 富文本与不可变图片；旧非中立行保留空';
COMMENT ON COLUMN tb_content_body.f_body_hash IS 'f_payload_json 原样 UTF-8 SHA-256，不是跨作品精确重复指纹';
COMMENT ON COLUMN tb_content_body.f_media_manifest_json IS '原样媒体清单 JSON；v1/v2 为空，v3 为正文内绑定的不可变图片证据，不代表平台就绪或对象永远可用';
COMMENT ON COLUMN tb_content_body.f_brief_version_id IS '原不可变生成输入版本 ID；手工稿可空';
COMMENT ON COLUMN tb_content_body.f_base_body_id IS '原正文引用；候选指向生成时工作行，采用或复制指向候选或冻结行，原基线 CAS/hash 另存归因';
COMMENT ON COLUMN tb_content_body.f_frozen_from_item_version IS '首次冻结前作品头 CAS，用于原请求重放；工作行为空';
COMMENT ON COLUMN tb_content_body.f_generation_job_id IS '原生成候选的 Job ID；其他正文为空，采用或复制通过 base_body_id 追溯';
COMMENT ON COLUMN tb_content_body.f_generation_json IS '原样生成归因 JSON 文本，含输入及工作基线、来源分析和待核实事项；不含 Prompt 或秘密';
COMMENT ON COLUMN tb_content_body.f_generation_hash IS '生成归因原样 UTF-8 SHA-256，不与 body_hash 混用';
COMMENT ON COLUMN tb_content_body.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_content_body.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_content_body.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_content_body.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_content_body.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_content_body.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_content_body.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_content_body.f_update_time IS '更新时间';

CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_content_body_revision_no
    ON tb_content_body (f_workspace_id, f_content_item_id, f_version_no)
    WHERE f_schema_version IS NOT NULL;
COMMENT ON INDEX uk_tb_content_body_revision_no IS '中立正文业务版本号永久唯一；旧重复版本不参与，后续迁移须先清点冲突';
CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_content_body_revision_working
    ON tb_content_body (f_workspace_id, f_content_item_id)
    WHERE f_schema_version IS NOT NULL AND f_status = 'working' AND f_deleted = 0;
COMMENT ON INDEX uk_tb_content_body_revision_working IS '每个中立作品最多一个有效工作行，冻结或候选不占用';
CREATE INDEX IF NOT EXISTS idx_tb_content_body_revision_history
    ON tb_content_body (f_workspace_id, f_content_item_id, f_version_no DESC)
    WHERE f_schema_version IS NOT NULL AND f_deleted = 0;
COMMENT ON INDEX idx_tb_content_body_revision_history IS '当前空间中立正文历史物理分页索引，不扫描大正文';
CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_content_body_generation_job
    ON tb_content_body (f_workspace_id, f_generation_job_id)
    WHERE f_generation_job_id IS NOT NULL;
COMMENT ON INDEX uk_tb_content_body_generation_job IS '空间内每个生成 Job 永久最多一个候选，逻辑删除不释放';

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

CREATE TABLE IF NOT EXISTS tb_content_image_retry_claim (
    f_id bigint NOT NULL PRIMARY KEY,
    f_workspace_id bigint NOT NULL,
    f_parent_command_id bigint NOT NULL,
    f_child_command_id bigint NOT NULL,
    f_original_step_key varchar(128) NOT NULL,
    f_status varchar(32) NOT NULL DEFAULT 'active',
    f_create_user_id bigint NOT NULL,
    f_update_user_id bigint NOT NULL,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
ALTER TABLE tb_content_image_retry_claim ADD COLUMN IF NOT EXISTS f_status varchar(32) NOT NULL DEFAULT 'active';
COMMENT ON TABLE tb_content_image_retry_claim IS '图片单图明确新意图的父子 Command 占用，不是原步骤重发许可';
COMMENT ON COLUMN tb_content_image_retry_claim.f_id IS '占用 ID';
COMMENT ON COLUMN tb_content_image_retry_claim.f_workspace_id IS '资产所属空间';
COMMENT ON COLUMN tb_content_image_retry_claim.f_parent_command_id IS '上一次已终态图片生成 Command';
COMMENT ON COLUMN tb_content_image_retry_claim.f_child_command_id IS '本次单图新确认 Command';
COMMENT ON COLUMN tb_content_image_retry_claim.f_original_step_key IS '原冻结输入中失败图片的位置';
COMMENT ON COLUMN tb_content_image_retry_claim.f_status IS 'active 当前唯一后继或 superseded 未启动且被用户放弃的历史后继';
COMMENT ON COLUMN tb_content_image_retry_claim.f_create_user_id IS '创建占用的原操作者';
COMMENT ON COLUMN tb_content_image_retry_claim.f_update_user_id IS '最后调整占用的原操作者';
COMMENT ON COLUMN tb_content_image_retry_claim.f_refresh_time IS '基础刷新时间戳';
COMMENT ON COLUMN tb_content_image_retry_claim.f_version IS '并发 CAS 版本';
COMMENT ON COLUMN tb_content_image_retry_claim.f_deleted IS '逻辑删除字段，不允许删除历史占用绕过重试链';
COMMENT ON COLUMN tb_content_image_retry_claim.f_create_time IS '首次建立占用时间';
COMMENT ON COLUMN tb_content_image_retry_claim.f_update_time IS '最后调整占用时间';
CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_content_image_retry_claim_active_parent
    ON tb_content_image_retry_claim (f_workspace_id, f_parent_command_id) WHERE f_status = 'active';
CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_content_image_retry_claim_child
    ON tb_content_image_retry_claim (f_workspace_id, f_child_command_id);
COMMENT ON INDEX uk_tb_content_image_retry_claim_active_parent IS '同一父任务只有一个当前后继；旧未启动确认放弃后仍保留历史占用';
COMMENT ON INDEX uk_tb_content_image_retry_claim_child IS '新确认仅归属一个父任务';
DROP INDEX IF EXISTS uk_tb_content_image_retry_claim_parent;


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

CREATE INDEX IF NOT EXISTS idx_tb_content_item_workspace_status ON tb_content_item (f_workspace_id, f_status, f_update_time DESC);
CREATE INDEX IF NOT EXISTS idx_tb_content_item_recent
    ON tb_content_item (f_workspace_id, f_revision_schema_version, f_update_time DESC, f_id DESC)
    WHERE f_deleted = 0 AND f_revision_schema_version IS NOT NULL;
COMMENT ON INDEX idx_tb_content_item_recent IS '中立作品最近保存目录的空间/格式及时间-ID游标索引，不覆盖旧作品入口';

CREATE INDEX IF NOT EXISTS idx_tb_content_body_item ON tb_content_body (f_workspace_id, f_content_item_id, f_version_no DESC);

CREATE INDEX IF NOT EXISTS idx_tb_platform_content_variant_item ON tb_platform_content_variant (f_workspace_id, f_content_item_id, f_platform_key);

CREATE INDEX IF NOT EXISTS idx_tb_work_library_folder_workspace ON tb_work_library_folder (f_workspace_id, f_sort_order, f_update_time DESC);

CREATE INDEX IF NOT EXISTS idx_tb_work_library_item_workspace ON tb_work_library_item_state (f_workspace_id, f_sort_order, f_update_time DESC);

CREATE INDEX IF NOT EXISTS idx_tb_article_workspace_account ON tb_article (f_workspace_id, f_account_id, f_status, f_update_time DESC);


CREATE TABLE IF NOT EXISTS tb_content_image_edit_input (
    f_id bigint NOT NULL PRIMARY KEY,
    f_workspace_id bigint NOT NULL,
    f_create_user_id bigint NOT NULL,
    f_request_id varchar(128) NOT NULL,
    f_request_hash varchar(64) NOT NULL,
    f_content_item_id bigint NOT NULL,
    f_base_body_id bigint NOT NULL,
    f_base_item_version bigint NOT NULL,
    f_base_body_version bigint NOT NULL,
    f_base_body_hash varchar(64) NOT NULL,
    f_command_id bigint,
    f_input_hash varchar(64) NOT NULL,
    f_input_json text NOT NULL,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_content_image_edit_input_request
    ON tb_content_image_edit_input (f_workspace_id, f_create_user_id, f_request_id);
CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_content_image_edit_input_command
    ON tb_content_image_edit_input (f_workspace_id, f_command_id) WHERE f_command_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_tb_content_image_edit_input_item
    ON tb_content_image_edit_input (f_workspace_id, f_content_item_id, f_create_time DESC, f_id DESC) WHERE f_deleted = 0;
COMMENT ON TABLE tb_content_image_edit_input IS '单图位置的不可变原稿、目标、模型步骤和报价；不是模型许可、费用确认或生成候选';
COMMENT ON COLUMN tb_content_image_edit_input.f_input_json IS '含原样正文的受限输入，不能放入 Command、Job 载荷或日志';
COMMENT ON COLUMN tb_content_image_edit_input.f_input_hash IS '输入原样 UTF-8 JSON 的 SHA-256，历史回放不按当前编辑器规则重算';
COMMENT ON COLUMN tb_content_image_edit_input.f_command_id IS '一次性绑定受控确认 Command；未绑定不得追加模型候选';

CREATE TABLE IF NOT EXISTS tb_content_image_edit_candidate (
    f_id bigint NOT NULL PRIMARY KEY,
    f_workspace_id bigint NOT NULL,
    f_edit_input_id bigint NOT NULL,
    f_job_id bigint NOT NULL,
    f_generated_asset_id bigint NOT NULL,
    f_document_hash varchar(64) NOT NULL,
    f_document_json text NOT NULL,
    f_adopted_body_id bigint,
    f_create_user_id bigint NOT NULL,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_content_image_edit_candidate_input
    ON tb_content_image_edit_candidate (f_workspace_id, f_edit_input_id);
CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_content_image_edit_candidate_job
    ON tb_content_image_edit_candidate (f_workspace_id, f_job_id);
CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_content_image_edit_candidate_adopted
    ON tb_content_image_edit_candidate (f_workspace_id, f_adopted_body_id) WHERE f_adopted_body_id IS NOT NULL;
COMMENT ON TABLE tb_content_image_edit_candidate IS '编辑任务的不可变待审阅正文；仅采用回执可由 NULL 更新一次';
COMMENT ON COLUMN tb_content_image_edit_candidate.f_adopted_body_id IS '采用事务内写入的新工作行 ID，重复采用只返回当前作品，不再次覆盖';

COMMENT ON COLUMN tb_content_image_edit_input.f_id IS '沿项目ID生成器分配的事实身份';
COMMENT ON COLUMN tb_content_image_edit_input.f_workspace_id IS '所属Workspace，不以操作者身份替代租户边界';
COMMENT ON COLUMN tb_content_image_edit_input.f_create_user_id IS '原准备或任务操作者';
COMMENT ON COLUMN tb_content_image_edit_input.f_refresh_time IS '基础刷新标识，保持项目BaseEntity语义';
COMMENT ON COLUMN tb_content_image_edit_input.f_version IS '基础乐观版本';
COMMENT ON COLUMN tb_content_image_edit_input.f_deleted IS '逻辑删除标志，不释放请求、任务和采用唯一身份';
COMMENT ON COLUMN tb_content_image_edit_input.f_create_time IS '事实创建时间';
COMMENT ON COLUMN tb_content_image_edit_input.f_update_time IS '事实更新时间';
COMMENT ON COLUMN tb_content_image_edit_input.f_request_id IS '原准备请求键，小写UUID，由Owner校验';
COMMENT ON COLUMN tb_content_image_edit_input.f_request_hash IS '规范化prepare业务输入摘要，不含当前选定模型和价格';
COMMENT ON COLUMN tb_content_image_edit_input.f_content_item_id IS '精确原作品ID';
COMMENT ON COLUMN tb_content_image_edit_input.f_base_body_id IS '精确原工作正文ID';
COMMENT ON COLUMN tb_content_image_edit_input.f_base_item_version IS '原作品头CAS版本';
COMMENT ON COLUMN tb_content_image_edit_input.f_base_body_version IS '原正文CAS版本';
COMMENT ON COLUMN tb_content_image_edit_input.f_base_body_hash IS '原完整文档摘要';
COMMENT ON COLUMN tb_content_image_edit_input.f_command_id IS '只能从NULL绑定到本次准备的唯一受控Command';
COMMENT ON COLUMN tb_content_image_edit_input.f_input_hash IS '原样冻结JSON的UTF-8 SHA-256';
COMMENT ON COLUMN tb_content_image_edit_input.f_input_json IS '受限完整冻结输入，含文档、目标、模型步骤和报价，不写入日志';
COMMENT ON COLUMN tb_content_image_edit_candidate.f_id IS '沿项目ID生成器分配的事实身份';
COMMENT ON COLUMN tb_content_image_edit_candidate.f_workspace_id IS '所属Workspace，不以操作者身份替代租户边界';
COMMENT ON COLUMN tb_content_image_edit_candidate.f_create_user_id IS '原准备或任务操作者';
COMMENT ON COLUMN tb_content_image_edit_candidate.f_refresh_time IS '基础刷新标识，保持项目BaseEntity语义';
COMMENT ON COLUMN tb_content_image_edit_candidate.f_version IS '基础乐观版本';
COMMENT ON COLUMN tb_content_image_edit_candidate.f_deleted IS '逻辑删除标志，不释放请求、任务和采用唯一身份';
COMMENT ON COLUMN tb_content_image_edit_candidate.f_create_time IS '事实创建时间';
COMMENT ON COLUMN tb_content_image_edit_candidate.f_update_time IS '事实更新时间';
COMMENT ON COLUMN tb_content_image_edit_candidate.f_edit_input_id IS '本次唯一图片编辑输入ID';
COMMENT ON COLUMN tb_content_image_edit_candidate.f_job_id IS '本次真实专用Job ID';
COMMENT ON COLUMN tb_content_image_edit_candidate.f_generated_asset_id IS '本次生成的不可变图片素材ID，未采用仍需保留';
COMMENT ON COLUMN tb_content_image_edit_candidate.f_document_hash IS '完整候选文档的SHA-256';
COMMENT ON COLUMN tb_content_image_edit_candidate.f_document_json IS '由冻结原文档构造的完整候选，不是当前位置补丁';
COMMENT ON COLUMN tb_content_image_edit_candidate.f_adopted_body_id IS '采用事务一次写入的新工作正文ID，不能覆盖后来人工稿';


COMMIT;
