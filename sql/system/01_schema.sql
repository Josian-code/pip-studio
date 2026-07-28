-- Pip Studio system schema.
-- Module: 系统配置模块
-- Source: module-first SQL baseline split from the previous monolithic baseline.
-- Boundary: structure, indexes, sequences, functions and database comments only.

BEGIN;

CREATE TABLE IF NOT EXISTS tb_system_setting (
    f_id bigint NOT NULL, -- 主键 ID
    f_setting_key varchar(128), -- 系统配置 key
    f_value_json text DEFAULT '{}', -- 系统配置 JSON
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_system_setting IS '系统级配置和平台默认配置表';
COMMENT ON COLUMN tb_system_setting.f_id IS '主键 ID';
COMMENT ON COLUMN tb_system_setting.f_setting_key IS '系统配置 key';
COMMENT ON COLUMN tb_system_setting.f_value_json IS '系统配置 JSON';
COMMENT ON COLUMN tb_system_setting.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_system_setting.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_system_setting.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_system_setting.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_system_setting.f_update_time IS '更新时间';


CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_system_setting_key ON tb_system_setting (f_setting_key) WHERE f_deleted = 0;

CREATE TABLE IF NOT EXISTS tb_dict_type (
    f_id bigint NOT NULL, -- 主键 ID
    f_dict_type_name varchar(64) NOT NULL DEFAULT '', -- 字典类型名称
    f_dict_type_en_name varchar(64) NOT NULL DEFAULT '', -- 字典类型英文编码
    f_dict_type_desc varchar(255) NOT NULL DEFAULT '', -- 字典类型说明
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_dict_type IS '系统字典类型表';
COMMENT ON COLUMN tb_dict_type.f_id IS '主键 ID';
COMMENT ON COLUMN tb_dict_type.f_dict_type_name IS '字典类型名称';
COMMENT ON COLUMN tb_dict_type.f_dict_type_en_name IS '字典类型英文编码';
COMMENT ON COLUMN tb_dict_type.f_dict_type_desc IS '字典类型说明';
COMMENT ON COLUMN tb_dict_type.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_dict_type.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_dict_type.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_dict_type.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_dict_type.f_update_time IS '更新时间';

CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_dict_type_en_name
    ON tb_dict_type (f_dict_type_en_name)
    WHERE f_deleted = 0;

CREATE TABLE IF NOT EXISTS tb_dict_data (
    f_id bigint NOT NULL, -- 主键 ID
    f_dict_name varchar(128) NOT NULL DEFAULT '', -- 字典展示名称
    f_dict_value integer NOT NULL DEFAULT 0, -- 字典值
    f_dict_type_id bigint NOT NULL, -- 所属字典类型 ID
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_dict_data IS '系统字典数据表';
COMMENT ON COLUMN tb_dict_data.f_id IS '主键 ID';
COMMENT ON COLUMN tb_dict_data.f_dict_name IS '字典展示名称';
COMMENT ON COLUMN tb_dict_data.f_dict_value IS '字典值';
COMMENT ON COLUMN tb_dict_data.f_dict_type_id IS '所属字典类型 ID';
COMMENT ON COLUMN tb_dict_data.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_dict_data.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_dict_data.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_dict_data.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_dict_data.f_update_time IS '更新时间';

CREATE INDEX IF NOT EXISTS idx_tb_dict_data_type
    ON tb_dict_data (f_dict_type_id, f_dict_value, f_id)
    WHERE f_deleted = 0;

CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_dict_data_type_value
    ON tb_dict_data (f_dict_type_id, f_dict_value)
    WHERE f_deleted = 0;

COMMIT;
