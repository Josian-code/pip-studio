-- Pip Studio system initialization data.
-- Module: 系统配置模块
-- Source: module-first seed baseline split from the previous monolithic baseline.
-- Boundary: initialization data, dictionaries, default config and built-in seeds only.

BEGIN;

-- 首次初始化的显式后台职责只授予指定内置管理员；不从 admin 角色批量推导权限。
-- 与在线授权写入串行化；已有任何授予（含撤销、逻辑删除）时整体跳过，
-- 不补齐缺失职责、不覆盖理由/版本，也不复活历史授权。
LOCK TABLE tb_admin_permission_grant IN SHARE ROW EXCLUSIVE MODE;

INSERT INTO tb_system_setting (f_id, f_setting_key, f_value_json)
SELECT *
FROM (
    VALUES
        (1101000000010001::bigint, 'v110.platforms', '{"wechat_mp":"微信公众号","baijiahao":"百家号","xiaohongshu":"小红书"}'),
        (1101000000010002::bigint, 'v110.ui_style', '{"default":"neutral-workbench","primary":"#1d1d1f","background":"#f5f5f7"}'),
        (1101000000010003::bigint, 'web.config', '{}')
) AS seed(f_id, f_setting_key, f_value_json)
WHERE NOT EXISTS (
    SELECT 1
    FROM tb_system_setting s
    WHERE s.f_id = seed.f_id
       OR s.f_setting_key = seed.f_setting_key
);

WITH bootstrap_admin AS (
    SELECT f_id
    FROM tb_user
    WHERE f_id = 1101000000000001
      AND f_name = 'admin'
      AND f_role = 'admin'
      AND f_status = 'active'
      AND f_deleted = 0
    FOR SHARE
), bootstrap_actor AS (
    SELECT f_id
    FROM tb_user
    WHERE f_id = 1101000000000901
      AND f_role = 'system'
      AND f_status = 'system'
      AND f_deleted = 0
    FOR SHARE
)
INSERT INTO tb_admin_permission_grant (
    f_id, f_subject_user_id, f_permission_key, f_enabled, f_reason,
    f_create_user_id, f_update_user_id
)
SELECT
    seed.f_id, subject.f_id, seed.f_permission_key, true,
    '系统首次初始化：指定内置管理员的后台社交媒体基础职责与权限维护职责',
    actor.f_id, actor.f_id
FROM bootstrap_admin subject
CROSS JOIN bootstrap_actor actor
CROSS JOIN (
    VALUES
        (1101000000010201::bigint, 'admin.permission.manage'),
        (1101000000010202::bigint, 'socialPlatform.read'),
        (1101000000010203::bigint, 'socialPlatform.config.edit'),
        (1101000000010204::bigint, 'socialPlatform.integration.edit'),
        (1101000000010205::bigint, 'socialPlatform.account.read'),
        (1101000000010206::bigint, 'socialPlatform.account.edit')
) AS seed(f_id, f_permission_key)
WHERE NOT EXISTS (SELECT 1 FROM tb_admin_permission_grant);


COMMIT;
