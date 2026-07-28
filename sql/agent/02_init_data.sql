-- Pip Studio agent initialization data.
-- Module: Agent 会话和工具执行模块
-- Source: module-first seed baseline split from the previous monolithic baseline.
-- Boundary: initialization data, dictionaries, default config and built-in seeds only.

BEGIN;

INSERT INTO tb_agent_session (
    f_id, f_workspace_id, f_user_id, f_agent_key, f_session_key, f_status,
    f_summary_json, f_state_json, f_trace_id, f_meta_json, f_create_user_id, f_update_user_id
)
SELECT
    1101000000008001,
    1101000000000101,
    1101000000000001,
    'workspace_operator',
    'seed-v110-session',
    'active',
    '{"summary":"默认智能运营助手会话"}',
    '{"stage":"demo"}',
    'seed-v110',
    '{"seed":"module-baseline"}',
    1101000000000001,
    1101000000000001
WHERE NOT EXISTS (SELECT 1 FROM tb_agent_session WHERE f_id = 1101000000008001);


INSERT INTO tb_agent_turn (
    f_id, f_workspace_id, f_agent_session_id, f_user_id, f_turn_seq,
    f_user_message, f_plan_json, f_assistant_text, f_cards_json,
    f_status, f_trace_id, f_create_user_id, f_update_user_id
)
SELECT
    1101000000008101,
    1101000000000101,
    1101000000008001,
    1101000000000001,
    1,
    '帮我把今天的 AI 工具热点变成一篇公众号草稿',
    '{"steps":["选择热点","生成文章","准备发布包"]}',
    '已为当前 Workspace 准备一篇演示草稿和发布包。',
    '[{"type":"content","contentItemId":1101000000004001},{"type":"job","jobId":1101000000007101}]',
    'completed',
    'seed-v110',
    1101000000000001,
    1101000000000001
WHERE NOT EXISTS (SELECT 1 FROM tb_agent_turn WHERE f_id = 1101000000008101);


COMMIT;
