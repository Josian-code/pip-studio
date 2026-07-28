-- Pip Studio workspace initialization data.
-- Module: Workspace 租户模块
-- Source: module-first seed baseline split from the previous monolithic baseline.
-- Boundary: initialization data, dictionaries, default config and built-in seeds only.

BEGIN;

INSERT INTO tb_workspace (
    f_id, f_name, f_owner_user_id, f_default_timezone, f_status,
    f_meta_json, f_create_user_id, f_update_user_id
)
SELECT
    1101000000000101,
    'Pip Studio Demo Workspace',
    1101000000000001,
    'Asia/Shanghai',
    'active',
    '{"seed":"module-baseline","positioning":"个人 IP Agent SaaS 演示空间"}',
    1101000000000001,
    1101000000000001
WHERE NOT EXISTS (SELECT 1 FROM tb_workspace WHERE f_id = 1101000000000101);


INSERT INTO tb_workspace_member (
    f_id, f_workspace_id, f_user_id, f_role, f_status,
    f_invited_by_user_id, f_joined_time, f_meta_json, f_create_user_id, f_update_user_id
)
SELECT
    1101000000000201,
    1101000000000101,
    1101000000000001,
    'owner',
    'active',
    0,
    CURRENT_TIMESTAMP,
    '{"permissions":["workspace.manage","account.manage","content.write","publish.write","execution.read","admin.view"]}',
    1101000000000001,
    1101000000000001
WHERE NOT EXISTS (SELECT 1 FROM tb_workspace_member WHERE f_id = 1101000000000201);

-- 公共热榜与系统 RSS 的 Command、Job、采集记录和对象存储归属均使用独立系统 Workspace。
INSERT INTO tb_workspace (
    f_id, f_name, f_owner_user_id, f_default_timezone, f_status,
    f_meta_json, f_create_user_id, f_update_user_id
)
SELECT
    1101000000000911,
    'Pip Studio System Workspace',
    1101000000000901,
    'UTC',
    'active',
    '{"seed":"module-baseline","systemWorkspace":true,"interactive":false}',
    1101000000000901,
    1101000000000901
WHERE NOT EXISTS (SELECT 1 FROM tb_workspace WHERE f_id = 1101000000000911);

INSERT INTO tb_workspace_member (
    f_id, f_workspace_id, f_user_id, f_role, f_status,
    f_invited_by_user_id, f_joined_time, f_meta_json, f_create_user_id, f_update_user_id
)
SELECT
    1101000000000921,
    1101000000000911,
    1101000000000901,
    'owner',
    'active',
    0,
    CURRENT_TIMESTAMP,
    '{"systemMembership":true,"permissions":["inspiration.collect","execution.write","execution.read"]}',
    1101000000000901,
    1101000000000901
WHERE NOT EXISTS (SELECT 1 FROM tb_workspace_member WHERE f_id = 1101000000000921);


COMMIT;
