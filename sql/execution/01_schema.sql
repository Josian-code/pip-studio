-- Pip Studio execution schema.
-- Module: Command 和 Job 执行模块
-- Source: module-first SQL baseline split from the previous monolithic baseline.
-- Boundary: structure, indexes, sequences, functions and database comments only.

BEGIN;

CREATE TABLE IF NOT EXISTS tb_command_request (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_operator_user_id bigint, -- 操作者用户 ID
    f_active_platform_account_id bigint, -- 当前平台账号 ID
    f_command_type varchar(96), -- Command 类型
    f_command_source varchar(64), -- Command 来源
    f_idempotency_key varchar(255), -- 幂等键
    f_status varchar(32) DEFAULT 'pending', -- Command 状态
    f_risk_level varchar(32), -- 风险等级
    f_requires_confirmation boolean NOT NULL DEFAULT false, -- 是否需要确认
    f_confirmed_time timestamp, -- 确认时间
    f_request_json text DEFAULT '{}', -- 请求 JSON
    f_operating_brief_snapshot_id bigint, -- 运营快照 ID
    f_policy_snapshot_json text DEFAULT '{}', -- 策略快照 JSON
    f_quota_reservation_id bigint, -- 额度预占 ID
    f_result_json text DEFAULT '{}', -- 执行结果 JSON
    f_error_code varchar(128), -- 错误码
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

COMMENT ON TABLE tb_command_request IS '页面、Agent、定时任务和开放接口发起的受控意图表';
COMMENT ON COLUMN tb_command_request.f_id IS '主键 ID';
COMMENT ON COLUMN tb_command_request.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_command_request.f_operator_user_id IS '操作者用户 ID';
COMMENT ON COLUMN tb_command_request.f_active_platform_account_id IS '当前平台账号 ID';
COMMENT ON COLUMN tb_command_request.f_command_type IS 'Command 类型';
COMMENT ON COLUMN tb_command_request.f_command_source IS 'Command 来源';
COMMENT ON COLUMN tb_command_request.f_idempotency_key IS '幂等键';
COMMENT ON COLUMN tb_command_request.f_status IS 'Command 状态';
COMMENT ON COLUMN tb_command_request.f_risk_level IS '风险等级';
COMMENT ON COLUMN tb_command_request.f_requires_confirmation IS '是否需要确认';
COMMENT ON COLUMN tb_command_request.f_confirmed_time IS '确认时间';
COMMENT ON COLUMN tb_command_request.f_request_json IS '请求 JSON';
COMMENT ON COLUMN tb_command_request.f_operating_brief_snapshot_id IS '运营快照 ID';
COMMENT ON COLUMN tb_command_request.f_policy_snapshot_json IS '策略快照 JSON';
COMMENT ON COLUMN tb_command_request.f_quota_reservation_id IS '额度预占 ID';
COMMENT ON COLUMN tb_command_request.f_result_json IS '执行结果 JSON';
COMMENT ON COLUMN tb_command_request.f_error_code IS '错误码';
COMMENT ON COLUMN tb_command_request.f_error_message IS '错误消息';
COMMENT ON COLUMN tb_command_request.f_trace_id IS '追踪 ID';
COMMENT ON COLUMN tb_command_request.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_command_request.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_command_request.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_command_request.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_command_request.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_command_request.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_command_request.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_command_request.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_command_confirmation (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_command_id bigint NOT NULL, -- Command ID
    f_confirmation_type varchar(64), -- 确认类型
    f_status varchar(32) DEFAULT 'pending', -- 确认状态
    f_prompt_json text DEFAULT '{}', -- 确认提示 JSON
    f_decision_json text DEFAULT '{}', -- 决策 JSON
    f_confirm_user_id bigint, -- 确认用户 ID
    f_confirm_time timestamp, -- 确认时间
    f_record_status varchar(32) DEFAULT 'active', -- 记录状态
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

COMMENT ON TABLE tb_command_confirmation IS '高风险或高成本 Command 的确认记录表';
COMMENT ON COLUMN tb_command_confirmation.f_id IS '主键 ID';
COMMENT ON COLUMN tb_command_confirmation.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_command_confirmation.f_command_id IS 'Command ID';
COMMENT ON COLUMN tb_command_confirmation.f_confirmation_type IS '确认类型';
COMMENT ON COLUMN tb_command_confirmation.f_status IS '确认状态';
COMMENT ON COLUMN tb_command_confirmation.f_prompt_json IS '确认提示 JSON';
COMMENT ON COLUMN tb_command_confirmation.f_decision_json IS '决策 JSON';
COMMENT ON COLUMN tb_command_confirmation.f_confirm_user_id IS '确认用户 ID';
COMMENT ON COLUMN tb_command_confirmation.f_confirm_time IS '确认时间';
COMMENT ON COLUMN tb_command_confirmation.f_record_status IS '记录状态';
COMMENT ON COLUMN tb_command_confirmation.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_command_confirmation.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_command_confirmation.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_command_confirmation.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_command_confirmation.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_command_confirmation.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_command_confirmation.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_command_confirmation.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_job (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL DEFAULT 0, -- 工作空间 ID
    f_command_id bigint, -- Command ID
    f_parent_job_id bigint, -- 父 Job ID
    f_job_key varchar(255), -- Job 幂等键
    f_trace_id varchar(128), -- 追踪 ID
    f_user_id bigint, -- 操作者用户 ID
    f_account_id bigint, -- 平台账号 ID
    f_article_id bigint, -- 关联文章 ID
    f_type varchar(96), -- 任务类型
    f_status varchar(32) DEFAULT 'queued', -- 任务状态
    f_input_json text DEFAULT '{}', -- 任务输入 JSON
    f_output_json text DEFAULT '{}', -- 任务输出 JSON
    f_message text, -- 任务消息
    f_attempts integer NOT NULL DEFAULT 0, -- 已尝试次数
    f_max_attempts integer NOT NULL DEFAULT 1, -- 最大尝试次数
    f_timeout_seconds integer, -- 超时时间秒数
    f_cancel_requested boolean NOT NULL DEFAULT false, -- 是否请求取消
    f_cancel_requested_at varchar(64), -- 请求取消时间
    f_started_at varchar(64), -- 开始执行时间
    f_finished_at varchar(64), -- 完成时间
    f_worker_id varchar(128), -- 执行节点 ID
    f_execution_token varchar(64), -- 本次领取生成的执行令牌
    f_lease_expires_at varchar(64), -- 租约过期时间
    f_lease_owner varchar(128), -- Job 租约持有者
    f_lease_expire_time varchar(64), -- Job 租约过期时间
    f_last_heartbeat_time varchar(64), -- Job 最后心跳时间
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

ALTER TABLE tb_job
    ADD COLUMN IF NOT EXISTS f_execution_token varchar(64);

COMMENT ON TABLE tb_job IS '异步 Job 状态、租约、进度和执行结果表';
COMMENT ON COLUMN tb_job.f_id IS '主键 ID';
COMMENT ON COLUMN tb_job.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_job.f_command_id IS 'Command ID';
COMMENT ON COLUMN tb_job.f_parent_job_id IS '父 Job ID';
COMMENT ON COLUMN tb_job.f_job_key IS 'Job 幂等键';
COMMENT ON COLUMN tb_job.f_trace_id IS '追踪 ID';
COMMENT ON COLUMN tb_job.f_user_id IS '操作者用户 ID';
COMMENT ON COLUMN tb_job.f_account_id IS '平台账号 ID';
COMMENT ON COLUMN tb_job.f_article_id IS '关联文章 ID';
COMMENT ON COLUMN tb_job.f_type IS '任务类型';
COMMENT ON COLUMN tb_job.f_status IS '任务状态';
COMMENT ON COLUMN tb_job.f_input_json IS '任务输入 JSON';
COMMENT ON COLUMN tb_job.f_output_json IS '任务输出 JSON';
COMMENT ON COLUMN tb_job.f_message IS '任务消息';
COMMENT ON COLUMN tb_job.f_attempts IS '已尝试次数';
COMMENT ON COLUMN tb_job.f_max_attempts IS '最大尝试次数';
COMMENT ON COLUMN tb_job.f_timeout_seconds IS '超时时间秒数';
COMMENT ON COLUMN tb_job.f_cancel_requested IS '是否请求取消';
COMMENT ON COLUMN tb_job.f_cancel_requested_at IS '请求取消时间';
COMMENT ON COLUMN tb_job.f_started_at IS '开始执行时间';
COMMENT ON COLUMN tb_job.f_finished_at IS '完成时间';
COMMENT ON COLUMN tb_job.f_worker_id IS '执行节点 ID';
COMMENT ON COLUMN tb_job.f_execution_token IS '本次领取生成的执行令牌，用于阻止旧 Worker 越权续租或提交终态';
COMMENT ON COLUMN tb_job.f_lease_expires_at IS '租约过期时间';
COMMENT ON COLUMN tb_job.f_lease_owner IS 'Job 租约持有者';
COMMENT ON COLUMN tb_job.f_lease_expire_time IS 'Job 租约过期时间';
COMMENT ON COLUMN tb_job.f_last_heartbeat_time IS 'Job 最后心跳时间';
COMMENT ON COLUMN tb_job.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_job.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_job.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_job.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_job.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_job_event (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_command_id bigint, -- Command ID
    f_job_id bigint NOT NULL, -- Job ID，对应 tb_job.f_id
    f_event_seq bigint NOT NULL DEFAULT 1, -- 事件序号
    f_type varchar(96), -- 事件类型
    f_stage varchar(96), -- 执行阶段
    f_message text, -- 事件消息
    f_payload_json text DEFAULT '{}', -- 事件 Payload JSON
    f_visibility varchar(32) DEFAULT 'user', -- 可见性
    f_trace_id varchar(128), -- 追踪 ID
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

COMMENT ON TABLE tb_job_event IS 'Job 执行过程事件和用户可见进度表';
COMMENT ON COLUMN tb_job_event.f_id IS '主键 ID';
COMMENT ON COLUMN tb_job_event.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_job_event.f_command_id IS 'Command ID';
COMMENT ON COLUMN tb_job_event.f_job_id IS 'Job ID，对应 tb_job.f_id';
COMMENT ON COLUMN tb_job_event.f_event_seq IS '事件序号';
COMMENT ON COLUMN tb_job_event.f_type IS '事件类型';
COMMENT ON COLUMN tb_job_event.f_stage IS '执行阶段';
COMMENT ON COLUMN tb_job_event.f_message IS '事件消息';
COMMENT ON COLUMN tb_job_event.f_payload_json IS '事件 Payload JSON';
COMMENT ON COLUMN tb_job_event.f_visibility IS '可见性';
COMMENT ON COLUMN tb_job_event.f_trace_id IS '追踪 ID';
COMMENT ON COLUMN tb_job_event.f_status IS '记录状态';
COMMENT ON COLUMN tb_job_event.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_job_event.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_job_event.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_job_event.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_job_event.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_job_event.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_job_event.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_job_event.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_job_artifact (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_command_id bigint, -- Command ID
    f_job_id bigint NOT NULL, -- Job ID，对应 tb_job.f_id
    f_artifact_type varchar(96), -- 产物类型
    f_artifact_name varchar(255), -- 产物名称
    f_storage_kind varchar(64), -- 存储类型
    f_storage_key text, -- 存储 key
    f_content_type varchar(255), -- MIME 类型
    f_checksum varchar(255), -- 校验值
    f_size_bytes bigint, -- 产物大小
    f_payload_json text DEFAULT '{}', -- 产物 Payload JSON
    f_summary_json text DEFAULT '{}', -- 产物摘要 JSON
    f_status varchar(32) DEFAULT 'active', -- 产物状态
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

COMMENT ON TABLE tb_job_artifact IS 'Job 执行产物、摘要和受控资源引用表';
COMMENT ON COLUMN tb_job_artifact.f_id IS '主键 ID';
COMMENT ON COLUMN tb_job_artifact.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_job_artifact.f_command_id IS 'Command ID';
COMMENT ON COLUMN tb_job_artifact.f_job_id IS 'Job ID，对应 tb_job.f_id';
COMMENT ON COLUMN tb_job_artifact.f_artifact_type IS '产物类型';
COMMENT ON COLUMN tb_job_artifact.f_artifact_name IS '产物名称';
COMMENT ON COLUMN tb_job_artifact.f_storage_kind IS '存储类型';
COMMENT ON COLUMN tb_job_artifact.f_storage_key IS '存储 key';
COMMENT ON COLUMN tb_job_artifact.f_content_type IS 'MIME 类型';
COMMENT ON COLUMN tb_job_artifact.f_checksum IS '校验值';
COMMENT ON COLUMN tb_job_artifact.f_size_bytes IS '产物大小';
COMMENT ON COLUMN tb_job_artifact.f_payload_json IS '产物 Payload JSON';
COMMENT ON COLUMN tb_job_artifact.f_summary_json IS '产物摘要 JSON';
COMMENT ON COLUMN tb_job_artifact.f_status IS '产物状态';
COMMENT ON COLUMN tb_job_artifact.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_job_artifact.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_job_artifact.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_job_artifact.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_job_artifact.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_job_artifact.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_job_artifact.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_job_artifact.f_update_time IS '更新时间';


CREATE INDEX IF NOT EXISTS idx_tb_command_request_workspace_status ON tb_command_request (f_workspace_id, f_status, f_create_time DESC);
CREATE INDEX IF NOT EXISTS idx_tb_job_workspace_legacy_publish
    ON tb_job (f_workspace_id, f_id)
    WHERE f_type IN ('article_publish', 'sticker_publish');
COMMENT ON INDEX idx_tb_job_workspace_legacy_publish IS '历史微信发送任务有界游标盘点，包含软删除记录';

CREATE INDEX IF NOT EXISTS idx_tb_command_publish_unsettled
    ON tb_command_request (f_command_type, f_status, f_id, f_workspace_id)
    WHERE f_confirmed_time IS NOT NULL AND f_deleted = 0;
COMMENT ON INDEX idx_tb_command_publish_unsettled IS '有界轮询已确认但尚未收敛的发布命令';

CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_command_request_workspace_idempotency
    ON tb_command_request (f_workspace_id, f_idempotency_key)
    WHERE f_deleted = 0
      AND f_idempotency_key IS NOT NULL
      AND f_idempotency_key <> ''
      AND (f_command_type LIKE 'content.%' OR f_command_type LIKE 'publish.%');
COMMENT ON INDEX ux_tb_command_request_workspace_idempotency IS '内容创作与发布空间内非空受控意图键唯一；不约束灵感采集等其他 Owner 的历史键';

CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_command_admin_permission_request
    ON tb_command_request (f_workspace_id, f_operator_user_id, f_idempotency_key)
    WHERE f_command_type = 'admin.permission.change';
COMMENT ON INDEX ux_tb_command_admin_permission_request IS '全局授权命令永久幂等键，逻辑删除不释放';

CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_confirmation_admin_permission_command
    ON tb_command_confirmation (f_command_id)
    WHERE f_confirmation_type = 'adminPermission';
COMMENT ON INDEX ux_tb_confirmation_admin_permission_command IS '每个全局授权命令只有一份确认，逻辑删除不释放';

CREATE INDEX IF NOT EXISTS idx_tb_job_workspace_status ON tb_job (f_workspace_id, f_status, f_update_time DESC);

CREATE INDEX IF NOT EXISTS idx_tb_job_workspace_operator
    ON tb_job (f_workspace_id, f_user_id, f_id DESC)
    WHERE f_deleted = 0;
COMMENT ON INDEX idx_tb_job_workspace_operator IS '按空间和操作者读取个人任务与分页记录';

CREATE INDEX IF NOT EXISTS idx_tb_job_command_settlement
    ON tb_job (f_workspace_id, f_command_id, f_type, f_status)
    WHERE f_deleted = 0;
COMMENT ON INDEX idx_tb_job_command_settlement IS '发布命令收敛扫描按空间、命令和任务状态检查';

CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_job_workspace_job_key ON tb_job (f_workspace_id, f_job_key) WHERE f_deleted = 0 AND f_job_key IS NOT NULL AND f_job_key <> '';

CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_job_execution_token ON tb_job (f_execution_token) WHERE f_deleted = 0 AND f_execution_token IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_tb_job_active_hotspot_channel
    ON tb_job ((f_input_json::jsonb ->> 'channel_key'))
    WHERE f_deleted = 0
      AND f_type = 'hotspot_global_refresh'
      AND f_status IN ('queued', 'running');

CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_job_active_hotspot_channel
    ON tb_job ((f_input_json::jsonb ->> 'channel_key'))
    WHERE f_deleted = 0
      AND f_type = 'hotspot_global_refresh'
      AND f_status IN ('queued', 'running')
      AND COALESCE(f_input_json::jsonb ->> 'channel_key', '') <> '';

CREATE INDEX IF NOT EXISTS idx_tb_job_event_workspace_job ON tb_job_event (f_workspace_id, f_job_id, f_event_seq);

CREATE INDEX IF NOT EXISTS idx_tb_job_artifact_workspace_job ON tb_job_artifact (f_workspace_id, f_job_id, f_status);

CREATE INDEX IF NOT EXISTS idx_tb_job_artifact_workspace_job_type
    ON tb_job_artifact (f_workspace_id, f_job_id, f_artifact_type, f_id)
    WHERE f_deleted = 0;

CREATE TABLE IF NOT EXISTS tb_assistant_device (
    f_id bigint PRIMARY KEY,
    f_workspace_id bigint NOT NULL,
    f_user_id bigint NOT NULL,
    f_alias varchar(80),
    f_status varchar(20) NOT NULL,
    f_challenge_hash varchar(64),
    f_credential_hash varchar(64),
    f_verification varchar(16),
    f_expires_at bigint NOT NULL,
    f_last_seen_at bigint,
    f_checked_at bigint,
    f_refresh_at bigint,
    f_capabilities text,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_assistant_device IS '本人在当前空间配对的助手设备，只保存凭据摘要';
COMMENT ON COLUMN tb_assistant_device.f_id IS '主键 ID';
COMMENT ON COLUMN tb_assistant_device.f_workspace_id IS '所属工作空间';
COMMENT ON COLUMN tb_assistant_device.f_user_id IS '设备所有人';
COMMENT ON COLUMN tb_assistant_device.f_alias IS '用户确认的设备别名';
COMMENT ON COLUMN tb_assistant_device.f_status IS 'pending / proposed / paired / revoked';
COMMENT ON COLUMN tb_assistant_device.f_challenge_hash IS '一次性配对挑战摘要';
COMMENT ON COLUMN tb_assistant_device.f_credential_hash IS '设备生成的随机密钥摘要';
COMMENT ON COLUMN tb_assistant_device.f_verification IS '两端显示的短核对码';
COMMENT ON COLUMN tb_assistant_device.f_expires_at IS '配对挑战或授权到期时间，毫秒';
COMMENT ON COLUMN tb_assistant_device.f_last_seen_at IS '最近上报时间，毫秒';
COMMENT ON COLUMN tb_assistant_device.f_checked_at IS '最近检测时间，毫秒';
COMMENT ON COLUMN tb_assistant_device.f_refresh_at IS '最近请求检测时间，毫秒';
COMMENT ON COLUMN tb_assistant_device.f_capabilities IS '已同意共享的内核状态摘要';
COMMENT ON COLUMN tb_assistant_device.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_assistant_device.f_version IS '乐观锁版本';
COMMENT ON COLUMN tb_assistant_device.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_assistant_device.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_assistant_device.f_update_time IS '更新时间';
CREATE INDEX IF NOT EXISTS idx_assistant_device_owner ON tb_assistant_device(f_workspace_id, f_user_id, f_status) WHERE f_deleted = 0;
CREATE UNIQUE INDEX IF NOT EXISTS idx_assistant_device_challenge ON tb_assistant_device(f_challenge_hash)
    WHERE f_deleted = 0 AND f_status = 'pending';
CREATE UNIQUE INDEX IF NOT EXISTS idx_assistant_device_token ON tb_assistant_device(f_credential_hash)
    WHERE f_deleted = 0 AND f_credential_hash IS NOT NULL;

COMMIT;
