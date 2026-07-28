-- Pip Studio system initialization data.
-- Module: 系统配置模块
-- Source: module-first seed baseline split from the previous monolithic baseline.
-- Boundary: initialization data, dictionaries, default config and built-in seeds only.

BEGIN;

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


COMMIT;
