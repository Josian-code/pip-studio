-- Pip Studio audit schema.
-- Module: 审计模块
-- Source: module-first SQL baseline split from the previous monolithic baseline.
-- Boundary: structure, indexes, sequences, functions and database comments only.

BEGIN;

CREATE TABLE IF NOT EXISTS tb_audit_log (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL DEFAULT 0, -- 工作空间 ID
    f_operator_user_id bigint, -- 操作者用户 ID
    f_request_source varchar(64), -- 请求来源
    f_resource_type varchar(96), -- 资源类型
    f_resource_id bigint, -- 资源 ID
    f_action varchar(96), -- 操作动作
    f_before_status varchar(64), -- 操作前状态
    f_after_status varchar(64), -- 操作后状态
    f_result varchar(32), -- 操作结果
    f_code varchar(128), -- 结果码
    f_trace_id varchar(128), -- 追踪 ID
    f_command_id bigint, -- Command ID
    f_job_id bigint, -- Job ID
    f_summary_json text DEFAULT '{}', -- 审计摘要 JSON
    f_status varchar(32) DEFAULT 'active', -- 记录状态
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

COMMENT ON TABLE tb_audit_log IS '操作、安全、模型、工具和发布审计日志表';
COMMENT ON COLUMN tb_audit_log.f_id IS '主键 ID';
COMMENT ON COLUMN tb_audit_log.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_audit_log.f_operator_user_id IS '操作者用户 ID';
COMMENT ON COLUMN tb_audit_log.f_request_source IS '请求来源';
COMMENT ON COLUMN tb_audit_log.f_resource_type IS '资源类型';
COMMENT ON COLUMN tb_audit_log.f_resource_id IS '资源 ID';
COMMENT ON COLUMN tb_audit_log.f_action IS '操作动作';
COMMENT ON COLUMN tb_audit_log.f_before_status IS '操作前状态';
COMMENT ON COLUMN tb_audit_log.f_after_status IS '操作后状态';
COMMENT ON COLUMN tb_audit_log.f_result IS '操作结果';
COMMENT ON COLUMN tb_audit_log.f_code IS '结果码';
COMMENT ON COLUMN tb_audit_log.f_trace_id IS '追踪 ID';
COMMENT ON COLUMN tb_audit_log.f_command_id IS 'Command ID';
COMMENT ON COLUMN tb_audit_log.f_job_id IS 'Job ID';
COMMENT ON COLUMN tb_audit_log.f_summary_json IS '审计摘要 JSON';
COMMENT ON COLUMN tb_audit_log.f_status IS '记录状态';
COMMENT ON COLUMN tb_audit_log.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_audit_log.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_audit_log.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_audit_log.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_audit_log.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_audit_log.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_audit_log.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_audit_log.f_update_time IS '更新时间';


CREATE INDEX IF NOT EXISTS idx_tb_audit_log_workspace_trace ON tb_audit_log (f_workspace_id, f_trace_id, f_create_time DESC);

COMMIT;
