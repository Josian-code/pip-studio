-- Pip Studio ai schema.
-- Module: 模型配置模块
-- Source: module-first SQL baseline split from the previous monolithic baseline.
-- Boundary: structure, indexes, sequences, functions and database comments only.

BEGIN;

CREATE TABLE IF NOT EXISTS tb_workspace_model_profile (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_profile_id varchar(128) NOT NULL, -- 模型配置业务 ID
    f_profile_type varchar(32) NOT NULL, -- 模型配置类型：llm/image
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

COMMENT ON TABLE tb_workspace_model_profile IS 'Workspace 文本模型和图片模型配置表';
COMMENT ON COLUMN tb_workspace_model_profile.f_id IS '主键 ID';
COMMENT ON COLUMN tb_workspace_model_profile.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_workspace_model_profile.f_profile_id IS '模型配置业务 ID';
COMMENT ON COLUMN tb_workspace_model_profile.f_profile_type IS '模型配置类型：llm/image';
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


CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_workspace_model_profile_id ON tb_workspace_model_profile (f_workspace_id, f_profile_type, f_profile_id) WHERE f_deleted = 0 AND f_status = 'active';

CREATE INDEX IF NOT EXISTS idx_tb_workspace_model_profile_workspace ON tb_workspace_model_profile (f_workspace_id, f_profile_type, f_is_active, f_deleted);

COMMIT;
