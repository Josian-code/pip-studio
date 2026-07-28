-- Pip Studio system incremental upgrade.
-- Module: 系统配置模块
-- Boundary: 为已有数据库补充系统字典表和前端通用配置种子。

BEGIN;

CREATE TABLE IF NOT EXISTS tb_dict_type (
    f_id bigint NOT NULL,
    f_dict_type_name varchar(64) NOT NULL DEFAULT '',
    f_dict_type_en_name varchar(64) NOT NULL DEFAULT '',
    f_dict_type_desc varchar(255) NOT NULL DEFAULT '',
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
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
    f_id bigint NOT NULL,
    f_dict_name varchar(128) NOT NULL DEFAULT '',
    f_dict_value integer NOT NULL DEFAULT 0,
    f_dict_type_id bigint NOT NULL,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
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

INSERT INTO tb_system_setting (f_id, f_setting_key, f_value_json)
SELECT 1101000000010003::bigint, 'web.config', '{}'
WHERE NOT EXISTS (
    SELECT 1
    FROM tb_system_setting
    WHERE f_id = 1101000000010003::bigint
       OR f_setting_key = 'web.config'
);

COMMIT;
