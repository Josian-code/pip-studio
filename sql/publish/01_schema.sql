-- Pip Studio publish schema.
-- Module: 发布包模块
-- Source: module-first SQL baseline split from the previous monolithic baseline.
-- Boundary: structure, indexes, sequences, functions and database comments only.

BEGIN;

CREATE TABLE IF NOT EXISTS tb_publish_adapter_runtime_status (
    f_id bigint PRIMARY KEY,
    f_instance_id varchar(128) NOT NULL,
    f_adapter_key varchar(128) NOT NULL,
    f_deploy_version varchar(128) NOT NULL,
    f_ready boolean NOT NULL DEFAULT false,
    f_health_status varchar(32) NOT NULL DEFAULT 'unknown',
    f_circuit_state varchar(32) NOT NULL DEFAULT 'closed',
    f_heartbeat_time timestamp,
    f_failure_rate numeric(8,6) NOT NULL DEFAULT 0,
    f_average_latency_ms bigint NOT NULL DEFAULT 0,
    f_capabilities_json text NOT NULL DEFAULT '{}',
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
ALTER TABLE tb_publish_adapter_runtime_status
    ADD COLUMN IF NOT EXISTS f_refresh_time bigint NOT NULL DEFAULT 0;
COMMENT ON TABLE tb_publish_adapter_runtime_status IS '已部署发布适配器实例心跳和运行状态；无近期心跳由查询层解释为 unknown';
COMMENT ON COLUMN tb_publish_adapter_runtime_status.f_instance_id IS 'Worker/实例稳定标识';
COMMENT ON COLUMN tb_publish_adapter_runtime_status.f_adapter_key IS '代码注册表适配器稳定键';
COMMENT ON COLUMN tb_publish_adapter_runtime_status.f_deploy_version IS '实例部署版本';
COMMENT ON COLUMN tb_publish_adapter_runtime_status.f_ready IS '实例是否就绪';
COMMENT ON COLUMN tb_publish_adapter_runtime_status.f_health_status IS '适配器自身健康状态';
COMMENT ON COLUMN tb_publish_adapter_runtime_status.f_circuit_state IS '熔断状态 closed/open/halfOpen';
COMMENT ON COLUMN tb_publish_adapter_runtime_status.f_heartbeat_time IS '最近心跳时间，UTC';
COMMENT ON COLUMN tb_publish_adapter_runtime_status.f_failure_rate IS '最近窗口失败率，0 至 1';
COMMENT ON COLUMN tb_publish_adapter_runtime_status.f_average_latency_ms IS '最近窗口平均延迟毫秒';
COMMENT ON COLUMN tb_publish_adapter_runtime_status.f_capabilities_json IS '运行时能力摘要，不保存凭据和租户正文';
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_publish_adapter_runtime_instance
    ON tb_publish_adapter_runtime_status (f_instance_id, f_adapter_key) WHERE f_deleted = 0;
CREATE INDEX IF NOT EXISTS idx_tb_publish_adapter_runtime_adapter
    ON tb_publish_adapter_runtime_status (f_adapter_key, f_heartbeat_time DESC) WHERE f_deleted = 0;

CREATE TABLE IF NOT EXISTS tb_publish_package (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_content_item_id bigint, -- 内容资产 ID
    f_platform_account_id bigint, -- 平台账号 ID
    f_command_id bigint, -- Command ID
    f_job_id bigint, -- Job ID
    f_legacy_dispatch_started_time timestamp, -- 旧链一次性副作用开始标记
    f_plan_target_id bigint, -- 发布计划目标 ID
    f_scene_key varchar(128), -- 发布场景
    f_current_version_id bigint, -- 当前不可变包版本 ID
    f_package_version_no integer, -- 当前包业务版本
    f_package_type varchar(64), -- 发布包类型
    f_platform_key varchar(64), -- 平台标识
    f_content_type varchar(64), -- 内容类型
    f_title text, -- 发布标题
    f_status varchar(32) DEFAULT 'prepared', -- 发布包状态
    f_idempotency_key varchar(255), -- 幂等键
    f_package_json text DEFAULT '{}', -- 发布包 JSON
    f_policy_snapshot_json text DEFAULT '{}', -- 策略快照 JSON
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

ALTER TABLE tb_publish_package
    ADD COLUMN IF NOT EXISTS f_legacy_dispatch_started_time timestamp,
    ADD COLUMN IF NOT EXISTS f_plan_target_id bigint,
    ADD COLUMN IF NOT EXISTS f_scene_key varchar(128),
    ADD COLUMN IF NOT EXISTS f_current_version_id bigint,
    ADD COLUMN IF NOT EXISTS f_package_version_no integer;

COMMENT ON TABLE tb_publish_package IS '发布包准备事实和平台发布入口表';
COMMENT ON COLUMN tb_publish_package.f_id IS '主键 ID';
COMMENT ON COLUMN tb_publish_package.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_publish_package.f_content_item_id IS '内容资产 ID';
COMMENT ON COLUMN tb_publish_package.f_platform_account_id IS '平台账号 ID';
COMMENT ON COLUMN tb_publish_package.f_command_id IS 'Command ID';
COMMENT ON COLUMN tb_publish_package.f_job_id IS 'Job ID';
COMMENT ON COLUMN tb_publish_package.f_legacy_dispatch_started_time IS '旧发送链一次性投递开始标记；不等于成功，不因失败或超时清空';
COMMENT ON COLUMN tb_publish_package.f_package_type IS '发布包类型';
COMMENT ON COLUMN tb_publish_package.f_platform_key IS '平台标识';
COMMENT ON COLUMN tb_publish_package.f_content_type IS '内容类型';
COMMENT ON COLUMN tb_publish_package.f_title IS '发布标题';
COMMENT ON COLUMN tb_publish_package.f_status IS '发布包状态';
COMMENT ON COLUMN tb_publish_package.f_idempotency_key IS '幂等键';
COMMENT ON COLUMN tb_publish_package.f_package_json IS '发布包 JSON';
COMMENT ON COLUMN tb_publish_package.f_policy_snapshot_json IS '策略快照 JSON';
COMMENT ON COLUMN tb_publish_package.f_trace_id IS '追踪 ID';
COMMENT ON COLUMN tb_publish_package.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_publish_package.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_publish_package.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_publish_package.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_publish_package.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_publish_package.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_publish_package.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_publish_package.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_publish_attempt (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_publish_package_id bigint, -- 发布包 ID
    f_package_version_id bigint, -- 不可变发布包版本 ID
    f_content_item_id bigint, -- 内容资产 ID
    f_platform_account_id bigint, -- 平台账号 ID
    f_command_id bigint, -- Command ID
    f_job_id bigint, -- Job ID
    f_claim_id bigint, -- 跨批次平台占用 ID
    f_claim_version bigint, -- 创建尝试时的占用代次
    f_adapter_key varchar(128), -- 发布适配器 key
    f_adapter_version integer, -- 实际 Worker 选择的执行器版本，旧尝试保持空
    f_test_grant_id bigint, -- 受控草稿的明确资格引用，普通发布为空
    f_test_grant_effect_checked_at_utc timestamp, -- 最近一次外部副作用前的 UTC 资格复核
    f_action_type varchar(64), -- 发布动作类型
    f_step varchar(32), -- 当前协议步骤
    f_idempotency_key varchar(255), -- 目标级幂等键
    f_status varchar(32) DEFAULT 'pending', -- 发布尝试状态
    f_failure_category varchar(64), -- 失败分类
    f_error_code varchar(128), -- 错误码
    f_error_message text, -- 错误消息
    f_request_json text DEFAULT '{}', -- 请求 JSON
    f_response_json text DEFAULT '{}', -- 响应 JSON
    f_external_ref_id varchar(255), -- 外部引用 ID
    f_started_time timestamp, -- 开始时间
    f_finished_time timestamp, -- 完成时间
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

ALTER TABLE tb_publish_attempt
    ADD COLUMN IF NOT EXISTS f_package_version_id bigint,
    ADD COLUMN IF NOT EXISTS f_claim_id bigint,
    ADD COLUMN IF NOT EXISTS f_claim_version bigint,
    ADD COLUMN IF NOT EXISTS f_adapter_version integer,
    ADD COLUMN IF NOT EXISTS f_test_grant_id bigint,
    ADD COLUMN IF NOT EXISTS f_test_grant_effect_checked_at_utc timestamp,
    ADD COLUMN IF NOT EXISTS f_step varchar(32),
    ADD COLUMN IF NOT EXISTS f_idempotency_key varchar(255);

COMMENT ON TABLE tb_publish_attempt IS '发布动作尝试、请求响应和失败原因表';
COMMENT ON COLUMN tb_publish_attempt.f_id IS '主键 ID';
COMMENT ON COLUMN tb_publish_attempt.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_publish_attempt.f_publish_package_id IS '发布包 ID';
COMMENT ON COLUMN tb_publish_attempt.f_package_version_id IS '不可变发布包版本 ID';
COMMENT ON COLUMN tb_publish_attempt.f_content_item_id IS '内容资产 ID';
COMMENT ON COLUMN tb_publish_attempt.f_platform_account_id IS '平台账号 ID';
COMMENT ON COLUMN tb_publish_attempt.f_command_id IS 'Command ID';
COMMENT ON COLUMN tb_publish_attempt.f_job_id IS 'Job ID';
COMMENT ON COLUMN tb_publish_attempt.f_claim_id IS '跨批次平台占用 ID';
COMMENT ON COLUMN tb_publish_attempt.f_claim_version IS '创建尝试时的占用代次';
COMMENT ON COLUMN tb_publish_attempt.f_adapter_key IS '发布适配器 key';
COMMENT ON COLUMN tb_publish_attempt.f_adapter_version IS '实际执行 Worker 在外部调用前选择的执行器协议版本；旧尝试或未找到执行器时为空';
COMMENT ON COLUMN tb_publish_attempt.f_test_grant_id IS 'Worker 从目标和冻结包继承的受限联调资格；普通发布和旧尝试为空';
COMMENT ON COLUMN tb_publish_attempt.f_test_grant_effect_checked_at_utc IS '最近一次外部发布副作用前通过资格复核的数据库 UTC 时间，不证明远端已接收';
COMMENT ON COLUMN tb_publish_attempt.f_action_type IS '发布动作类型';
COMMENT ON COLUMN tb_publish_attempt.f_step IS '当前协议步骤';
COMMENT ON COLUMN tb_publish_attempt.f_idempotency_key IS '目标级幂等键';
COMMENT ON COLUMN tb_publish_attempt.f_status IS '发布尝试状态';
COMMENT ON COLUMN tb_publish_attempt.f_failure_category IS '失败分类';
COMMENT ON COLUMN tb_publish_attempt.f_error_code IS '错误码';
COMMENT ON COLUMN tb_publish_attempt.f_error_message IS '错误消息';
COMMENT ON COLUMN tb_publish_attempt.f_request_json IS '请求 JSON';
COMMENT ON COLUMN tb_publish_attempt.f_response_json IS '响应 JSON';
COMMENT ON COLUMN tb_publish_attempt.f_external_ref_id IS '外部引用 ID';
COMMENT ON COLUMN tb_publish_attempt.f_started_time IS '开始时间';
COMMENT ON COLUMN tb_publish_attempt.f_finished_time IS '完成时间';
COMMENT ON COLUMN tb_publish_attempt.f_trace_id IS '追踪 ID';
COMMENT ON COLUMN tb_publish_attempt.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_publish_attempt.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_publish_attempt.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_publish_attempt.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_publish_attempt.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_publish_attempt.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_publish_attempt.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_publish_attempt.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_publish_draft (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_publish_package_id bigint, -- 发布包 ID
    f_publish_attempt_id bigint, -- 发布尝试 ID
    f_content_item_id bigint, -- 内容资产 ID
    f_platform_account_id bigint, -- 平台账号 ID
    f_platform_key varchar(64), -- 平台标识
    f_draft_type varchar(64), -- 草稿类型
    f_external_draft_id varchar(255), -- 外部草稿 ID
    f_external_media_id varchar(255), -- 外部媒体 ID
    f_title text, -- 草稿标题
    f_status varchar(32) DEFAULT 'submitted', -- 草稿状态
    f_draft_json text DEFAULT '{}', -- 草稿 JSON
    f_external_url text, -- 外部 URL
    f_submitted_time timestamp, -- 提交时间
    f_expire_time timestamp, -- 过期时间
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

COMMENT ON TABLE tb_publish_draft IS '第三方平台草稿箱提交结果表';
COMMENT ON COLUMN tb_publish_draft.f_id IS '主键 ID';
COMMENT ON COLUMN tb_publish_draft.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_publish_draft.f_publish_package_id IS '发布包 ID';
COMMENT ON COLUMN tb_publish_draft.f_publish_attempt_id IS '发布尝试 ID';
COMMENT ON COLUMN tb_publish_draft.f_content_item_id IS '内容资产 ID';
COMMENT ON COLUMN tb_publish_draft.f_platform_account_id IS '平台账号 ID';
COMMENT ON COLUMN tb_publish_draft.f_platform_key IS '平台标识';
COMMENT ON COLUMN tb_publish_draft.f_draft_type IS '草稿类型';
COMMENT ON COLUMN tb_publish_draft.f_external_draft_id IS '外部草稿 ID';
COMMENT ON COLUMN tb_publish_draft.f_external_media_id IS '外部媒体 ID';
COMMENT ON COLUMN tb_publish_draft.f_title IS '草稿标题';
COMMENT ON COLUMN tb_publish_draft.f_status IS '草稿状态';
COMMENT ON COLUMN tb_publish_draft.f_draft_json IS '草稿 JSON';
COMMENT ON COLUMN tb_publish_draft.f_external_url IS '外部 URL';
COMMENT ON COLUMN tb_publish_draft.f_submitted_time IS '提交时间';
COMMENT ON COLUMN tb_publish_draft.f_expire_time IS '过期时间';
COMMENT ON COLUMN tb_publish_draft.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_publish_draft.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_publish_draft.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_publish_draft.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_publish_draft.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_publish_draft.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_publish_draft.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_publish_draft.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_publish_receipt (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_publish_package_id bigint, -- 发布包 ID
    f_publish_attempt_id bigint, -- 发布尝试 ID
    f_content_item_id bigint, -- 内容资产 ID
    f_platform_account_id bigint, -- 平台账号 ID
    f_platform_key varchar(64), -- 平台标识
    f_receipt_type varchar(64), -- 回执类型
    f_external_ref_id varchar(255), -- 外部引用 ID
    f_provider_event_id varchar(128), -- 已验证的平台审核事件 ID
    f_provider_sequence bigint, -- 同一投稿的审核事件序号
    f_provider_occurred_at_utc timestamp, -- 平台事件 UTC 时间
    f_external_url text, -- 外部 URL
    f_status varchar(32) DEFAULT 'received', -- 回执状态
    f_receipt_json text DEFAULT '{}', -- 回执 JSON
    f_received_time timestamp, -- 回执时间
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

ALTER TABLE tb_publish_receipt
    ADD COLUMN IF NOT EXISTS f_provider_event_id varchar(128),
    ADD COLUMN IF NOT EXISTS f_provider_sequence bigint,
    ADD COLUMN IF NOT EXISTS f_provider_occurred_at_utc timestamp;

COMMENT ON TABLE tb_publish_receipt IS '第三方发布回执和外部引用结果表';
COMMENT ON COLUMN tb_publish_receipt.f_id IS '主键 ID';
COMMENT ON COLUMN tb_publish_receipt.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_publish_receipt.f_publish_package_id IS '发布包 ID';
COMMENT ON COLUMN tb_publish_receipt.f_publish_attempt_id IS '发布尝试 ID';
COMMENT ON COLUMN tb_publish_receipt.f_content_item_id IS '内容资产 ID';
COMMENT ON COLUMN tb_publish_receipt.f_platform_account_id IS '平台账号 ID';
COMMENT ON COLUMN tb_publish_receipt.f_platform_key IS '平台标识';
COMMENT ON COLUMN tb_publish_receipt.f_receipt_type IS '回执类型';
COMMENT ON COLUMN tb_publish_receipt.f_external_ref_id IS '外部引用 ID';
COMMENT ON COLUMN tb_publish_receipt.f_provider_event_id IS '经协议验签的平台审核事件 ID；只有 providerStatus 使用';
COMMENT ON COLUMN tb_publish_receipt.f_provider_sequence IS '同一投稿的事件递增序号，乱序晚到不覆盖较新状态';
COMMENT ON COLUMN tb_publish_receipt.f_provider_occurred_at_utc IS '平台事件 UTC 时间，仅作证据，不按到达时间排序';
COMMENT ON COLUMN tb_publish_receipt.f_external_url IS '外部 URL';
COMMENT ON COLUMN tb_publish_receipt.f_status IS '回执状态';
COMMENT ON COLUMN tb_publish_receipt.f_receipt_json IS '回执 JSON';
COMMENT ON COLUMN tb_publish_receipt.f_received_time IS '回执时间';
COMMENT ON COLUMN tb_publish_receipt.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_publish_receipt.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_publish_receipt.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_publish_receipt.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_publish_receipt.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_publish_receipt.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_publish_receipt.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_publish_receipt.f_update_time IS '更新时间';
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_publish_receipt_provider_event
    ON tb_publish_receipt (f_workspace_id, f_platform_account_id, f_platform_key, f_provider_event_id)
    WHERE f_receipt_type = 'providerStatus' AND f_provider_event_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_publish_receipt_provider_sequence
    ON tb_publish_receipt (f_workspace_id, f_publish_attempt_id, f_provider_sequence)
    WHERE f_receipt_type = 'providerStatus' AND f_provider_sequence IS NOT NULL;

CREATE TABLE IF NOT EXISTS tb_legacy_publish_resolution (
    f_id bigint PRIMARY KEY, f_workspace_id bigint NOT NULL,
    f_record_kind varchar(16) NOT NULL,
    f_record_id bigint NOT NULL,
    f_source_hash varchar(64) NOT NULL,
    f_content_item_id bigint NOT NULL, f_platform_account_id bigint NOT NULL, f_platform_key varchar(64) NOT NULL,
    f_revision_no integer NOT NULL, f_previous_resolution_id bigint,
    f_command_id bigint NOT NULL,
    f_outcome varchar(32) NOT NULL,
    f_evidence_source varchar(32) NOT NULL,
    f_evidence_reference varchar(256) NOT NULL DEFAULT '', f_note varchar(500) NOT NULL DEFAULT '',
    f_source_snapshot_json text NOT NULL, f_create_user_id bigint NOT NULL, f_update_user_id bigint NOT NULL,
    f_refresh_time bigint NOT NULL DEFAULT 0, f_version bigint NOT NULL DEFAULT 0, f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_legacy_publish_resolution_revision
    ON tb_legacy_publish_resolution (f_workspace_id, f_record_kind, f_record_id, f_revision_no);
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_legacy_publish_resolution_command
    ON tb_legacy_publish_resolution (f_workspace_id, f_command_id);
CREATE INDEX IF NOT EXISTS idx_tb_legacy_publish_resolution_distribution
    ON tb_legacy_publish_resolution (f_workspace_id, f_content_item_id, f_platform_key, f_outcome);
CREATE INDEX IF NOT EXISTS idx_tb_publish_receipt_workspace_package
    ON tb_publish_receipt (f_workspace_id, f_publish_package_id, f_id);
COMMENT ON INDEX idx_tb_publish_receipt_workspace_package IS '历史包回执存在性核对，包含软删除，不全表扫描回执';
COMMENT ON TABLE tb_legacy_publish_resolution IS '追加式历史发送核对证据；原状态不改写，人工作业不等于供应商认证';
COMMENT ON COLUMN tb_legacy_publish_resolution.f_id IS '核对事实 ID';
COMMENT ON COLUMN tb_legacy_publish_resolution.f_workspace_id IS '工作空间';
COMMENT ON COLUMN tb_legacy_publish_resolution.f_record_kind IS '原事实表类别，仅包/草稿/回执';
COMMENT ON COLUMN tb_legacy_publish_resolution.f_record_id IS '原事实 ID，不合并不同表的同号 ID';
COMMENT ON COLUMN tb_legacy_publish_resolution.f_source_hash IS '数据库原行完整 SHA-256 摘要；原行变化使释放结论失效';
COMMENT ON COLUMN tb_legacy_publish_resolution.f_content_item_id IS '内容 Owner 核对的历史分发身份';
COMMENT ON COLUMN tb_legacy_publish_resolution.f_platform_account_id IS '实际原账号，不取全局激活账号';
COMMENT ON COLUMN tb_legacy_publish_resolution.f_platform_key IS '原平台键';
COMMENT ON COLUMN tb_legacy_publish_resolution.f_revision_no IS '同一原事实追加核对代次';
COMMENT ON COLUMN tb_legacy_publish_resolution.f_previous_resolution_id IS '用户本次实际审阅的上一核对事实';
COMMENT ON COLUMN tb_legacy_publish_resolution.f_command_id IS '本次明确确认的永久 Command';
COMMENT ON COLUMN tb_legacy_publish_resolution.f_outcome IS '人工作业结论；publicationReported 不是平台已认证公开';
COMMENT ON COLUMN tb_legacy_publish_resolution.f_evidence_source IS '人工证据来源，不作为供应商回调';
COMMENT ON COLUMN tb_legacy_publish_resolution.f_evidence_reference IS '用户填写的证据引用，仅作为文字';
COMMENT ON COLUMN tb_legacy_publish_resolution.f_note IS '用户核对说明';
COMMENT ON COLUMN tb_legacy_publish_resolution.f_source_snapshot_json IS '核对时安全元数据快照，不保存正文或原平台载荷';
COMMENT ON COLUMN tb_legacy_publish_resolution.f_create_user_id IS '实际核对操作者';
COMMENT ON COLUMN tb_legacy_publish_resolution.f_update_user_id IS '追加操作者，不开放覆盖编辑';
COMMENT ON COLUMN tb_legacy_publish_resolution.f_refresh_time IS '基础刷新字段';
COMMENT ON COLUMN tb_legacy_publish_resolution.f_version IS '基础乐观锁字段，核对事实不覆盖';
COMMENT ON COLUMN tb_legacy_publish_resolution.f_deleted IS '基础逻辑删除字段；删除不能抹除效果证据';
COMMENT ON COLUMN tb_legacy_publish_resolution.f_create_time IS '核对提交时间';
COMMENT ON COLUMN tb_legacy_publish_resolution.f_update_time IS '核对提交时间，不开放覆盖更新';

CREATE TABLE IF NOT EXISTS tb_publish_provider_query (
    f_workspace_id bigint NOT NULL,
    f_publish_attempt_id bigint NOT NULL,
    f_next_query_at_utc timestamp NOT NULL,
    f_deadline_at_utc timestamp NOT NULL,
    f_query_count integer NOT NULL DEFAULT 0,
    PRIMARY KEY (f_workspace_id, f_publish_attempt_id)
);
COMMENT ON TABLE tb_publish_provider_query IS '已受理投稿第三方审核主动查询的多实例限频预算，不存审核结论';
COMMENT ON COLUMN tb_publish_provider_query.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_publish_provider_query.f_publish_attempt_id IS '原已受理投稿 Attempt ID';
COMMENT ON COLUMN tb_publish_provider_query.f_next_query_at_utc IS '下次最早查询 UTC 时间';
COMMENT ON COLUMN tb_publish_provider_query.f_deadline_at_utc IS '首次主动查询七天后的 UTC 截止时间';
COMMENT ON COLUMN tb_publish_provider_query.f_query_count IS '已占用的查询次数，包括网络失败';


-- 将发布事实 JSON 中的内部对象公开 URL 收敛为稳定对象 Key，外部平台 URL 保持不变。
UPDATE tb_publish_package
SET f_package_json = regexp_replace(
        f_package_json,
        $re$https?://[^/"'[:space:]<>]+/([^/"'[:space:]<>]+/)*(pipfile/[^"'[:space:]<>)?#]+)([?#][^"'[:space:]<>)]*)?$re$,
        $replacement$\2$replacement$,
        'g'
    ),
    f_policy_snapshot_json = regexp_replace(
        f_policy_snapshot_json,
        $re$https?://[^/"'[:space:]<>]+/([^/"'[:space:]<>]+/)*(pipfile/[^"'[:space:]<>)?#]+)([?#][^"'[:space:]<>)]*)?$re$,
        $replacement$\2$replacement$,
        'g'
    ),
    f_meta_json = regexp_replace(
        f_meta_json,
        $re$https?://[^/"'[:space:]<>]+/([^/"'[:space:]<>]+/)*(pipfile/[^"'[:space:]<>)?#]+)([?#][^"'[:space:]<>)]*)?$re$,
        $replacement$\2$replacement$,
        'g'
    )
WHERE COALESCE(f_package_json, '') LIKE '%/pipfile/%'
   OR COALESCE(f_policy_snapshot_json, '') LIKE '%/pipfile/%'
   OR COALESCE(f_meta_json, '') LIKE '%/pipfile/%';

UPDATE tb_publish_attempt
SET f_request_json = regexp_replace(
        f_request_json,
        $re$https?://[^/"'[:space:]<>]+/([^/"'[:space:]<>]+/)*(pipfile/[^"'[:space:]<>)?#]+)([?#][^"'[:space:]<>)]*)?$re$,
        $replacement$\2$replacement$,
        'g'
    ),
    f_response_json = regexp_replace(
        f_response_json,
        $re$https?://[^/"'[:space:]<>]+/([^/"'[:space:]<>]+/)*(pipfile/[^"'[:space:]<>)?#]+)([?#][^"'[:space:]<>)]*)?$re$,
        $replacement$\2$replacement$,
        'g'
    ),
    f_meta_json = regexp_replace(
        f_meta_json,
        $re$https?://[^/"'[:space:]<>]+/([^/"'[:space:]<>]+/)*(pipfile/[^"'[:space:]<>)?#]+)([?#][^"'[:space:]<>)]*)?$re$,
        $replacement$\2$replacement$,
        'g'
    )
WHERE COALESCE(f_request_json, '') LIKE '%/pipfile/%'
   OR COALESCE(f_response_json, '') LIKE '%/pipfile/%'
   OR COALESCE(f_meta_json, '') LIKE '%/pipfile/%';

UPDATE tb_publish_draft
SET f_draft_json = regexp_replace(
        f_draft_json,
        $re$https?://[^/"'[:space:]<>]+/([^/"'[:space:]<>]+/)*(pipfile/[^"'[:space:]<>)?#]+)([?#][^"'[:space:]<>)]*)?$re$,
        $replacement$\2$replacement$,
        'g'
    ),
    f_meta_json = regexp_replace(
        f_meta_json,
        $re$https?://[^/"'[:space:]<>]+/([^/"'[:space:]<>]+/)*(pipfile/[^"'[:space:]<>)?#]+)([?#][^"'[:space:]<>)]*)?$re$,
        $replacement$\2$replacement$,
        'g'
    )
WHERE COALESCE(f_draft_json, '') LIKE '%/pipfile/%'
   OR COALESCE(f_meta_json, '') LIKE '%/pipfile/%';

UPDATE tb_publish_receipt
SET f_receipt_json = regexp_replace(
        f_receipt_json,
        $re$https?://[^/"'[:space:]<>]+/([^/"'[:space:]<>]+/)*(pipfile/[^"'[:space:]<>)?#]+)([?#][^"'[:space:]<>)]*)?$re$,
        $replacement$\2$replacement$,
        'g'
    ),
    f_meta_json = regexp_replace(
        f_meta_json,
        $re$https?://[^/"'[:space:]<>]+/([^/"'[:space:]<>]+/)*(pipfile/[^"'[:space:]<>)?#]+)([?#][^"'[:space:]<>)]*)?$re$,
        $replacement$\2$replacement$,
        'g'
    )
WHERE COALESCE(f_receipt_json, '') LIKE '%/pipfile/%'
   OR COALESCE(f_meta_json, '') LIKE '%/pipfile/%';


CREATE INDEX IF NOT EXISTS idx_tb_publish_package_workspace_status ON tb_publish_package (f_workspace_id, f_status, f_update_time DESC);
CREATE INDEX IF NOT EXISTS idx_tb_publish_package_workspace_legacy_job
    ON tb_publish_package (f_workspace_id, f_job_id, f_id)
    WHERE f_plan_target_id IS NULL AND f_current_version_id IS NULL;
COMMENT ON INDEX idx_tb_publish_package_workspace_legacy_job IS '旧任务反向发布包绑定核对，包含软删除记录';
-- 分发历史包含软删除行；不按 deleted/status 建部分索引来隐藏历史占用。
CREATE INDEX IF NOT EXISTS idx_tb_publish_package_legacy_distribution
    ON tb_publish_package (f_workspace_id, f_content_item_id, f_platform_key)
    WHERE f_plan_target_id IS NULL AND f_current_version_id IS NULL;
CREATE INDEX IF NOT EXISTS idx_tb_publish_draft_distribution
    ON tb_publish_draft (f_workspace_id, f_content_item_id, f_platform_key);
CREATE INDEX IF NOT EXISTS idx_tb_publish_receipt_distribution
    ON tb_publish_receipt (f_workspace_id, f_content_item_id, f_platform_key);

CREATE INDEX IF NOT EXISTS idx_tb_publish_attempt_workspace_package ON tb_publish_attempt (f_workspace_id, f_publish_package_id, f_status);
-- 包含所有状态和删除行，过期任务回查不能把历史 Attempt 当作不存在。
CREATE INDEX IF NOT EXISTS idx_tb_publish_attempt_workspace_job
    ON tb_publish_attempt (f_workspace_id, f_job_id, f_id DESC);

CREATE INDEX IF NOT EXISTS idx_tb_publish_draft_workspace_package ON tb_publish_draft (f_workspace_id, f_publish_package_id, f_status);

-- 发布计划基础事实；准备不占用平台目标，确认事务负责写入 claim。
CREATE TABLE IF NOT EXISTS tb_publish_plan (
    f_id bigint PRIMARY KEY, f_workspace_id bigint NOT NULL, f_request_id varchar(128) NOT NULL,
    f_request_hash varchar(64) NOT NULL, f_content_item_id bigint NOT NULL, f_content_body_id bigint NOT NULL,
    f_body_hash varchar(64) NOT NULL, f_distribution_identity bigint NOT NULL, f_target_count integer NOT NULL,
    f_status varchar(32) NOT NULL DEFAULT 'preparing', f_create_user_id bigint NOT NULL,
    f_update_user_id bigint NOT NULL, f_refresh_time bigint NOT NULL DEFAULT 0, f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0, f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_publish_plan_request ON tb_publish_plan (f_workspace_id, f_request_id);
CREATE INDEX IF NOT EXISTS idx_tb_publish_plan_recent
    ON tb_publish_plan (f_workspace_id, f_update_time DESC, f_id DESC) WHERE f_deleted = 0;

CREATE TABLE IF NOT EXISTS tb_publish_plan_target (
    f_id bigint PRIMARY KEY, f_workspace_id bigint NOT NULL, f_plan_id bigint NOT NULL,
    f_platform_key varchar(64) NOT NULL, f_platform_account_id bigint NOT NULL, f_identity_version integer NOT NULL,
    f_scene_key varchar(128) NOT NULL, f_scene_version bigint NOT NULL, f_delivery_mode varchar(32) NOT NULL,
    f_delivery_action varchar(32) NOT NULL, f_test_grant_id bigint, f_claim_id bigint, f_publish_package_id bigint,
    f_create_user_id bigint NOT NULL, f_update_user_id bigint NOT NULL, f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0, f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_publish_plan_target_platform
    ON tb_publish_plan_target (f_workspace_id, f_plan_id, f_platform_key);
-- 管理端按场景统计未移出目标；不暴露任何租户载荷。
CREATE INDEX IF NOT EXISTS idx_tb_publish_plan_target_scene_active
    ON tb_publish_plan_target (f_scene_key, f_workspace_id, f_id) WHERE f_deleted = 0;

CREATE TABLE IF NOT EXISTS tb_publish_target_claim (
    f_id bigint PRIMARY KEY, f_workspace_id bigint NOT NULL, f_distribution_identity bigint NOT NULL,
    f_platform_key varchar(64) NOT NULL, f_platform_account_id bigint NOT NULL, f_identity_version integer,
    f_owner_plan_target_id bigint, f_legacy_resolution_id bigint, f_status varchar(32) NOT NULL, f_claim_version bigint NOT NULL,
    f_evidence_receipt_id bigint, f_create_user_id bigint NOT NULL, f_update_user_id bigint NOT NULL,
    f_refresh_time bigint NOT NULL DEFAULT 0, f_version bigint NOT NULL DEFAULT 0, f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_publish_target_claim_identity
    ON tb_publish_target_claim (f_workspace_id, f_distribution_identity, f_platform_key);
COMMENT ON COLUMN tb_publish_target_claim.f_legacy_resolution_id IS '受控正向历史核对来源；不伪造新发布目标、账号身份版本或供应商认证';
COMMENT ON COLUMN tb_publish_target_claim.f_owner_plan_target_id IS '普通确认占用必须引用真实目标；历史效果占用为 NULL，由 Service 区分';
COMMENT ON COLUMN tb_publish_target_claim.f_identity_version IS '普通确认占用冻结的真实账号身份版本；历史无法核实时为 NULL';

CREATE TABLE IF NOT EXISTS tb_publish_package_version (
    f_id bigint PRIMARY KEY, f_workspace_id bigint NOT NULL, f_publish_package_id bigint NOT NULL,
    f_plan_target_id bigint NOT NULL, f_version_no integer NOT NULL, f_content_body_id bigint NOT NULL,
    f_platform_account_id bigint NOT NULL, f_platform_key varchar(64) NOT NULL, f_scene_key varchar(128) NOT NULL,
    f_scene_version bigint NOT NULL, f_rule_bundle_id bigint NOT NULL, f_rule_version_no integer NOT NULL,
    f_rule_hash varchar(64) NOT NULL, f_adapter_key varchar(128) NOT NULL, f_test_grant_id bigint,
    f_status varchar(32) NOT NULL,
    f_payload_json text NOT NULL, f_media_manifest_json text DEFAULT '{}', f_difference_json text DEFAULT '{}',
    f_payload_hash varchar(64) NOT NULL, f_policy_snapshot_json text DEFAULT '{}', f_meta_json text DEFAULT '{}',
    f_request_id varchar(128), f_request_hash varchar(64), f_request_type varchar(32),
    f_expected_target_version bigint, f_expected_current_version_id bigint,
    f_protocol_binding_snapshot_json text, f_execution_contract_hash varchar(64),
    f_create_user_id bigint NOT NULL, f_update_user_id bigint NOT NULL, f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0, f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_publish_package_version_no
    ON tb_publish_package_version (f_workspace_id, f_publish_package_id, f_version_no);
CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_publish_package_version_request
    ON tb_publish_package_version (f_workspace_id, f_plan_target_id, f_request_id)
    WHERE f_deleted = 0 AND f_request_id IS NOT NULL;
COMMENT ON COLUMN tb_publish_package_version.f_protocol_binding_snapshot_json IS 'configured 原执行目标与账号/适配器版本，无秘密，fixed 历史可空';
COMMENT ON COLUMN tb_publish_package_version.f_execution_contract_hash IS '原发布包独立执行摘要，fixed 历史可空，不替代原载荷摘要';
COMMENT ON COLUMN tb_publish_package_version.f_request_id IS '发布包准备请求键；历史 fixed 行可空，新写入由 Service 提供';
COMMENT ON COLUMN tb_publish_package_version.f_request_hash IS '发布包准备输入摘要；由服务端根据规范化输入计算';
COMMENT ON COLUMN tb_publish_package_version.f_request_type IS '发布包请求动作：prepare 或 reprepare';
COMMENT ON COLUMN tb_publish_package_version.f_expected_target_version IS '原发布包请求携带的目标 CAS；用于原键恢复校验';
COMMENT ON COLUMN tb_publish_package_version.f_expected_current_version_id IS '原 reprepare 请求携带的当前包版本 CAS；prepare 请求为空';
CREATE INDEX IF NOT EXISTS idx_tb_publish_package_version_target
    ON tb_publish_package_version (f_workspace_id, f_plan_target_id, f_version_no DESC) WHERE f_deleted = 0;

-- 本人对单份精确定稿的推荐意见只参与排序，不改变账号/场景资格。
CREATE TABLE IF NOT EXISTS tb_publish_recommendation_feedback (
    f_id bigint PRIMARY KEY,
    f_workspace_id bigint NOT NULL,
    f_operator_user_id bigint NOT NULL,
    f_content_body_id bigint NOT NULL,
    f_platform_account_id bigint NOT NULL,
    f_reason varchar(32) NOT NULL,
    f_active boolean NOT NULL DEFAULT true,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_publish_recommendation_feedback IS '操作者对精确定稿的账号推荐反馈；不变更长期画像或发布资格';
COMMENT ON COLUMN tb_publish_recommendation_feedback.f_workspace_id IS '反馈所属空间';
COMMENT ON COLUMN tb_publish_recommendation_feedback.f_operator_user_id IS '反馈操作者，其他成员不继承';
COMMENT ON COLUMN tb_publish_recommendation_feedback.f_content_body_id IS '精确不可变成品正文';
COMMENT ON COLUMN tb_publish_recommendation_feedback.f_platform_account_id IS '被标记的真实账号';
COMMENT ON COLUMN tb_publish_recommendation_feedback.f_reason IS '当前 notSuitable；将来可扩展反馈原因';
COMMENT ON COLUMN tb_publish_recommendation_feedback.f_active IS 'false 为已清除，保留历史行';
CREATE UNIQUE INDEX IF NOT EXISTS uk_tb_publish_recommendation_feedback
    ON tb_publish_recommendation_feedback
       (f_workspace_id, f_operator_user_id, f_content_body_id, f_platform_account_id);
CREATE INDEX IF NOT EXISTS idx_tb_publish_recommendation_feedback_active
    ON tb_publish_recommendation_feedback (f_workspace_id, f_operator_user_id, f_content_body_id)
    WHERE f_active;

COMMIT;
