-- Pip Studio tool schema.
-- Module: AI 工具目录模块
-- Source: module-first tool catalog baseline split from the previous monolithic baseline.
-- Boundary: structure, indexes, sequences, functions and database comments only.

BEGIN;

CREATE TABLE IF NOT EXISTS tb_ai_tool_menu (
    f_id bigint NOT NULL,
    f_source varchar(32) NOT NULL,
    f_menu_key varchar(64) NOT NULL,
    f_label varchar(128) NOT NULL,
    f_description text,
    f_icon_key varchar(64),
    f_sort_order integer NOT NULL DEFAULT 0,
    f_status varchar(32) NOT NULL DEFAULT 'active',
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (f_id)
);
COMMENT ON TABLE tb_ai_tool_menu IS 'AI 工具菜单表，承载前台场景大类分组';
COMMENT ON COLUMN tb_ai_tool_menu.f_id IS '主键 ID';
COMMENT ON COLUMN tb_ai_tool_menu.f_source IS '来源标识';
COMMENT ON COLUMN tb_ai_tool_menu.f_menu_key IS '菜单 key';
COMMENT ON COLUMN tb_ai_tool_menu.f_label IS '菜单展示名称';
COMMENT ON COLUMN tb_ai_tool_menu.f_description IS '菜单说明';
COMMENT ON COLUMN tb_ai_tool_menu.f_icon_key IS '前端图标 key';
COMMENT ON COLUMN tb_ai_tool_menu.f_sort_order IS '排序权重';
COMMENT ON COLUMN tb_ai_tool_menu.f_status IS '状态';
COMMENT ON COLUMN tb_ai_tool_menu.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_ai_tool_menu.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_ai_tool_menu.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_ai_tool_menu.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_ai_tool_menu.f_update_time IS '更新时间';

CREATE TABLE IF NOT EXISTS tb_ai_tool_scene (
    f_id bigint NOT NULL,
    f_source varchar(32) NOT NULL,
    f_scene_key varchar(64) NOT NULL,
    f_label varchar(128) NOT NULL,
    f_description text,
    f_media_types_json text DEFAULT '[]',
    f_sort_order integer NOT NULL DEFAULT 0,
    f_status varchar(32) NOT NULL DEFAULT 'active',
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (f_id)
);
COMMENT ON TABLE tb_ai_tool_scene IS 'AI 工具全局唯一场景表';
COMMENT ON COLUMN tb_ai_tool_scene.f_id IS '主键 ID';
COMMENT ON COLUMN tb_ai_tool_scene.f_source IS '来源标识';
COMMENT ON COLUMN tb_ai_tool_scene.f_scene_key IS '场景 key';
COMMENT ON COLUMN tb_ai_tool_scene.f_label IS '场景展示名称';
COMMENT ON COLUMN tb_ai_tool_scene.f_description IS '场景说明';
COMMENT ON COLUMN tb_ai_tool_scene.f_media_types_json IS '适用媒体类型 JSON';
COMMENT ON COLUMN tb_ai_tool_scene.f_sort_order IS '排序权重';
COMMENT ON COLUMN tb_ai_tool_scene.f_status IS '状态';
COMMENT ON COLUMN tb_ai_tool_scene.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_ai_tool_scene.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_ai_tool_scene.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_ai_tool_scene.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_ai_tool_scene.f_update_time IS '更新时间';

CREATE TABLE IF NOT EXISTS tb_ai_tool_item (
    f_id bigint NOT NULL,
    f_tool_id varchar(64) NOT NULL,
    f_source varchar(32) NOT NULL,
    f_primary_menu_key varchar(64),
    f_primary_scene_key varchar(64),
    f_name varchar(255) NOT NULL,
    f_description text,
    f_action_label varchar(64),
    f_domain varchar(255),
    f_favorite boolean NOT NULL DEFAULT false,
    f_icon_key varchar(64),
    f_logo_url text,
    f_media_types_json text DEFAULT '[]',
    f_meta text,
    f_review_status varchar(32) NOT NULL DEFAULT 'approved',
    f_tags_json text DEFAULT '[]',
    f_url text,
    f_site_key varchar(255),
    f_source_platforms text,
    f_applicable_scenarios text,
    f_sort_order integer NOT NULL DEFAULT 0,
    f_status varchar(32) NOT NULL DEFAULT 'active',
    f_meta_json text DEFAULT '{}',
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (f_id)
);
COMMENT ON TABLE tb_ai_tool_item IS 'AI 工具卡片表';
COMMENT ON COLUMN tb_ai_tool_item.f_id IS '主键 ID';
COMMENT ON COLUMN tb_ai_tool_item.f_tool_id IS '工具业务 ID';
COMMENT ON COLUMN tb_ai_tool_item.f_source IS '来源标识';
COMMENT ON COLUMN tb_ai_tool_item.f_primary_menu_key IS '主菜单 key';
COMMENT ON COLUMN tb_ai_tool_item.f_primary_scene_key IS '主场景 key';
COMMENT ON COLUMN tb_ai_tool_item.f_name IS '工具名称';
COMMENT ON COLUMN tb_ai_tool_item.f_description IS '工具说明';
COMMENT ON COLUMN tb_ai_tool_item.f_action_label IS '操作按钮文案';
COMMENT ON COLUMN tb_ai_tool_item.f_domain IS '目标官网域名';
COMMENT ON COLUMN tb_ai_tool_item.f_favorite IS '是否默认推荐';
COMMENT ON COLUMN tb_ai_tool_item.f_icon_key IS '前端图标 key';
COMMENT ON COLUMN tb_ai_tool_item.f_logo_url IS '本地或远程 logo URL';
COMMENT ON COLUMN tb_ai_tool_item.f_media_types_json IS '适用媒体类型 JSON';
COMMENT ON COLUMN tb_ai_tool_item.f_meta IS '来源侧摘要文本';
COMMENT ON COLUMN tb_ai_tool_item.f_review_status IS '审核状态';
COMMENT ON COLUMN tb_ai_tool_item.f_tags_json IS '标签 JSON';
COMMENT ON COLUMN tb_ai_tool_item.f_url IS '目标官网 URL';
COMMENT ON COLUMN tb_ai_tool_item.f_site_key IS '站点去重 key';
COMMENT ON COLUMN tb_ai_tool_item.f_source_platforms IS '来源平台摘要';
COMMENT ON COLUMN tb_ai_tool_item.f_applicable_scenarios IS '适用场景摘要';
COMMENT ON COLUMN tb_ai_tool_item.f_sort_order IS '排序权重';
COMMENT ON COLUMN tb_ai_tool_item.f_status IS '状态';
COMMENT ON COLUMN tb_ai_tool_item.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_ai_tool_item.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_ai_tool_item.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_ai_tool_item.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_ai_tool_item.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_ai_tool_item.f_update_time IS '更新时间';

