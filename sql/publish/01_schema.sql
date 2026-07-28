-- Pip Studio publish schema.
-- Module: 发布包模块
-- Source: module-first SQL baseline split from the previous monolithic baseline.
-- Boundary: structure, indexes, sequences, functions and database comments only.

BEGIN;

CREATE TABLE IF NOT EXISTS tb_publish_package (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_content_item_id bigint, -- 内容资产 ID
    f_platform_account_id bigint, -- 平台账号 ID
    f_command_id bigint, -- Command ID
    f_job_id bigint, -- Job ID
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

COMMENT ON TABLE tb_publish_package IS '发布包准备事实和平台发布入口表';
COMMENT ON COLUMN tb_publish_package.f_id IS '主键 ID';
COMMENT ON COLUMN tb_publish_package.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_publish_package.f_content_item_id IS '内容资产 ID';
COMMENT ON COLUMN tb_publish_package.f_platform_account_id IS '平台账号 ID';
COMMENT ON COLUMN tb_publish_package.f_command_id IS 'Command ID';
COMMENT ON COLUMN tb_publish_package.f_job_id IS 'Job ID';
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
    f_content_item_id bigint, -- 内容资产 ID
    f_platform_account_id bigint, -- 平台账号 ID
    f_command_id bigint, -- Command ID
    f_job_id bigint, -- Job ID
    f_adapter_key varchar(128), -- 发布适配器 key
    f_action_type varchar(64), -- 发布动作类型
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

COMMENT ON TABLE tb_publish_attempt IS '发布动作尝试、请求响应和失败原因表';
COMMENT ON COLUMN tb_publish_attempt.f_id IS '主键 ID';
COMMENT ON COLUMN tb_publish_attempt.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_publish_attempt.f_publish_package_id IS '发布包 ID';
COMMENT ON COLUMN tb_publish_attempt.f_content_item_id IS '内容资产 ID';
COMMENT ON COLUMN tb_publish_attempt.f_platform_account_id IS '平台账号 ID';
COMMENT ON COLUMN tb_publish_attempt.f_command_id IS 'Command ID';
COMMENT ON COLUMN tb_publish_attempt.f_job_id IS 'Job ID';
COMMENT ON COLUMN tb_publish_attempt.f_adapter_key IS '发布适配器 key';
COMMENT ON COLUMN tb_publish_attempt.f_action_type IS '发布动作类型';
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

CREATE INDEX IF NOT EXISTS idx_tb_publish_attempt_workspace_package ON tb_publish_attempt (f_workspace_id, f_publish_package_id, f_status);

CREATE INDEX IF NOT EXISTS idx_tb_publish_draft_workspace_package ON tb_publish_draft (f_workspace_id, f_publish_package_id, f_status);

COMMIT;
