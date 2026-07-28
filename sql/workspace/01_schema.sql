-- Pip Studio workspace schema.
-- Module: Workspace 租户模块
-- Source: module-first SQL baseline split from the previous monolithic baseline.
-- Boundary: structure, indexes, sequences, functions and database comments only.

BEGIN;

CREATE TABLE IF NOT EXISTS tb_workspace (
    f_id bigint NOT NULL, -- 主键 ID
    f_name varchar(255), -- 工作空间名称
    f_owner_user_id bigint, -- 工作空间所有者用户 ID
    f_default_timezone varchar(64) DEFAULT 'Asia/Shanghai', -- 默认时区
    f_status varchar(32) DEFAULT 'active', -- 工作空间状态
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

COMMENT ON TABLE tb_workspace IS 'Workspace 租户、运营组织和业务资产归属表';
COMMENT ON COLUMN tb_workspace.f_id IS '主键 ID';
COMMENT ON COLUMN tb_workspace.f_name IS '工作空间名称';
COMMENT ON COLUMN tb_workspace.f_owner_user_id IS '工作空间所有者用户 ID';
COMMENT ON COLUMN tb_workspace.f_default_timezone IS '默认时区';
COMMENT ON COLUMN tb_workspace.f_status IS '工作空间状态';
COMMENT ON COLUMN tb_workspace.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_workspace.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_workspace.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_workspace.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_workspace.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_workspace.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_workspace.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_workspace.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_workspace_member (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_user_id bigint NOT NULL, -- 用户 ID
    f_role varchar(32) DEFAULT 'member', -- 成员角色
    f_status varchar(32) DEFAULT 'active', -- 成员状态
    f_invited_by_user_id bigint DEFAULT 0, -- 邀请人用户 ID
    f_joined_time timestamp, -- 加入时间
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

COMMENT ON TABLE tb_workspace_member IS 'Workspace 成员、角色和加入状态表';
COMMENT ON COLUMN tb_workspace_member.f_id IS '主键 ID';
COMMENT ON COLUMN tb_workspace_member.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_workspace_member.f_user_id IS '用户 ID';
COMMENT ON COLUMN tb_workspace_member.f_role IS '成员角色';
COMMENT ON COLUMN tb_workspace_member.f_status IS '成员状态';
COMMENT ON COLUMN tb_workspace_member.f_invited_by_user_id IS '邀请人用户 ID';
COMMENT ON COLUMN tb_workspace_member.f_joined_time IS '加入时间';
COMMENT ON COLUMN tb_workspace_member.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_workspace_member.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_workspace_member.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_workspace_member.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_workspace_member.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_workspace_member.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_workspace_member.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_workspace_member.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_workspace_invite_record (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_inviter_user_id bigint NOT NULL, -- 邀请人用户 ID
    f_invitee_user_id bigint DEFAULT 0, -- 被邀请用户 ID
    f_invitee_name varchar(128), -- 被邀请人展示名
    f_invite_code varchar(64), -- 邀请码
    f_invite_link text, -- 邀请链接
    f_status varchar(32) DEFAULT 'pending', -- 邀请状态
    f_joined_time timestamp, -- 加入时间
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

COMMENT ON TABLE tb_workspace_invite_record IS 'Workspace 邀请记录表';
COMMENT ON COLUMN tb_workspace_invite_record.f_id IS '主键 ID';
COMMENT ON COLUMN tb_workspace_invite_record.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_workspace_invite_record.f_inviter_user_id IS '邀请人用户 ID';
COMMENT ON COLUMN tb_workspace_invite_record.f_invitee_user_id IS '被邀请用户 ID';
COMMENT ON COLUMN tb_workspace_invite_record.f_invitee_name IS '被邀请人展示名';
COMMENT ON COLUMN tb_workspace_invite_record.f_invite_code IS '邀请码';
COMMENT ON COLUMN tb_workspace_invite_record.f_invite_link IS '邀请链接';
COMMENT ON COLUMN tb_workspace_invite_record.f_status IS '邀请状态';
COMMENT ON COLUMN tb_workspace_invite_record.f_joined_time IS '加入时间';
COMMENT ON COLUMN tb_workspace_invite_record.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_workspace_invite_record.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_workspace_invite_record.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_workspace_invite_record.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_workspace_invite_record.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_workspace_invite_record.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_workspace_invite_record.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_workspace_invite_record.f_update_time IS '更新时间';


CREATE INDEX IF NOT EXISTS idx_workspace_invite_inviter ON tb_workspace_invite_record (f_workspace_id, f_inviter_user_id);

CREATE INDEX IF NOT EXISTS idx_workspace_invite_code ON tb_workspace_invite_record (f_invite_code);

CREATE INDEX IF NOT EXISTS idx_tb_workspace_owner ON tb_workspace (f_owner_user_id, f_deleted);

CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_workspace_member_user ON tb_workspace_member (f_workspace_id, f_user_id) WHERE f_deleted = 0;

COMMIT;
