-- Pip Studio billing schema.
-- Module: 额度和用量模块
-- Source: module-first SQL baseline split from the previous monolithic baseline.
-- Boundary: structure, indexes, sequences, functions and database comments only.

BEGIN;

CREATE TABLE IF NOT EXISTS tb_quota_wallet (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_wallet_type varchar(64), -- 钱包类型
    f_currency varchar(32), -- 额度单位
    f_balance_units numeric(18,4) NOT NULL DEFAULT 0, -- 可用额度
    f_reserved_units numeric(18,4) NOT NULL DEFAULT 0, -- 预占额度
    f_consumed_units numeric(18,4) NOT NULL DEFAULT 0, -- 已消耗额度
    f_status varchar(32) DEFAULT 'active', -- 钱包状态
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

COMMENT ON TABLE tb_quota_wallet IS 'Workspace 额度钱包和余额状态表';
COMMENT ON COLUMN tb_quota_wallet.f_id IS '主键 ID';
COMMENT ON COLUMN tb_quota_wallet.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_quota_wallet.f_wallet_type IS '钱包类型';
COMMENT ON COLUMN tb_quota_wallet.f_currency IS '额度单位';
COMMENT ON COLUMN tb_quota_wallet.f_balance_units IS '可用额度';
COMMENT ON COLUMN tb_quota_wallet.f_reserved_units IS '预占额度';
COMMENT ON COLUMN tb_quota_wallet.f_consumed_units IS '已消耗额度';
COMMENT ON COLUMN tb_quota_wallet.f_status IS '钱包状态';
COMMENT ON COLUMN tb_quota_wallet.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_quota_wallet.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_quota_wallet.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_quota_wallet.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_quota_wallet.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_quota_wallet.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_quota_wallet.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_quota_wallet.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_quota_reservation (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_command_id bigint, -- Command ID
    f_wallet_id bigint, -- 钱包 ID
    f_reservation_type varchar(64), -- 预占类型
    f_estimated_units numeric(18,4) NOT NULL DEFAULT 0, -- 预估额度
    f_reserved_units numeric(18,4) NOT NULL DEFAULT 0, -- 预占额度
    f_exempted boolean NOT NULL DEFAULT false, -- 是否豁免
    f_exemption_reason text, -- 豁免原因
    f_status varchar(32) DEFAULT 'reserved', -- 预占状态
    f_released_time timestamp, -- 释放时间
    f_consumed_time timestamp, -- 消耗时间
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

COMMENT ON TABLE tb_quota_reservation IS 'Command 额度预占、释放和消耗记录表';
COMMENT ON COLUMN tb_quota_reservation.f_id IS '主键 ID';
COMMENT ON COLUMN tb_quota_reservation.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_quota_reservation.f_command_id IS 'Command ID';
COMMENT ON COLUMN tb_quota_reservation.f_wallet_id IS '钱包 ID';
COMMENT ON COLUMN tb_quota_reservation.f_reservation_type IS '预占类型';
COMMENT ON COLUMN tb_quota_reservation.f_estimated_units IS '预估额度';
COMMENT ON COLUMN tb_quota_reservation.f_reserved_units IS '预占额度';
COMMENT ON COLUMN tb_quota_reservation.f_exempted IS '是否豁免';
COMMENT ON COLUMN tb_quota_reservation.f_exemption_reason IS '豁免原因';
COMMENT ON COLUMN tb_quota_reservation.f_status IS '预占状态';
COMMENT ON COLUMN tb_quota_reservation.f_released_time IS '释放时间';
COMMENT ON COLUMN tb_quota_reservation.f_consumed_time IS '消耗时间';
COMMENT ON COLUMN tb_quota_reservation.f_trace_id IS '追踪 ID';
COMMENT ON COLUMN tb_quota_reservation.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_quota_reservation.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_quota_reservation.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_quota_reservation.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_quota_reservation.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_quota_reservation.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_quota_reservation.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_quota_reservation.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_usage_record (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_command_id bigint, -- Command ID
    f_job_id bigint, -- Job ID
    f_usage_category varchar(64), -- 用量分类
    f_usage_type varchar(96), -- 用量类型
    f_provider varchar(64), -- 供应商
    f_model_name varchar(255), -- 模型名称
    f_unit varchar(64), -- 计量单位
    f_quantity numeric(18,4) NOT NULL DEFAULT 0, -- 数量
    f_estimated_cost_units numeric(18,4) NOT NULL DEFAULT 0, -- 预估成本
    f_actual_cost_units numeric(18,4) NOT NULL DEFAULT 0, -- 实际成本
    f_source varchar(96), -- 来源
    f_payload_json text DEFAULT '{}', -- 用量 Payload JSON
    f_trace_id varchar(128), -- 追踪 ID
    f_status varchar(32) DEFAULT 'recorded', -- 用量状态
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

COMMENT ON TABLE tb_usage_record IS '模型、工具、任务和发布等用量明细表';
COMMENT ON COLUMN tb_usage_record.f_id IS '主键 ID';
COMMENT ON COLUMN tb_usage_record.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_usage_record.f_command_id IS 'Command ID';
COMMENT ON COLUMN tb_usage_record.f_job_id IS 'Job ID';
COMMENT ON COLUMN tb_usage_record.f_usage_category IS '用量分类';
COMMENT ON COLUMN tb_usage_record.f_usage_type IS '用量类型';
COMMENT ON COLUMN tb_usage_record.f_provider IS '供应商';
COMMENT ON COLUMN tb_usage_record.f_model_name IS '模型名称';
COMMENT ON COLUMN tb_usage_record.f_unit IS '计量单位';
COMMENT ON COLUMN tb_usage_record.f_quantity IS '数量';
COMMENT ON COLUMN tb_usage_record.f_estimated_cost_units IS '预估成本';
COMMENT ON COLUMN tb_usage_record.f_actual_cost_units IS '实际成本';
COMMENT ON COLUMN tb_usage_record.f_source IS '来源';
COMMENT ON COLUMN tb_usage_record.f_payload_json IS '用量 Payload JSON';
COMMENT ON COLUMN tb_usage_record.f_trace_id IS '追踪 ID';
COMMENT ON COLUMN tb_usage_record.f_status IS '用量状态';
COMMENT ON COLUMN tb_usage_record.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_usage_record.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_usage_record.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_usage_record.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_usage_record.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_usage_record.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_usage_record.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_usage_record.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_usage_ledger (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_command_id bigint, -- Command ID
    f_usage_record_id bigint, -- 用量记录 ID
    f_quota_reservation_id bigint, -- 额度预占 ID
    f_wallet_id bigint, -- 钱包 ID
    f_ledger_type varchar(64), -- 流水类型
    f_amount_units numeric(18,4) NOT NULL DEFAULT 0, -- 额度变化量
    f_balance_after_units numeric(18,4) NOT NULL DEFAULT 0, -- 变动后余额
    f_reason text, -- 变动原因
    f_trace_id varchar(128), -- 追踪 ID
    f_status varchar(32) DEFAULT 'recorded', -- 流水状态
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

COMMENT ON TABLE tb_usage_ledger IS '额度钱包流水和余额变化记录表';
COMMENT ON COLUMN tb_usage_ledger.f_id IS '主键 ID';
COMMENT ON COLUMN tb_usage_ledger.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_usage_ledger.f_command_id IS 'Command ID';
COMMENT ON COLUMN tb_usage_ledger.f_usage_record_id IS '用量记录 ID';
COMMENT ON COLUMN tb_usage_ledger.f_quota_reservation_id IS '额度预占 ID';
COMMENT ON COLUMN tb_usage_ledger.f_wallet_id IS '钱包 ID';
COMMENT ON COLUMN tb_usage_ledger.f_ledger_type IS '流水类型';
COMMENT ON COLUMN tb_usage_ledger.f_amount_units IS '额度变化量';
COMMENT ON COLUMN tb_usage_ledger.f_balance_after_units IS '变动后余额';
COMMENT ON COLUMN tb_usage_ledger.f_reason IS '变动原因';
COMMENT ON COLUMN tb_usage_ledger.f_trace_id IS '追踪 ID';
COMMENT ON COLUMN tb_usage_ledger.f_status IS '流水状态';
COMMENT ON COLUMN tb_usage_ledger.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_usage_ledger.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_usage_ledger.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_usage_ledger.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_usage_ledger.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_usage_ledger.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_usage_ledger.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_usage_ledger.f_update_time IS '更新时间';


CREATE INDEX IF NOT EXISTS idx_tb_quota_wallet_workspace_type ON tb_quota_wallet (f_workspace_id, f_wallet_type, f_status);

CREATE INDEX IF NOT EXISTS idx_tb_usage_record_workspace_command ON tb_usage_record (f_workspace_id, f_command_id, f_create_time DESC);

COMMIT;
