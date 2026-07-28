-- Pip Studio account schema.
-- Module: 账号和发布偏好模块
-- Source: module-first SQL baseline split from the previous monolithic baseline.
-- Boundary: structure, indexes, sequences, functions and database comments only.

BEGIN;

CREATE TABLE IF NOT EXISTS tb_platform_account (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_platform_key varchar(64), -- 平台标识
    f_account_name varchar(255), -- 平台账号名称
    f_display_name varchar(255), -- 展示名称
    f_external_account_id varchar(255), -- 外部平台账号 ID
    f_author_name varchar(128), -- 默认作者署名
    f_auth_status varchar(32) DEFAULT 'unconfigured', -- 授权状态
    f_credential_ref varchar(255), -- 凭据引用标识
    f_last_auth_time timestamp, -- 最近授权时间
    f_active boolean NOT NULL DEFAULT false, -- 是否当前激活账号
    f_status varchar(32) DEFAULT 'active', -- 账号状态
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

COMMENT ON TABLE tb_platform_account IS 'Workspace 内平台账号和授权状态表';
COMMENT ON COLUMN tb_platform_account.f_id IS '主键 ID';
COMMENT ON COLUMN tb_platform_account.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_platform_account.f_platform_key IS '平台标识';
COMMENT ON COLUMN tb_platform_account.f_account_name IS '平台账号名称';
COMMENT ON COLUMN tb_platform_account.f_display_name IS '展示名称';
COMMENT ON COLUMN tb_platform_account.f_external_account_id IS '外部平台账号 ID';
COMMENT ON COLUMN tb_platform_account.f_author_name IS '默认作者署名';
COMMENT ON COLUMN tb_platform_account.f_auth_status IS '授权状态';
COMMENT ON COLUMN tb_platform_account.f_credential_ref IS '凭据引用标识';
COMMENT ON COLUMN tb_platform_account.f_last_auth_time IS '最近授权时间';
COMMENT ON COLUMN tb_platform_account.f_active IS '是否当前激活账号';
COMMENT ON COLUMN tb_platform_account.f_status IS '账号状态';
COMMENT ON COLUMN tb_platform_account.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_platform_account.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_platform_account.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_platform_account.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_platform_account.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_platform_account.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_platform_account.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_platform_account.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_account_profile (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_platform_account_id bigint NOT NULL, -- 平台账号 ID
    f_ip_positioning text, -- IP 定位
    f_domain varchar(128), -- 领域
    f_content_columns_json text DEFAULT '[]', -- 主题方向 JSON
    f_target_audience text, -- 目标读者
    f_persona varchar(128), -- 写作人格
    f_writing_style text, -- 写作风格说明
    f_visual_style text, -- 视觉风格
    f_constraint_json text DEFAULT '{}', -- 表达约束 JSON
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

COMMENT ON TABLE tb_account_profile IS '平台账号定位、受众、栏目和表达风格表';
COMMENT ON COLUMN tb_account_profile.f_id IS '主键 ID';
COMMENT ON COLUMN tb_account_profile.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_account_profile.f_platform_account_id IS '平台账号 ID';
COMMENT ON COLUMN tb_account_profile.f_ip_positioning IS 'IP 定位';
COMMENT ON COLUMN tb_account_profile.f_domain IS '领域';
COMMENT ON COLUMN tb_account_profile.f_content_columns_json IS '主题方向 JSON';
COMMENT ON COLUMN tb_account_profile.f_target_audience IS '目标读者';
COMMENT ON COLUMN tb_account_profile.f_persona IS '写作人格';
COMMENT ON COLUMN tb_account_profile.f_writing_style IS '写作风格说明';
COMMENT ON COLUMN tb_account_profile.f_visual_style IS '视觉风格';
COMMENT ON COLUMN tb_account_profile.f_constraint_json IS '表达约束 JSON';
COMMENT ON COLUMN tb_account_profile.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_account_profile.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_account_profile.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_account_profile.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_account_profile.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_account_profile.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_account_profile.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_account_profile.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_publish_preference (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_platform_account_id bigint NOT NULL, -- 平台账号 ID
    f_publish_mode varchar(64) DEFAULT 'wechat_draft', -- 发布模式
    f_frequency_rule varchar(128), -- 发布频率规则
    f_auto_publish_enabled boolean NOT NULL DEFAULT false, -- 是否启用自动发布
    f_require_confirmation boolean NOT NULL DEFAULT true, -- 是否需要确认
    f_risk_rule_json text DEFAULT '{}', -- 风险规则 JSON
    f_time_window_json text DEFAULT '{}', -- 发布时间窗口 JSON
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

COMMENT ON TABLE tb_publish_preference IS '平台账号发布偏好、确认策略和风控规则表';
COMMENT ON COLUMN tb_publish_preference.f_id IS '主键 ID';
COMMENT ON COLUMN tb_publish_preference.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_publish_preference.f_platform_account_id IS '平台账号 ID';
COMMENT ON COLUMN tb_publish_preference.f_publish_mode IS '发布模式';
COMMENT ON COLUMN tb_publish_preference.f_frequency_rule IS '发布频率规则';
COMMENT ON COLUMN tb_publish_preference.f_auto_publish_enabled IS '是否启用自动发布';
COMMENT ON COLUMN tb_publish_preference.f_require_confirmation IS '是否需要确认';
COMMENT ON COLUMN tb_publish_preference.f_risk_rule_json IS '风险规则 JSON';
COMMENT ON COLUMN tb_publish_preference.f_time_window_json IS '发布时间窗口 JSON';
COMMENT ON COLUMN tb_publish_preference.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_publish_preference.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_publish_preference.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_publish_preference.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_publish_preference.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_publish_preference.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_publish_preference.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_publish_preference.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_workspace_credential (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_credential_ref varchar(255) NOT NULL, -- 凭据引用标识
    f_credential_type varchar(64), -- 凭据类型
    f_credential_name varchar(255), -- 凭据名称
    f_secret_value text, -- 密钥值或密钥引用
    f_status varchar(32) DEFAULT 'active', -- 凭据状态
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

COMMENT ON TABLE tb_workspace_credential IS 'Workspace 内第三方凭据引用和状态表';
COMMENT ON COLUMN tb_workspace_credential.f_id IS '主键 ID';
COMMENT ON COLUMN tb_workspace_credential.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_workspace_credential.f_credential_ref IS '凭据引用标识';
COMMENT ON COLUMN tb_workspace_credential.f_credential_type IS '凭据类型';
COMMENT ON COLUMN tb_workspace_credential.f_credential_name IS '凭据名称';
COMMENT ON COLUMN tb_workspace_credential.f_secret_value IS '密钥值或密钥引用';
COMMENT ON COLUMN tb_workspace_credential.f_status IS '凭据状态';
COMMENT ON COLUMN tb_workspace_credential.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_workspace_credential.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_workspace_credential.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_workspace_credential.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_workspace_credential.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_workspace_credential.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_workspace_credential.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_workspace_credential.f_update_time IS '更新时间';


CREATE INDEX IF NOT EXISTS idx_tb_platform_account_workspace ON tb_platform_account (f_workspace_id, f_active, f_status, f_deleted);

CREATE INDEX IF NOT EXISTS idx_tb_account_profile_workspace_account ON tb_account_profile (f_workspace_id, f_platform_account_id, f_deleted);

CREATE INDEX IF NOT EXISTS idx_tb_publish_preference_workspace_account ON tb_publish_preference (f_workspace_id, f_platform_account_id, f_deleted);

CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_workspace_credential_ref ON tb_workspace_credential (f_workspace_id, f_credential_ref) WHERE f_deleted = 0;

COMMIT;
