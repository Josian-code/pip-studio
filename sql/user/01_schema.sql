-- Pip Studio user schema.
-- Module: 用户身份模块
-- Source: module-first SQL baseline split from the previous monolithic baseline.
-- Boundary: structure, indexes, sequences, functions and database comments only.

BEGIN;

CREATE TABLE IF NOT EXISTS tb_user (
    f_id bigint NOT NULL, -- 主键 ID
    f_name varchar(128), -- 用户名
    f_nickname varchar(128), -- 用户昵称
    f_password_text varchar(255), -- 登录密码占位
    f_wx_openid varchar(255), -- 微信 OpenID 或本地登录标识
    f_role varchar(32) DEFAULT 'user', -- 用户角色
    f_status varchar(32) DEFAULT 'active', -- 用户状态
    f_avatar_url text, -- 头像地址
    f_phone varchar(32), -- 手机号
    f_email varchar(255), -- 邮箱
    f_intro text, -- 个人简介
    f_subscription_name varchar(64) DEFAULT '基础版', -- 订阅级别名称
    f_subscription_expires_at varchar(32), -- 订阅到期日期
    f_wechat_name varchar(128), -- 微信昵称
    f_qq_openid varchar(255), -- QQ OpenID
    f_qq_name varchar(128), -- QQ 昵称
    f_onboarding_completed boolean NOT NULL DEFAULT false, -- 是否完成新手引导
    f_onboarding_step integer NOT NULL DEFAULT 0, -- 新手引导步骤
    f_onboarding_draft_json text DEFAULT '{}', -- 新手引导草稿 JSON
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_user IS '用户登录身份、个人资料和新手引导状态表';
COMMENT ON COLUMN tb_user.f_id IS '主键 ID';
COMMENT ON COLUMN tb_user.f_name IS '用户名';
COMMENT ON COLUMN tb_user.f_nickname IS '用户昵称';
COMMENT ON COLUMN tb_user.f_password_text IS '登录密码占位';
COMMENT ON COLUMN tb_user.f_wx_openid IS '微信 OpenID 或本地登录标识';
COMMENT ON COLUMN tb_user.f_role IS '用户角色';
COMMENT ON COLUMN tb_user.f_status IS '用户状态';
COMMENT ON COLUMN tb_user.f_avatar_url IS '头像地址';
COMMENT ON COLUMN tb_user.f_phone IS '手机号';
COMMENT ON COLUMN tb_user.f_email IS '邮箱';
COMMENT ON COLUMN tb_user.f_intro IS '个人简介';
COMMENT ON COLUMN tb_user.f_subscription_name IS '订阅级别名称';
COMMENT ON COLUMN tb_user.f_subscription_expires_at IS '订阅到期日期';
COMMENT ON COLUMN tb_user.f_wechat_name IS '微信昵称';
COMMENT ON COLUMN tb_user.f_qq_openid IS 'QQ OpenID';
COMMENT ON COLUMN tb_user.f_qq_name IS 'QQ 昵称';
COMMENT ON COLUMN tb_user.f_onboarding_completed IS '是否完成新手引导';
COMMENT ON COLUMN tb_user.f_onboarding_step IS '新手引导步骤';
COMMENT ON COLUMN tb_user.f_onboarding_draft_json IS '新手引导草稿 JSON';
COMMENT ON COLUMN tb_user.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_user.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_user.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_user.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_user.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_user_device (
    f_id bigint NOT NULL, -- 主键 ID
    f_user_id bigint NOT NULL, -- 用户 ID
    f_device_key varchar(128) NOT NULL, -- 设备稳定标识
    f_device_name varchar(128), -- 设备名称
    f_ip_address varchar(64), -- 客户端 IP
    f_user_agent text, -- User-Agent
    f_token_digest varchar(128), -- 认证 token 摘要
    f_current boolean NOT NULL DEFAULT false, -- 是否当前会话
    f_status varchar(32) DEFAULT 'active', -- 设备状态
    f_last_login_time timestamp, -- 最近登录时间
    f_last_active_time timestamp, -- 最近活跃时间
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

COMMENT ON TABLE tb_user_device IS '用户登录设备和 token 摘要状态表';
COMMENT ON COLUMN tb_user_device.f_id IS '主键 ID';
COMMENT ON COLUMN tb_user_device.f_user_id IS '用户 ID';
COMMENT ON COLUMN tb_user_device.f_device_key IS '设备稳定标识';
COMMENT ON COLUMN tb_user_device.f_device_name IS '设备名称';
COMMENT ON COLUMN tb_user_device.f_ip_address IS '客户端 IP';
COMMENT ON COLUMN tb_user_device.f_user_agent IS 'User-Agent';
COMMENT ON COLUMN tb_user_device.f_token_digest IS '认证 token 摘要';
COMMENT ON COLUMN tb_user_device.f_current IS '是否当前会话';
COMMENT ON COLUMN tb_user_device.f_status IS '设备状态';
COMMENT ON COLUMN tb_user_device.f_last_login_time IS '最近登录时间';
COMMENT ON COLUMN tb_user_device.f_last_active_time IS '最近活跃时间';
COMMENT ON COLUMN tb_user_device.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_user_device.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_user_device.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_user_device.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_user_device.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_user_device.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_user_device.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_user_device.f_update_time IS '更新时间';


CREATE INDEX IF NOT EXISTS idx_user_device_user_status ON tb_user_device (f_user_id, f_status);

CREATE UNIQUE INDEX IF NOT EXISTS uk_user_device_key ON tb_user_device (f_user_id, f_device_key);

CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_user_name_lower ON tb_user (lower(f_name)) WHERE f_deleted = 0 AND f_name IS NOT NULL;

COMMIT;
