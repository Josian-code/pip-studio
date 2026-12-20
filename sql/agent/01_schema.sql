-- Pip Studio agent schema.
-- Module: Agent 会话和工具执行模块
-- Source: module-first SQL baseline split from the previous monolithic baseline.
-- Boundary: structure, indexes, sequences, functions and database comments only.

BEGIN;

CREATE TABLE IF NOT EXISTS tb_agent_session (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_user_id bigint, -- 用户 ID
    f_agent_key varchar(128), -- Agent key
    f_session_key varchar(255), -- 会话 key
    f_status varchar(32) DEFAULT 'active', -- 会话状态
    f_summary_json text DEFAULT '{}', -- 会话摘要 JSON
    f_state_json text DEFAULT '{}', -- 会话状态 JSON
    f_trace_id varchar(128), -- 追踪 ID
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

COMMENT ON TABLE tb_agent_session IS 'Workspace 智能运营助手会话表';
COMMENT ON COLUMN tb_agent_session.f_id IS '主键 ID';
COMMENT ON COLUMN tb_agent_session.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_agent_session.f_user_id IS '用户 ID';
COMMENT ON COLUMN tb_agent_session.f_agent_key IS 'Agent key';
COMMENT ON COLUMN tb_agent_session.f_session_key IS '会话 key';
COMMENT ON COLUMN tb_agent_session.f_status IS '会话状态';
COMMENT ON COLUMN tb_agent_session.f_summary_json IS '会话摘要 JSON';
COMMENT ON COLUMN tb_agent_session.f_state_json IS '会话状态 JSON';
COMMENT ON COLUMN tb_agent_session.f_trace_id IS '追踪 ID';
COMMENT ON COLUMN tb_agent_session.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_agent_session.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_agent_session.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_agent_session.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_agent_session.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_agent_session.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_agent_session.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_agent_session.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_agent_turn (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_agent_session_id bigint NOT NULL, -- Agent 会话 ID
    f_source_turn_id bigint, -- 来源会话轮次 ID
    f_user_id bigint, -- 用户 ID
    f_turn_seq bigint, -- 轮次序号
    f_user_message text, -- 用户消息
    f_plan_json text DEFAULT '{}', -- 执行计划 JSON
    f_assistant_text text, -- 助手回复
    f_cards_json text DEFAULT '[]', -- 卡片 JSON
    f_status varchar(32) DEFAULT 'active', -- 轮次状态
    f_trace_id varchar(128), -- 追踪 ID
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

COMMENT ON TABLE tb_agent_turn IS 'Agent 会话轮次、计划、回复和卡片表';
COMMENT ON COLUMN tb_agent_turn.f_id IS '主键 ID';
COMMENT ON COLUMN tb_agent_turn.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_agent_turn.f_agent_session_id IS 'Agent 会话 ID';
COMMENT ON COLUMN tb_agent_turn.f_source_turn_id IS '来源会话轮次 ID';
COMMENT ON COLUMN tb_agent_turn.f_user_id IS '用户 ID';
COMMENT ON COLUMN tb_agent_turn.f_turn_seq IS '轮次序号';
COMMENT ON COLUMN tb_agent_turn.f_user_message IS '用户消息';
COMMENT ON COLUMN tb_agent_turn.f_plan_json IS '执行计划 JSON';
COMMENT ON COLUMN tb_agent_turn.f_assistant_text IS '助手回复';
COMMENT ON COLUMN tb_agent_turn.f_cards_json IS '卡片 JSON';
COMMENT ON COLUMN tb_agent_turn.f_status IS '轮次状态';
COMMENT ON COLUMN tb_agent_turn.f_trace_id IS '追踪 ID';
COMMENT ON COLUMN tb_agent_turn.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_agent_turn.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_agent_turn.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_agent_turn.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_agent_turn.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_agent_turn.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_agent_turn.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_agent_turn.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_tool_execution (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_agent_session_id bigint, -- Agent 会话 ID
    f_agent_turn_id bigint, -- Agent 轮次 ID
    f_command_id bigint, -- Command ID
    f_job_id bigint, -- Job ID
    f_tool_key varchar(128), -- 工具 key
    f_tool_definition_key varchar(128), -- 工具定义 key
    f_input_json text DEFAULT '{}', -- 输入 JSON
    f_output_json text DEFAULT '{}', -- 输出 JSON
    f_observation_json text DEFAULT '{}', -- 观察结果 JSON
    f_status varchar(32) DEFAULT 'active', -- 调用状态
    f_error_message text, -- 错误消息
    f_trace_id varchar(128), -- 追踪 ID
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

COMMENT ON TABLE tb_tool_execution IS 'Tool、Skill 和外部工具执行记录表';
COMMENT ON COLUMN tb_tool_execution.f_id IS '主键 ID';
COMMENT ON COLUMN tb_tool_execution.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_tool_execution.f_agent_session_id IS 'Agent 会话 ID';
COMMENT ON COLUMN tb_tool_execution.f_agent_turn_id IS 'Agent 轮次 ID';
COMMENT ON COLUMN tb_tool_execution.f_command_id IS 'Command ID';
COMMENT ON COLUMN tb_tool_execution.f_job_id IS 'Job ID';
COMMENT ON COLUMN tb_tool_execution.f_tool_key IS '工具 key';
COMMENT ON COLUMN tb_tool_execution.f_tool_definition_key IS '工具定义 key';
COMMENT ON COLUMN tb_tool_execution.f_input_json IS '输入 JSON';
COMMENT ON COLUMN tb_tool_execution.f_output_json IS '输出 JSON';
COMMENT ON COLUMN tb_tool_execution.f_observation_json IS '观察结果 JSON';
COMMENT ON COLUMN tb_tool_execution.f_status IS '调用状态';
COMMENT ON COLUMN tb_tool_execution.f_error_message IS '错误消息';
COMMENT ON COLUMN tb_tool_execution.f_trace_id IS '追踪 ID';
COMMENT ON COLUMN tb_tool_execution.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_tool_execution.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_tool_execution.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_tool_execution.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_tool_execution.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_tool_execution.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_tool_execution.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_tool_execution.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_assistant_turn (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL DEFAULT 0, -- 工作空间 ID
    f_user_id bigint, -- 用户 ID
    f_user_message text, -- 用户消息
    f_assistant_text text, -- 助手回复
    f_cards_json text DEFAULT '[]', -- 卡片 JSON
    f_status varchar(32) DEFAULT 'active', -- 记录状态
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_assistant_turn IS '兼容助手对话轮次记录表';
COMMENT ON COLUMN tb_assistant_turn.f_id IS '主键 ID';
COMMENT ON COLUMN tb_assistant_turn.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_assistant_turn.f_user_id IS '用户 ID';
COMMENT ON COLUMN tb_assistant_turn.f_user_message IS '用户消息';
COMMENT ON COLUMN tb_assistant_turn.f_assistant_text IS '助手回复';
COMMENT ON COLUMN tb_assistant_turn.f_cards_json IS '卡片 JSON';
COMMENT ON COLUMN tb_assistant_turn.f_status IS '记录状态';
COMMENT ON COLUMN tb_assistant_turn.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_assistant_turn.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_assistant_turn.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_assistant_turn.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_assistant_turn.f_update_time IS '更新时间';


CREATE INDEX IF NOT EXISTS idx_tb_agent_session_workspace_user ON tb_agent_session (f_workspace_id, f_user_id, f_status);

CREATE INDEX IF NOT EXISTS idx_tb_agent_turn_workspace_session ON tb_agent_turn (f_workspace_id, f_agent_session_id, f_turn_seq);

CREATE INDEX IF NOT EXISTS idx_tb_tool_execution_workspace_turn ON tb_tool_execution (f_workspace_id, f_agent_turn_id, f_status);

-- 助手请求按工作空间和操作者定位，清除对话后仍需识别重放及原设备回执。
CREATE INDEX IF NOT EXISTS idx_agent_turn_owner_trace
    ON tb_agent_turn (f_workspace_id, f_user_id, f_trace_id) WHERE f_source_turn_id = 0;
CREATE INDEX IF NOT EXISTS idx_agent_session_active_recent
    ON tb_agent_session (f_workspace_id, f_user_id, f_agent_key, f_update_time DESC, f_id DESC)
    WHERE f_deleted = 0 AND f_status = 'active';

CREATE INDEX IF NOT EXISTS idx_agent_turn_active_owner
    ON tb_agent_turn (f_workspace_id, f_user_id, f_create_time)
    WHERE f_status = 'running' AND f_deleted = 0 AND f_source_turn_id = 0;

COMMIT;
