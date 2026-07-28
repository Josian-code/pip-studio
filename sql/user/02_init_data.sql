-- Pip Studio user initialization data.
-- Module: 用户身份模块
-- Source: module-first seed baseline split from the previous monolithic baseline.
-- Boundary: initialization data, dictionaries, default config and built-in seeds only.

BEGIN;

INSERT INTO tb_user (
    f_id, f_name, f_password_text, f_role, f_avatar_url,
    f_onboarding_completed, f_onboarding_step,
    f_onboarding_draft_json
)
SELECT
    1101000000000001,
    'admin',
    'SM4:R/5Xc6eQuROOc3UkwIFilpR9upWwPL+RUzsnLxSViFVUtRJX8WIHvt41zhOz6CEV',
    'admin',
    '',
    true,
    4,
    '{"seed":"module-baseline","positioning":"个人 IP Agent SaaS 演示用户"}'
WHERE NOT EXISTS (SELECT 1 FROM tb_user WHERE f_id = 1101000000000001);

-- 系统后台任务主体不提供用户名和密码，不能通过登录接口进入普通用户会话。
INSERT INTO tb_user (
    f_id, f_name, f_nickname, f_password_text, f_role, f_status, f_avatar_url,
    f_onboarding_completed, f_onboarding_step, f_onboarding_draft_json
)
SELECT
    1101000000000901,
    NULL,
    'Pip Studio System',
    NULL,
    'system',
    'system',
    '',
    true,
    0,
    '{"seed":"module-baseline","systemPrincipal":true,"loginAllowed":false}'
WHERE NOT EXISTS (SELECT 1 FROM tb_user WHERE f_id = 1101000000000901);


COMMIT;