CREATE TABLE IF NOT EXISTS tb_ai_tool_scene_menu (
    f_id bigint NOT NULL,
    f_source varchar(32) NOT NULL,
    f_menu_key varchar(64) NOT NULL,
    f_scene_key varchar(64) NOT NULL,
    f_primary_mount boolean NOT NULL DEFAULT false,
    f_sort_order integer NOT NULL DEFAULT 0,
    f_status varchar(32) NOT NULL DEFAULT 'active',
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (f_id)
);
COMMENT ON TABLE tb_ai_tool_scene_menu IS 'AI 工具菜单和场景关系表';
COMMENT ON COLUMN tb_ai_tool_scene_menu.f_id IS '主键 ID';
COMMENT ON COLUMN tb_ai_tool_scene_menu.f_source IS '来源标识';
COMMENT ON COLUMN tb_ai_tool_scene_menu.f_menu_key IS '菜单 key';
COMMENT ON COLUMN tb_ai_tool_scene_menu.f_scene_key IS '场景 key';
COMMENT ON COLUMN tb_ai_tool_scene_menu.f_primary_mount IS '是否主挂载关系';
COMMENT ON COLUMN tb_ai_tool_scene_menu.f_sort_order IS '排序权重';
COMMENT ON COLUMN tb_ai_tool_scene_menu.f_status IS '状态';
COMMENT ON COLUMN tb_ai_tool_scene_menu.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_ai_tool_scene_menu.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_ai_tool_scene_menu.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_ai_tool_scene_menu.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_ai_tool_scene_menu.f_update_time IS '更新时间';

CREATE TABLE IF NOT EXISTS tb_ai_tool_item_scene (
    f_id bigint NOT NULL,
    f_source varchar(32) NOT NULL,
    f_tool_id varchar(64) NOT NULL,
    f_scene_key varchar(64) NOT NULL,
    f_primary_mount boolean NOT NULL DEFAULT false,
    f_sort_order integer NOT NULL DEFAULT 0,
    f_status varchar(32) NOT NULL DEFAULT 'active',
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (f_id)
);
COMMENT ON TABLE tb_ai_tool_item_scene IS 'AI 工具卡片和场景关系表';
COMMENT ON COLUMN tb_ai_tool_item_scene.f_id IS '主键 ID';
COMMENT ON COLUMN tb_ai_tool_item_scene.f_source IS '来源标识';
COMMENT ON COLUMN tb_ai_tool_item_scene.f_tool_id IS '工具业务 ID';
COMMENT ON COLUMN tb_ai_tool_item_scene.f_scene_key IS '场景 key';
COMMENT ON COLUMN tb_ai_tool_item_scene.f_primary_mount IS '是否主挂载关系';
COMMENT ON COLUMN tb_ai_tool_item_scene.f_sort_order IS '排序权重';
COMMENT ON COLUMN tb_ai_tool_item_scene.f_status IS '状态';
COMMENT ON COLUMN tb_ai_tool_item_scene.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_ai_tool_item_scene.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_ai_tool_item_scene.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_ai_tool_item_scene.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_ai_tool_item_scene.f_update_time IS '更新时间';

CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_ai_tool_menu_key ON tb_ai_tool_menu (f_source, f_menu_key);
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_ai_tool_scene_key ON tb_ai_tool_scene (f_source, f_scene_key);
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_ai_tool_item_tool_id ON tb_ai_tool_item (f_tool_id);
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_ai_tool_scene_menu_key ON tb_ai_tool_scene_menu (f_source, f_menu_key, f_scene_key);
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_ai_tool_item_scene_key ON tb_ai_tool_item_scene (f_tool_id, f_scene_key);
CREATE INDEX IF NOT EXISTS idx_tb_ai_tool_item_filter ON tb_ai_tool_item (f_source, f_primary_menu_key, f_status, f_deleted);
CREATE INDEX IF NOT EXISTS idx_tb_ai_tool_scene_menu_filter ON tb_ai_tool_scene_menu (f_source, f_menu_key, f_status, f_deleted);
CREATE INDEX IF NOT EXISTS idx_tb_ai_tool_item_scene_filter ON tb_ai_tool_item_scene (f_source, f_scene_key, f_status, f_deleted);


COMMIT;
