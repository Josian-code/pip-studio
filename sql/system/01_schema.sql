-- Pip Studio system schema.
-- Module: 系统配置模块
-- Source: module-first SQL baseline split from the previous monolithic baseline.
-- Boundary: structure, indexes, sequences, functions and database comments only.

BEGIN;

CREATE TABLE IF NOT EXISTS tb_admin_permission_grant (
    f_id bigint PRIMARY KEY,
    f_subject_user_id bigint NOT NULL,
    f_permission_key varchar(128) NOT NULL,
    f_enabled boolean NOT NULL DEFAULT false,
    f_reason varchar(500) NOT NULL,
    f_create_user_id bigint NOT NULL,
    f_update_user_id bigint NOT NULL,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_admin_permission_grant IS '显式全局管理职责授予，不由系统总角色或租户角色隐式获得';
COMMENT ON COLUMN tb_admin_permission_grant.f_id IS '权限授予 ID';
COMMENT ON COLUMN tb_admin_permission_grant.f_subject_user_id IS '被授予职责的用户 ID，执行时仍须为有效用户';
COMMENT ON COLUMN tb_admin_permission_grant.f_permission_key IS '受支持的稳定全局权限码，未知值不授予能力';
COMMENT ON COLUMN tb_admin_permission_grant.f_enabled IS '显式启用标记，停用后不得继续新建管理写入';
COMMENT ON COLUMN tb_admin_permission_grant.f_reason IS '授予或撤销原因，禁止秘密及私人原文';
COMMENT ON COLUMN tb_admin_permission_grant.f_create_user_id IS '初次授权操作者 ID，需在受控授权记录中可追溯';
COMMENT ON COLUMN tb_admin_permission_grant.f_update_user_id IS '最近维护授权的操作者 ID';
COMMENT ON COLUMN tb_admin_permission_grant.f_refresh_time IS '基础刷新时间戳';
COMMENT ON COLUMN tb_admin_permission_grant.f_version IS '授权 CAS 版本，授予或撤销时递增';
COMMENT ON COLUMN tb_admin_permission_grant.f_deleted IS '逻辑删除标记，不释放用户与权限唯一键';
COMMENT ON COLUMN tb_admin_permission_grant.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_admin_permission_grant.f_update_time IS '最近授权变更时间';

CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_admin_permission_subject_key
    ON tb_admin_permission_grant (f_subject_user_id, f_permission_key);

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


-- Read-only schema verification checks. Run separately when diagnosing the database.
-- Pip Studio schema verification checks.
-- Module: 系统配置模块
-- Source: module-first SQL baseline split from the previous monolithic baseline.
-- Boundary: read-only schema exposure checks; returns rows for violations.

SELECT 'physical_relation_constraint' AS check_name, tc.table_name, tc.constraint_name
FROM information_schema.table_constraints tc
WHERE tc.table_schema = 'public'
  AND tc.constraint_type = 'FOREIGN' || ' KEY';

WITH required_tenant_tables(table_name) AS (
    VALUES
        ('tb_platform_account'), ('tb_account_profile'), ('tb_publish_preference'),
        ('tb_workspace_credential'),
        ('tb_workspace_model_profile'),
        ('tb_content_item'), ('tb_content_body'), ('tb_platform_content_variant'),
        ('tb_content_relation'), ('tb_work_library_folder'), ('tb_work_library_item_state'),
        ('tb_article'), ('tb_article_version'), ('tb_media_asset'),
        ('tb_template_asset'), ('tb_style_library'), ('tb_publish_package'), ('tb_publish_attempt'),
        ('tb_publish_draft'), ('tb_publish_receipt'), ('tb_command_request'), ('tb_command_confirmation'),
        ('tb_job'), ('tb_job_event'), ('tb_job_artifact'), ('tb_agent_session'),
        ('tb_agent_turn'), ('tb_tool_execution'), ('tb_assistant_turn'),
        ('tb_growth_goal'), ('tb_topic_idea'), ('tb_topic_score'),
        ('tb_content_calendar_slot'), ('tb_metric_source'), ('tb_attribution_link'),
        ('tb_review_insight'), ('tb_operating_brief_snapshot'), ('tb_quota_wallet'),
        ('tb_quota_reservation'), ('tb_usage_record'), ('tb_usage_ledger'), ('tb_audit_log')
)
SELECT 'missing_workspace_column' AS check_name, r.table_name
FROM required_tenant_tables r
WHERE NOT EXISTS (
    SELECT 1
    FROM information_schema.columns c
    WHERE c.table_schema = 'public'
      AND c.table_name = r.table_name
      AND c.column_name = 'f_workspace_id'
);

WITH code_tables(table_name) AS (
    VALUES
        ('tb_social_platform'), ('tb_platform_application'), ('tb_platform_dictionary_snapshot'),
        ('tb_platform_dictionary_refresh_run'),
        ('tb_platform_media_policy'), ('tb_platform_style_template'), ('tb_platform_scene'),
        ('tb_platform_rule_bundle'), ('tb_platform_evidence'), ('tb_platform_rule_review'),
        ('tb_platform_validation_run'), ('tb_platform_rule_verification'), ('tb_platform_rule_canary'),
        ('tb_platform_rule_test_grant'), ('tb_platform_production_approval'),
        ('tb_account_profile'), ('tb_agent_session'),
        ('tb_ai_tool_menu'), ('tb_ai_tool_scene'), ('tb_ai_tool_item'),
        ('tb_ai_tool_scene_menu'), ('tb_ai_tool_item_scene'),
        ('tb_workspace_model_profile'), ('tb_tool_execution'), ('tb_agent_turn'), ('tb_article'), ('tb_article_version'),
        ('tb_assistant_turn'), ('tb_attribution_link'), ('tb_audit_log'),
        ('tb_command_confirmation'), ('tb_command_request'), ('tb_content_body'),
        ('tb_content_calendar_slot'), ('tb_content_item'), ('tb_content_relation'),
        ('tb_growth_goal'), ('tb_inspiration_platform'), ('tb_inspiration_channel'),
        ('tb_inspiration_channel_item'), ('tb_hotspot_item'), ('tb_inspiration_collect_record'),
        ('tb_inspiration_item_observation'), ('tb_inspiration_industry'), ('tb_inspiration_industry_relation'),
        ('tb_inspiration_config_profile'), ('tb_inspiration_user_follow'),
        ('tb_inspiration_websub_subscription'),
        ('tb_job_artifact'), ('tb_job_event'), ('tb_media_asset'), ('tb_template_asset'), ('tb_metric_source'),
        ('tb_operating_brief_snapshot'), ('tb_persona_preset'), ('tb_platform_account'),
        ('tb_platform_content_variant'), ('tb_publish_attempt'), ('tb_publish_draft'),
        ('tb_publish_package'), ('tb_publish_preference'), ('tb_publish_receipt'), ('tb_quota_reservation'),
        ('tb_quota_wallet'), ('tb_review_insight'), ('tb_style_library'),
        ('tb_system_setting'), ('tb_dict_type'), ('tb_dict_data'),
        ('tb_job'), ('tb_topic_idea'), ('tb_topic_score'),
        ('tb_usage_ledger'), ('tb_usage_record'), ('tb_user'), ('tb_workspace'),
        ('tb_workspace_credential'), ('tb_workspace_member'), ('tb_work_library_folder'),
        ('tb_work_library_item_state')
)
SELECT 'missing_code_table' AS check_name, t.table_name
FROM code_tables t
WHERE NOT EXISTS (
    SELECT 1
    FROM information_schema.tables actual
    WHERE actual.table_schema = 'public'
      AND actual.table_name = t.table_name
);

-- Admin permission keys are an application enum whitelist. This check catches
-- stale or misspelled grants without trying to seed any authorization.
SELECT 'unsupported_admin_permission_key' AS check_name,
       g.f_id,
       g.f_permission_key
FROM tb_admin_permission_grant g
WHERE g.f_permission_key NOT IN (
    'admin.permission.manage',
    'socialPlatform.read',
    'socialPlatform.config.edit',
    'socialPlatform.integration.edit',
    'socialPlatform.resource.edit',
    'socialPlatform.evidence.edit',
    'socialPlatform.rule.review',
    'socialPlatform.rule.activate',
    'socialPlatform.emergency.disable'
);

SELECT 'missing_table_comment' AS check_name, t.table_name
FROM information_schema.tables t
WHERE t.table_schema = 'public'
  AND t.table_type = 'BASE TABLE'
  AND t.table_name LIKE 'tb_%'
  AND NOT EXISTS (
      SELECT 1
      FROM pg_inherits inherited
      WHERE inherited.inhrelid = (quote_ident(t.table_schema) || '.' || quote_ident(t.table_name))::regclass
  )
  AND obj_description((quote_ident(t.table_schema) || '.' || quote_ident(t.table_name))::regclass, 'pg_class') IS NULL;

SELECT 'missing_column_comment' AS check_name, c.table_name, c.column_name
FROM information_schema.columns c
WHERE c.table_schema = 'public'
  AND c.table_name LIKE 'tb_%'
  AND c.column_name LIKE 'f_%'
  AND NOT EXISTS (
      SELECT 1
      FROM pg_inherits inherited
      WHERE inherited.inhrelid = (quote_ident(c.table_schema) || '.' || quote_ident(c.table_name))::regclass
  )
  AND col_description((quote_ident(c.table_schema) || '.' || quote_ident(c.table_name))::regclass, c.ordinal_position) IS NULL;

-- W6 release checks. These queries are read-only and deliberately use catalog
-- views so a missing object returns a diagnostic row instead of aborting the
-- whole diagnostic run.
WITH required_release_tables(table_name) AS (
    VALUES
        ('tb_content_image_edit_input'),
        ('tb_content_image_edit_candidate'),
        ('tb_platform_account'),
        ('tb_platform_rule_test_grant'),
        ('tb_publish_package_version')
)
SELECT
    'missing_or_wrong_release_table' AS check_name,
    r.table_name,
    'public base table' AS expected,
    CASE
        WHEN c.oid IS NULL THEN 'missing'
        ELSE format('relkind=%s', c.relkind)
    END AS actual
FROM required_release_tables r
LEFT JOIN pg_class c
    ON c.relnamespace = 'public'::regnamespace
   AND c.relname = r.table_name
WHERE c.oid IS NULL
   OR c.relkind <> 'r'
ORDER BY r.table_name;

WITH required_columns(
    table_name,
    column_name,
    expected_type,
    expected_length,
    expected_nullable,
    expected_default
) AS (
    VALUES
        ('tb_content_image_edit_input', 'f_id', 'bigint', NULL::integer, 'NO', NULL::text),
        ('tb_content_image_edit_input', 'f_workspace_id', 'bigint', NULL::integer, 'NO', NULL::text),
        ('tb_content_image_edit_input', 'f_create_user_id', 'bigint', NULL::integer, 'NO', NULL::text),
        ('tb_content_image_edit_input', 'f_request_id', 'character varying', 128, 'NO', NULL::text),
        ('tb_content_image_edit_input', 'f_request_hash', 'character varying', 64, 'NO', NULL::text),
        ('tb_content_image_edit_input', 'f_content_item_id', 'bigint', NULL::integer, 'NO', NULL::text),
        ('tb_content_image_edit_input', 'f_base_body_id', 'bigint', NULL::integer, 'NO', NULL::text),
        ('tb_content_image_edit_input', 'f_base_item_version', 'bigint', NULL::integer, 'NO', NULL::text),
        ('tb_content_image_edit_input', 'f_base_body_version', 'bigint', NULL::integer, 'NO', NULL::text),
        ('tb_content_image_edit_input', 'f_base_body_hash', 'character varying', 64, 'NO', NULL::text),
        ('tb_content_image_edit_input', 'f_command_id', 'bigint', NULL::integer, 'YES', NULL::text),
        ('tb_content_image_edit_input', 'f_input_hash', 'character varying', 64, 'NO', NULL::text),
        ('tb_content_image_edit_input', 'f_input_json', 'text', NULL::integer, 'NO', NULL::text),
        ('tb_content_image_edit_input', 'f_refresh_time', 'bigint', NULL::integer, 'NO', '0'),
        ('tb_content_image_edit_input', 'f_version', 'bigint', NULL::integer, 'NO', '0'),
        ('tb_content_image_edit_input', 'f_deleted', 'smallint', NULL::integer, 'NO', '0'),
        ('tb_content_image_edit_input', 'f_create_time', 'timestamp without time zone', NULL::integer, 'NO', 'CURRENT_TIMESTAMP'),
        ('tb_content_image_edit_input', 'f_update_time', 'timestamp without time zone', NULL::integer, 'NO', 'CURRENT_TIMESTAMP'),
        ('tb_content_image_edit_candidate', 'f_id', 'bigint', NULL::integer, 'NO', NULL::text),
        ('tb_content_image_edit_candidate', 'f_workspace_id', 'bigint', NULL::integer, 'NO', NULL::text),
        ('tb_content_image_edit_candidate', 'f_edit_input_id', 'bigint', NULL::integer, 'NO', NULL::text),
        ('tb_content_image_edit_candidate', 'f_job_id', 'bigint', NULL::integer, 'NO', NULL::text),
        ('tb_content_image_edit_candidate', 'f_generated_asset_id', 'bigint', NULL::integer, 'NO', NULL::text),
        ('tb_content_image_edit_candidate', 'f_document_hash', 'character varying', 64, 'NO', NULL::text),
        ('tb_content_image_edit_candidate', 'f_document_json', 'text', NULL::integer, 'NO', NULL::text),
        ('tb_content_image_edit_candidate', 'f_adopted_body_id', 'bigint', NULL::integer, 'YES', NULL::text),
        ('tb_content_image_edit_candidate', 'f_create_user_id', 'bigint', NULL::integer, 'NO', NULL::text),
        ('tb_content_image_edit_candidate', 'f_refresh_time', 'bigint', NULL::integer, 'NO', '0'),
        ('tb_content_image_edit_candidate', 'f_version', 'bigint', NULL::integer, 'NO', '0'),
        ('tb_content_image_edit_candidate', 'f_deleted', 'smallint', NULL::integer, 'NO', '0'),
        ('tb_content_image_edit_candidate', 'f_create_time', 'timestamp without time zone', NULL::integer, 'NO', 'CURRENT_TIMESTAMP'),
        ('tb_content_image_edit_candidate', 'f_update_time', 'timestamp without time zone', NULL::integer, 'NO', 'CURRENT_TIMESTAMP'),
        ('tb_platform_account', 'f_connection_binding_json', 'text', NULL::integer, 'YES', NULL::text),
        ('tb_platform_rule_test_grant', 'f_protocol_binding_snapshot_json', 'text', NULL::integer, 'YES', NULL::text),
        ('tb_platform_rule_test_grant', 'f_credential_version', 'bigint', NULL::integer, 'YES', NULL::text),
        ('tb_platform_rule_test_grant', 'f_external_identity_hash', 'character varying', 64, 'YES', NULL::text),
        ('tb_platform_rule_test_grant', 'f_auth_expires_at', 'timestamp without time zone', NULL::integer, 'YES', NULL::text),
        ('tb_publish_package_version', 'f_protocol_binding_snapshot_json', 'text', NULL::integer, 'YES', NULL::text),
        ('tb_publish_package_version', 'f_execution_contract_hash', 'character varying', 64, 'YES', NULL::text),
        ('tb_publish_package_version', 'f_request_id', 'character varying', 128, 'YES', NULL::text),
        ('tb_publish_package_version', 'f_request_hash', 'character varying', 64, 'YES', NULL::text),
        ('tb_publish_package_version', 'f_request_type', 'character varying', 32, 'YES', NULL::text),
        ('tb_publish_package_version', 'f_expected_target_version', 'bigint', NULL::integer, 'YES', NULL::text),
        ('tb_publish_package_version', 'f_expected_current_version_id', 'bigint', NULL::integer, 'YES', NULL::text),
        ('tb_content_source_snapshot', 'f_reader_version', 'character varying', 64, 'NO', NULL::text),
        ('tb_content_source_snapshot', 'f_snapshot_json', 'jsonb', NULL::integer, 'NO', NULL::text),
        ('tb_creative_brief', 'f_source_snapshot_id', 'bigint', NULL::integer, 'YES', NULL::text)
),
actual_columns AS (
    SELECT
        c.table_name,
        c.column_name,
        c.data_type,
        c.character_maximum_length,
        c.is_nullable,
        pg_get_expr(d.adbin, d.adrelid) AS column_default
    FROM information_schema.columns c
    LEFT JOIN pg_class rel
        ON rel.relnamespace = 'public'::regnamespace
       AND rel.relname = c.table_name
       AND rel.relkind IN ('r', 'p')
    LEFT JOIN pg_attribute attr
        ON attr.attrelid = rel.oid
       AND attr.attname = c.column_name
       AND attr.attnum > 0
       AND NOT attr.attisdropped
    LEFT JOIN pg_attrdef d
        ON d.adrelid = attr.attrelid
       AND d.adnum = attr.attnum
    WHERE c.table_schema = 'public'
)
SELECT
    'missing_or_wrong_release_column' AS check_name,
    r.table_name,
    r.column_name,
    format(
        'type=%s length=%s nullable=%s default=%s',
        r.expected_type,
        COALESCE(r.expected_length::text, '-'),
        r.expected_nullable,
        COALESCE(r.expected_default, '<none>')
    ) AS expected,
    CASE
        WHEN a.column_name IS NULL THEN 'missing'
        ELSE format(
            'type=%s length=%s nullable=%s default=%s',
            a.data_type,
            COALESCE(a.character_maximum_length::text, '-'),
            a.is_nullable,
            COALESCE(a.column_default, '<none>')
        )
    END AS actual
FROM required_columns r
LEFT JOIN actual_columns a
    ON a.table_name = r.table_name
   AND a.column_name = r.column_name
WHERE a.column_name IS NULL
   OR a.data_type <> r.expected_type
   OR COALESCE(a.character_maximum_length, -1) <> COALESCE(r.expected_length, -1)
   OR a.is_nullable <> r.expected_nullable
   OR (
       r.expected_default IS NULL
       AND a.column_default IS NOT NULL
   )
   OR (
       r.expected_default IS NOT NULL
       AND (
           a.column_default IS NULL
           OR lower(regexp_replace(regexp_replace(a.column_default, '\s+', '', 'g'), '[()]', '', 'g'))
              <> lower(regexp_replace(regexp_replace(r.expected_default, '\s+', '', 'g'), '[()]', '', 'g'))
       )
   )
ORDER BY r.table_name, r.column_name;

WITH release_tables(table_name) AS (
    VALUES
        ('tb_content_image_edit_input'),
        ('tb_content_image_edit_candidate')
),
release_relations AS (
    SELECT r.table_name, c.oid
    FROM release_tables r
    LEFT JOIN pg_class c
        ON c.relnamespace = 'public'::regnamespace
       AND c.relname = r.table_name
       AND c.relkind IN ('r', 'p')
)
SELECT
    'missing_or_wrong_release_primary_key' AS check_name,
    r.table_name,
    'exactly one primary key' AS expected,
    format('primary_key_count=%s', count(pk.oid)) AS actual
FROM release_relations r
LEFT JOIN pg_constraint pk
    ON pk.conrelid = r.oid
   AND pk.contype = 'p'
GROUP BY r.table_name
HAVING count(pk.oid) <> 1
ORDER BY r.table_name;

WITH release_tables(table_name) AS (
    VALUES
        ('tb_content_image_edit_input'),
        ('tb_content_image_edit_candidate')
)
SELECT
    'forbidden_release_constraint' AS check_name,
    c.relname AS table_name,
    con.conname AS object_name,
    CASE con.contype
        WHEN 'f' THEN 'foreign key'
        WHEN 'c' THEN 'check'
        ELSE con.contype::text
    END AS actual
FROM release_tables r
JOIN pg_class c
    ON c.relnamespace = 'public'::regnamespace
   AND c.relname = r.table_name
JOIN pg_constraint con
    ON con.conrelid = c.oid
   AND con.contype IN ('f', 'c')
ORDER BY c.relname, con.conname;

WITH release_tables(table_name) AS (
    VALUES
        ('tb_content_image_edit_input'),
        ('tb_content_image_edit_candidate')
)
SELECT
    'forbidden_release_trigger' AS check_name,
    c.relname AS table_name,
    t.tgname AS object_name,
    'non-internal trigger' AS actual
FROM release_tables r
JOIN pg_class c
    ON c.relnamespace = 'public'::regnamespace
   AND c.relname = r.table_name
JOIN pg_trigger t
    ON t.tgrelid = c.oid
   AND NOT t.tgisinternal
ORDER BY c.relname, t.tgname;

WITH expected_indexes(
    index_name,
    table_name,
    expected_columns,
    expected_options,
    expected_unique,
    expected_predicate,
    expected_key_count,
    expected_included_count
) AS (
    VALUES
        ('uk_tb_content_image_edit_input_request', 'tb_content_image_edit_input',
            'f_workspace_id ASC,f_create_user_id ASC,f_request_id ASC', '0,0,0', true, NULL::text, 3, 0),
        ('uk_tb_content_image_edit_input_command', 'tb_content_image_edit_input',
            'f_workspace_id ASC,f_command_id ASC', '0,0', true, '(f_command_id IS NOT NULL)', 2, 0),
        ('idx_tb_content_image_edit_input_item', 'tb_content_image_edit_input',
            'f_workspace_id ASC,f_content_item_id ASC,f_create_time DESC,f_id DESC', '0,0,1,1', false,
            '(f_deleted = 0)', 4, 0),
        ('uk_tb_content_image_edit_candidate_input', 'tb_content_image_edit_candidate',
            'f_workspace_id ASC,f_edit_input_id ASC', '0,0', true, NULL::text, 2, 0),
        ('uk_tb_content_image_edit_candidate_job', 'tb_content_image_edit_candidate',
            'f_workspace_id ASC,f_job_id ASC', '0,0', true, NULL::text, 2, 0),
        ('uk_tb_content_image_edit_candidate_adopted', 'tb_content_image_edit_candidate',
            'f_workspace_id ASC,f_adopted_body_id ASC', '0,0', true, '(f_adopted_body_id IS NOT NULL)', 2, 0),
        ('uk_tb_publish_package_version_request', 'tb_publish_package_version',
            'f_workspace_id ASC,f_plan_target_id ASC,f_request_id ASC', '0,0,0', true,
            '(f_deleted = 0 AND f_request_id IS NOT NULL)', 3, 0)
),
actual_indexes AS (
    SELECT
        index_class.relname AS index_name,
        table_class.relname AS table_name,
        index_data.indisunique AS is_unique,
        index_data.indisvalid AS is_valid,
        index_data.indisready AS is_ready,
        index_data.indnkeyatts AS key_count,
        index_data.indnatts - index_data.indnkeyatts AS included_count,
        string_agg(
            CASE
                WHEN keys.attnum > 0 THEN format(
                    '%I %s',
                    attributes.attname,
                    CASE
                        WHEN (index_data.indoption[keys.ordinality::integer]::integer & 1) = 1 THEN 'DESC'
                        ELSE 'ASC'
                    END
                )
                ELSE format('expression[%s]', keys.ordinality)
            END,
            ',' ORDER BY keys.ordinality
        ) AS index_columns,
        string_agg(
            (index_data.indoption[keys.ordinality::integer]::integer & 1)::text,
            ',' ORDER BY keys.ordinality
        ) AS index_options,
        pg_get_expr(index_data.indpred, index_data.indrelid) AS predicate
    FROM pg_class index_class
    JOIN pg_index index_data
        ON index_data.indexrelid = index_class.oid
    JOIN pg_class table_class
        ON table_class.oid = index_data.indrelid
    JOIN pg_namespace index_namespace
        ON index_namespace.oid = index_class.relnamespace
    JOIN pg_namespace table_namespace
        ON table_namespace.oid = table_class.relnamespace
    JOIN LATERAL unnest(index_data.indkey) WITH ORDINALITY AS keys(attnum, ordinality)
        ON true
    LEFT JOIN pg_attribute attributes
        ON attributes.attrelid = index_data.indrelid
       AND attributes.attnum = keys.attnum
       AND attributes.attnum > 0
       AND NOT attributes.attisdropped
    WHERE index_namespace.nspname = 'public'
      AND table_namespace.nspname = 'public'
      AND index_class.relname IN (SELECT index_name FROM expected_indexes)
    GROUP BY
        index_class.relname,
        table_class.relname,
        index_data.indisunique,
        index_data.indisvalid,
        index_data.indisready,
        index_data.indnkeyatts,
        index_data.indnatts,
        index_data.indrelid,
        index_data.indpred
)
SELECT
    CASE
        WHEN a.index_name IS NULL THEN 'missing_release_index'
        ELSE 'wrong_release_index'
    END AS check_name,
    e.index_name,
    e.table_name,
    format(
        'columns=%s options=%s unique=%s predicate=%s keys=%s included=%s valid=true ready=true',
        e.expected_columns,
        e.expected_options,
        e.expected_unique,
        COALESCE(e.expected_predicate, '<none>'),
        e.expected_key_count,
        e.expected_included_count
    ) AS expected,
    CASE
        WHEN a.index_name IS NULL THEN 'missing'
        ELSE format(
            'table=%s columns=%s options=%s unique=%s predicate=%s keys=%s included=%s valid=%s ready=%s',
            a.table_name,
            a.index_columns,
            a.index_options,
            a.is_unique,
            COALESCE(a.predicate, '<none>'),
            a.key_count,
            a.included_count,
            a.is_valid,
            a.is_ready
        )
    END AS actual
FROM expected_indexes e
LEFT JOIN actual_indexes a
    ON a.index_name = e.index_name
WHERE a.index_name IS NULL
   OR a.table_name <> e.table_name
   OR a.index_columns <> e.expected_columns
   OR a.index_options <> e.expected_options
   OR a.is_unique <> e.expected_unique
   OR a.key_count <> e.expected_key_count
   OR a.included_count <> e.expected_included_count
   OR a.is_valid IS DISTINCT FROM true
   OR a.is_ready IS DISTINCT FROM true
   OR lower(regexp_replace(
          regexp_replace(COALESCE(a.predicate, ''), '^\((.*)\)$', '\1'),
          '\s+', '', 'g'
      ))
      <> lower(regexp_replace(
          regexp_replace(COALESCE(e.expected_predicate, ''), '^\((.*)\)$', '\1'),
          '\s+', '', 'g'
      ))
ORDER BY e.table_name, e.index_name;
