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
