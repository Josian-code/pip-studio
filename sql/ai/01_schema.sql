-- Pip Studio ai schema.
-- Module: 模型配置模块
-- Source: module-first SQL baseline split from the previous monolithic baseline.
-- Boundary: structure, indexes, sequences, functions and database comments only.

BEGIN;

CREATE TABLE IF NOT EXISTS tb_workspace_model_profile (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_profile_id varchar(128) NOT NULL, -- 模型配置业务 ID
    f_profile_type varchar(32) NOT NULL, -- 模型配置类型：llm/image/preference
    f_profile_name varchar(255), -- 模型配置名称
    f_provider varchar(64), -- 供应商或协议
    f_base_url text, -- 模型 Base URL
    f_model varchar(255), -- 模型名称
    f_api_key text, -- API Key 或密钥引用
    f_api_secret text, -- API Secret 或密钥引用
    f_is_active boolean NOT NULL DEFAULT false, -- 是否当前激活配置
    f_is_strategy boolean NOT NULL DEFAULT false, -- 是否策略阶段文本模型
    f_is_executor boolean NOT NULL DEFAULT false, -- 是否执行阶段文本模型
    f_status varchar(32) DEFAULT 'active', -- 配置状态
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

COMMENT ON TABLE tb_workspace_model_profile IS 'Workspace 模型与成员服务偏好配置表';
COMMENT ON COLUMN tb_workspace_model_profile.f_id IS '主键 ID';
COMMENT ON COLUMN tb_workspace_model_profile.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_workspace_model_profile.f_profile_id IS '模型配置业务 ID';
COMMENT ON COLUMN tb_workspace_model_profile.f_profile_type IS '模型配置类型：llm/image/preference';
COMMENT ON COLUMN tb_workspace_model_profile.f_profile_name IS '模型配置名称';
COMMENT ON COLUMN tb_workspace_model_profile.f_provider IS '供应商或协议';
COMMENT ON COLUMN tb_workspace_model_profile.f_base_url IS '模型 Base URL';
COMMENT ON COLUMN tb_workspace_model_profile.f_model IS '模型名称';
COMMENT ON COLUMN tb_workspace_model_profile.f_api_key IS 'API Key 或密钥引用';
COMMENT ON COLUMN tb_workspace_model_profile.f_api_secret IS 'API Secret 或密钥引用';
COMMENT ON COLUMN tb_workspace_model_profile.f_is_active IS '是否当前激活配置';
COMMENT ON COLUMN tb_workspace_model_profile.f_is_strategy IS '是否策略阶段文本模型';
COMMENT ON COLUMN tb_workspace_model_profile.f_is_executor IS '是否执行阶段文本模型';
COMMENT ON COLUMN tb_workspace_model_profile.f_status IS '配置状态';
COMMENT ON COLUMN tb_workspace_model_profile.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_workspace_model_profile.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_workspace_model_profile.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_workspace_model_profile.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_workspace_model_profile.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_workspace_model_profile.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_workspace_model_profile.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_workspace_model_profile.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_managed_model_policy (
    f_id bigint NOT NULL,
    f_policy_key varchar(96) NOT NULL,
    f_name varchar(128) NOT NULL,
    f_role varchar(32) NOT NULL,
    f_protocol varchar(64) NOT NULL,
    f_spec_json jsonb NOT NULL,
    f_endpoint_identity_hash varchar(64) NOT NULL,
    f_configuration_hash varchar(64) NOT NULL,
    f_enabled boolean NOT NULL DEFAULT false,
    f_selected_default boolean NOT NULL DEFAULT false,
    f_create_user_id bigint NOT NULL,
    f_update_user_id bigint NOT NULL,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_managed_model_policy IS '全局托管模型不可变条件与可变启停、默认控制表；非 Workspace 资产，不存秘密';
COMMENT ON COLUMN tb_managed_model_policy.f_id IS '不可变策略版本 ID';
COMMENT ON COLUMN tb_managed_model_policy.f_policy_key IS '全局永久策略键；相同键禁止改写模型和条件';
COMMENT ON COLUMN tb_managed_model_policy.f_name IS '随策略冻结的展示名称';
COMMENT ON COLUMN tb_managed_model_policy.f_role IS '模型角色：strategy/executor/image；不支持视频或音频生产';
COMMENT ON COLUMN tb_managed_model_policy.f_protocol IS '已实现的外部模型协议标识';
COMMENT ON COLUMN tb_managed_model_policy.f_spec_json IS '规范化调用条件 JSONB，含格式版本、部署引用、模型、规格上限和数据处理说明；不含密钥';
COMMENT ON COLUMN tb_managed_model_policy.f_endpoint_identity_hash IS '创建时绑定的部署引用、协议及规范化目标地址 SHA-256 摘要，不含秘密';
COMMENT ON COLUMN tb_managed_model_policy.f_configuration_hash IS '角色、协议、端点身份及调用条件的 SHA-256 摘要';
COMMENT ON COLUMN tb_managed_model_policy.f_enabled IS '后续选择是否启用；不代表网络验证、预算批准或生产就绪';
COMMENT ON COLUMN tb_managed_model_policy.f_selected_default IS '是否当前角色默认；停用仍保留，禁止静默回退其他模型';
COMMENT ON COLUMN tb_managed_model_policy.f_create_user_id IS '登记策略的管理员 ID';
COMMENT ON COLUMN tb_managed_model_policy.f_update_user_id IS '最近更改控制状态的管理员 ID';
COMMENT ON COLUMN tb_managed_model_policy.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_managed_model_policy.f_version IS '启停和默认控制的乐观锁版本号，不是可改写的模型版本';
COMMENT ON COLUMN tb_managed_model_policy.f_deleted IS '逻辑删除标记；本模块不提供删除入口';
COMMENT ON COLUMN tb_managed_model_policy.f_create_time IS '策略登记时间';
COMMENT ON COLUMN tb_managed_model_policy.f_update_time IS '控制状态更新时间';

CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_managed_model_policy_key
    ON tb_managed_model_policy (f_policy_key);

CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_managed_model_policy_default
    ON tb_managed_model_policy (f_role)
    WHERE f_selected_default = true AND f_deleted = 0;

CREATE INDEX IF NOT EXISTS idx_tb_managed_model_policy_role
    ON tb_managed_model_policy (f_role, f_create_time DESC, f_id DESC)
    WHERE f_deleted = 0;

CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_workspace_model_profile_id ON tb_workspace_model_profile (f_workspace_id, f_profile_type, f_profile_id) WHERE f_deleted = 0 AND f_status = 'active';

CREATE INDEX IF NOT EXISTS idx_tb_workspace_model_profile_workspace ON tb_workspace_model_profile (f_workspace_id, f_profile_type, f_is_active, f_deleted);

COMMIT;
