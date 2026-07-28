-- Pip Studio operation initialization data.
-- Module: 运营复盘模块
-- Source: module-first seed baseline split from the previous monolithic baseline.
-- Boundary: initialization data, dictionaries, default config and built-in seeds only.

BEGIN;

INSERT INTO tb_growth_goal (
    f_id, f_workspace_id, f_platform_account_id, f_goal_type, f_title, f_description,
    f_target_metric, f_target_value, f_current_value, f_start_date, f_end_date,
    f_status, f_trace_id, f_meta_json, f_create_user_id, f_update_user_id
)
SELECT
    1101000000003201,
    1101000000000101,
    1101000000002101,
    'content_cadence',
    '稳定建立 AI 工具个人 IP',
    '每周持续输出 3 篇结构化公众号内容，沉淀个人 IP 资产。',
    'weekly_content_count',
    3,
    1,
    DATE '2026-06-01',
    DATE '2026-06-30',
    'active',
    'seed-v110',
    '{"seed":"module-baseline"}',
    1101000000000001,
    1101000000000001
WHERE NOT EXISTS (SELECT 1 FROM tb_growth_goal WHERE f_id = 1101000000003201);


INSERT INTO tb_topic_idea (
    f_id, f_workspace_id, f_platform_account_id, f_growth_goal_id, f_source_type,
    f_source_ref_id, f_topic_type, f_title, f_summary, f_planned_content_type,
    f_status, f_trace_id, f_meta_json, f_create_user_id, f_update_user_id
)
SELECT
    1101000000003301,
    1101000000000101,
    1101000000002101,
    1101000000003201,
    'hotspot',
    1101000000003101,
    'article',
    '我用 Agent 重做了一套自媒体工作流',
    '从普通创作者视角解释 Agent 工作流如何落到选题、创作、发布准备。',
    'article',
    'selected',
    'seed-v110',
    '{"fit":95,"timeliness":88,"platformFit":"wechat_mp"}',
    1101000000000001,
    1101000000000001
WHERE NOT EXISTS (SELECT 1 FROM tb_topic_idea WHERE f_id = 1101000000003301);


INSERT INTO tb_topic_score (
    f_id, f_workspace_id, f_topic_idea_id, f_score_type, f_score_value,
    f_score_json, f_evidence_json, f_status, f_trace_id, f_create_user_id, f_update_user_id
)
SELECT
    1101000000003311,
    1101000000000101,
    1101000000003301,
    'v110_demo_fit',
    95,
    '{"fit":95,"timeliness":88}',
    '{"source":"seed"}',
    'active',
    'seed-v110',
    1101000000000001,
    1101000000000001
WHERE NOT EXISTS (SELECT 1 FROM tb_topic_score WHERE f_id = 1101000000003311);


COMMIT;
