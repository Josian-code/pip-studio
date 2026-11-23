-- Pip Studio account initialization data.
-- Module: 账号和发布偏好模块
-- Source: module-first seed baseline split from the previous monolithic baseline.
-- Boundary: initialization data, dictionaries, default config and built-in seeds only.

BEGIN;

-- 已定义连接方式的平台目录：只登记平台和无秘密表单定义，不创建场景、应用或未部署协议。
-- 已有目录保留自定义名称、开关和参数定义；只修正明确匹配的旧种子。
-- 内置品牌资源复用 frontend/public/platform-logos；自定义 Logo 不被初始化覆盖。
WITH definitions AS (
    SELECT jsonb_build_object(
        'key', 'oauth', 'type', 'oauth', 'displayName', '前往平台授权',
        'description', '登录平台并确认授权后，自动读取账号信息。',
        'guide', jsonb_build_object('steps', jsonb_build_array(
            '接入完成后，前往平台登录并确认授权。',
            '返回后自动读取账号信息，无需手动复制 Token。')),
        'fields', '[]'::jsonb
    ) AS oauth_method,
    jsonb_build_object(
        'key', 'qrcode', 'type', 'qrcode', 'displayName', '扫码登录',
        'description', '使用平台 App 扫码并确认登录。',
        'guide', jsonb_build_object('steps', jsonb_build_array(
            '接入完成后，使用平台 App 扫码并确认登录。',
            '登录成功后自动读取账号信息。')),
        'fields', '[]'::jsonb
    ) AS qrcode_method,
    jsonb_build_object(
        'key', 'localSession', 'type', 'localSession', 'displayName', '浏览器登录',
        'description', '在平台登录窗口中登录自己的账号。',
        'guide', jsonb_build_object('steps', jsonb_build_array(
            '接入完成后，在打开的平台登录窗口中登录自己的账号。',
            '登录状态由连接程序保存，无需手动复制 Cookie。')),
        'fields', '[]'::jsonb
    ) AS local_method
), directory(id, platform_key, name, official_site, documentation_url, service_region, method_kind) AS (
    VALUES
        (1101000000002001::bigint, 'wechat_mp', '微信公众号', 'https://mp.weixin.qq.com/',
            'https://developers.weixin.qq.com/doc/offiaccount/Getting_Started/Overview.html', '中国大陆', 'wechat'),
        (1101000000002501::bigint, 'douyin', '抖音', 'https://www.douyin.com/',
            'https://developer.open-douyin.com/', '中国大陆', 'douyin'),
        (1101000000002502::bigint, 'xiaohongshu', '小红书', 'https://www.xiaohongshu.com/',
            NULL, '中国大陆', 'local'),
        (1101000000002503::bigint, 'kuaishou', '快手', 'https://www.kuaishou.com/',
            'https://open.kuaishou.com/', '中国大陆', 'oauth'),
        (1101000000002504::bigint, 'bilibili', '哔哩哔哩', 'https://www.bilibili.com/',
            'https://openhome.bilibili.com/', '中国大陆', 'oauth'),
        (1101000000002506::bigint, 'tiktok', 'TikTok', 'https://www.tiktok.com/',
            'https://developers.tiktok.com/', '国际', 'oauth'),
        (1101000000002507::bigint, 'youtube', 'YouTube', 'https://www.youtube.com/',
            'https://developers.google.com/youtube/v3', '国际', 'oauth'),
        (1101000000002508::bigint, 'facebook', 'Facebook', 'https://www.facebook.com/',
            'https://developers.facebook.com/docs/', '国际', 'oauth'),
        (1101000000002509::bigint, 'instagram', 'Instagram', 'https://www.instagram.com/',
            'https://developers.facebook.com/docs/instagram-platform/', '国际', 'oauth'),
        (1101000000002510::bigint, 'threads', 'Threads', 'https://www.threads.com/',
            'https://developers.facebook.com/docs/threads/', '国际', 'oauth'),
        (1101000000002511::bigint, 'x', 'X', 'https://x.com/',
            'https://docs.x.com/', '国际', 'oauth'),
        (1101000000002512::bigint, 'pinterest', 'Pinterest', 'https://www.pinterest.com/',
            'https://developers.pinterest.com/', '国际', 'oauth'),
        (1101000000002513::bigint, 'linkedin', 'LinkedIn', 'https://www.linkedin.com/',
            'https://learn.microsoft.com/en-us/linkedin/', '国际', 'oauth')
)
INSERT INTO tb_social_platform (
    f_id, f_platform_key, f_name, f_official_site, f_documentation_url, f_service_region,
    f_description, f_catalog_stage, f_status, f_allow_add_account, f_allow_prepare, f_allow_submit,
    f_connection_config_json, f_content_types_json, f_logo_url
)
SELECT directory.id, directory.platform_key, directory.name, directory.official_site,
       directory.documentation_url, directory.service_region,
       CASE directory.platform_key
           WHEN 'wechat_mp' THEN '微信公众号面向订阅用户发布图文和图片。账号管理员从开发者控制台获取 AppID、AppSecret，填写后检查连接。'
           WHEN 'douyin' THEN '抖音以短视频和图集内容为主。目录提供平台授权和扫码两种连接定义，用户选择方式并按指引登录。'
           WHEN 'xiaohongshu' THEN '小红书以图文笔记和视频内容为主。目录采用浏览器登录方式，用户登录自己的创作者账号并按指引完成连接。'
           WHEN 'kuaishou' THEN '快手以短视频内容为主。目录采用平台授权方式，由用户登录并确认授权。'
           WHEN 'bilibili' THEN '哔哩哔哩以视频创作和投稿为主。目录采用开放平台授权方式，用户登录并确认授权；应用凭据由后台维护。'
           WHEN 'tiktok' THEN 'TikTok 以短视频和图片内容为主。目录采用平台授权方式，用户登录并确认授权。'
           WHEN 'youtube' THEN 'YouTube 用于发布和管理视频。目录采用平台授权方式，用户登录 Google 账号并选择对应频道。'
           WHEN 'facebook' THEN 'Facebook 用于发布社交内容。目录采用平台授权方式，用户登录后选择自己有权管理的 Facebook 公共主页（Page）。'
           WHEN 'instagram' THEN 'Instagram 以图片和视频内容为主。目录采用平台授权方式，用户按指引连接符合接口要求的账号。'
           WHEN 'threads' THEN 'Threads 以文字交流、图片和视频内容为主。目录采用平台授权方式，用户登录并确认授权。'
           WHEN 'x' THEN 'X 用于发布文字、图片和视频动态。目录采用平台授权方式，用户登录并确认授权。'
           WHEN 'pinterest' THEN 'Pinterest 以图片和视频 Pin 为主。目录采用平台授权方式，用户连接账号后选择用于发布的画板。'
           WHEN 'linkedin' THEN 'LinkedIn 面向职业与行业交流。目录采用平台授权方式，用户登录并确认授权，参考接入实现面向个人账号发布。'
       END,
       'recordable', 'active', true, false, false,
       jsonb_build_object('schemaVersion', 1, 'methods',
           CASE directory.method_kind
               WHEN 'wechat' THEN '[]'::jsonb
               WHEN 'douyin' THEN jsonb_build_array(definitions.oauth_method, definitions.qrcode_method)
               WHEN 'local' THEN jsonb_build_array(definitions.local_method)
               ELSE jsonb_build_array(definitions.oauth_method)
           END)::text,
       CASE directory.platform_key
           WHEN 'wechat_mp' THEN '["article","image"]'
           WHEN 'douyin' THEN '["image","video"]'
           WHEN 'xiaohongshu' THEN '["image","video"]'
           WHEN 'kuaishou' THEN '["video"]'
           WHEN 'bilibili' THEN '["video"]'
           WHEN 'tiktok' THEN '["image","video"]'
           WHEN 'youtube' THEN '["video"]'
           WHEN 'facebook' THEN '["article","image","video"]'
           WHEN 'instagram' THEN '["image","video"]'
           WHEN 'threads' THEN '["article","image","video"]'
           WHEN 'x' THEN '["article","image","video"]'
           WHEN 'pinterest' THEN '["image","video"]'
           WHEN 'linkedin' THEN '["article","image","video"]'
           ELSE '[]'
       END,
       CASE directory.platform_key
           WHEN 'wechat_mp' THEN 'assets/images/platform-logos/微信公众号.png'
           WHEN 'douyin' THEN 'assets/images/platform-logos/抖音.png'
           WHEN 'xiaohongshu' THEN 'assets/images/platform-logos/小红书.png'
           WHEN 'kuaishou' THEN 'assets/images/platform-logos/快手.png'
           WHEN 'bilibili' THEN 'assets/images/platform-logos/哔哩哔哩.png'
           WHEN 'tiktok' THEN 'assets/images/platform-logos/TikTok.png'
           WHEN 'youtube' THEN 'assets/images/platform-logos/YouTube.png'
           WHEN 'facebook' THEN 'assets/images/platform-logos/Facebook.png'
           WHEN 'instagram' THEN 'assets/images/platform-logos/Instagram.png'
           WHEN 'threads' THEN 'assets/images/platform-logos/catalog/threads.net-b21d0b295038.ico'
           WHEN 'x' THEN 'assets/images/platform-logos/catalog/x.com-7f7ed12dfe7a.png'
           WHEN 'pinterest' THEN 'assets/images/platform-logos/catalog/pinterest.com-ff5effacb4d4.png'
           WHEN 'linkedin' THEN 'assets/images/platform-logos/catalog/linkedin.com-68c1e55b7e75.png'
       END
FROM directory CROSS JOIN definitions
ON CONFLICT (f_platform_key) DO UPDATE
SET f_description = EXCLUDED.f_description,
    f_version = tb_social_platform.f_version + 1,
    f_update_time = CURRENT_TIMESTAMP
WHERE tb_social_platform.f_deleted = 0
  AND (NULLIF(BTRIM(tb_social_platform.f_description), '') IS NULL
    OR tb_social_platform.f_description IN (
      '微信公众号内容发布平台。',
      '沿用既有公众号 AppID/AppSecret 连接；真实草稿能力由场景规则与适配器判断。',
      '待接入平台；账号记录与参数保存不代表授权、连接检测或投递可用。',
      'Facebook 用于发布社交内容。目录采用平台授权方式，用户登录后选择自己有权管理的发布目标。',
      'LinkedIn 面向职业与行业交流。目录采用平台授权方式，用户登录后选择有权发布的个人或组织目标。'));

-- 统一前后台 41 个平台入口；仅补充建档目录，不开启连接、发布准备或提交。
-- BEGIN UNIFIED SOCIAL PLATFORM DIRECTORY
WITH directory(id, platform_key, name, logo_url, description, sort_order) AS (
    VALUES
        (1101000000002601::bigint, 'wechat_mp', '公众号', 'assets/images/platform-logos/微信公众号.png', 'MVP 可配置，可用于文章和贴图发布包', 10),
        (1101000000002602::bigint, 'xiaohongshu', '小红书', 'assets/images/platform-logos/小红书.png', '图文笔记账号，待接入', 20),
        (1101000000002603::bigint, 'douyin', '抖音', 'assets/images/platform-logos/抖音.png', '短视频账号，待接入', 30),
        (1101000000002604::bigint, 'kuaishou', '快手', 'assets/images/platform-logos/快手.png', '短视频账号，待接入', 40),
        (1101000000002605::bigint, 'bilibili', '哔哩哔哩', 'assets/images/platform-logos/哔哩哔哩.png', '视频账号，待接入', 50),
        (1101000000002606::bigint, 'baijia', '百家号', 'assets/images/platform-logos/百家号.png', '资讯账号，待接入', 60),
        (1101000000002607::bigint, 'toutiao', '头条号', 'assets/images/platform-logos/头条号.png', '资讯账号，待接入', 70),
        (1101000000002608::bigint, 'weibo', '新浪微博', 'assets/images/platform-logos/新浪微博.png', '微博账号，待接入', 80),
        (1101000000002609::bigint, 'zhihu', '知乎', 'assets/images/platform-logos/知乎.png', '问答账号，待接入', 90),
        (1101000000002610::bigint, 'sohu', '搜狐号', 'assets/images/platform-logos/搜狐号.png', '媒体账号，待接入', 100),
        (1101000000002611::bigint, 'yidian', '一点号', 'assets/images/platform-logos/一点号.png', '资讯账号，待接入', 110),
        (1101000000002612::bigint, 'dayu', '大鱼号', 'assets/images/platform-logos/大鱼号.png', '媒体账号，待接入', 120),
        (1101000000002613::bigint, 'netease', '网易号', 'assets/images/platform-logos/网易号.png', '媒体账号，待接入', 130),
        (1101000000002614::bigint, 'iqiyi', '爱奇艺', 'assets/images/platform-logos/爱奇艺.png', '视频账号，待接入', 140),
        (1101000000002615::bigint, 'weishi', '腾讯微视', 'assets/images/platform-logos/腾讯微视.png', '短视频账号，待接入', 150),
        (1101000000002616::bigint, 'sohu_video', '搜狐视频', 'assets/images/platform-logos/搜狐视频.png', '视频账号，待接入', 160),
        (1101000000002617::bigint, 'pipixia', '皮皮虾', 'assets/images/platform-logos/皮皮虾.png', '社区账号，待接入', 170),
        (1101000000002618::bigint, 'qq_video', '腾讯视频', 'assets/images/platform-logos/腾讯视频.png', '视频账号，待接入', 180),
        (1101000000002619::bigint, 'duoduo', '多多视频', 'assets/images/platform-logos/多多视频.png', '视频账号，待接入', 190),
        (1101000000002620::bigint, 'meipai', '美拍', 'assets/images/platform-logos/美拍.png', '短视频账号，待接入', 200),
        (1101000000002621::bigint, 'acfun', 'AcFun', 'assets/images/platform-logos/AcFun.png', '视频账号，待接入', 210),
        (1101000000002622::bigint, 'kuaichuan', '快传号', 'assets/images/platform-logos/快传号.png', '媒体账号，待接入', 220),
        (1101000000002623::bigint, 'xueqiu', '雪球号', 'assets/images/platform-logos/雪球号.png', '财经账号，待接入', 230),
        (1101000000002624::bigint, 'feng', '蜂网', 'assets/images/platform-logos/蜂网.png', '媒体账号，待接入', 240),
        (1101000000002625::bigint, 'dewu', '得物', 'assets/images/platform-logos/得物.png', '社区账号，待接入', 250),
        (1101000000002626::bigint, 'meiyou', '美柚', 'assets/images/platform-logos/美柚.png', '社区账号，待接入', 260),
        (1101000000002627::bigint, 'douban', '豆瓣', 'assets/images/platform-logos/豆瓣.png', '社区账号，待接入', 270),
        (1101000000002628::bigint, 'csdn', 'CSDN', 'assets/images/platform-logos/CSDN.png', '技术账号，待接入', 280),
        (1101000000002629::bigint, 'jianshu', '简书', 'assets/images/platform-logos/简书.png', '图文账号，待接入', 290),
        (1101000000002630::bigint, 'chejia', '车家号', 'assets/images/platform-logos/车家号.png', '汽车账号，待接入', 300),
        (1101000000002631::bigint, 'xiaohongshu_shop', '小红书商家号', 'assets/images/platform-logos/小红书商家号.png', '商家账号，待接入', 310),
        (1101000000002632::bigint, 'yiche', '易车号', 'assets/images/platform-logos/易车号.png', '汽车账号，待接入', 320),
        (1101000000002633::bigint, 'tiktok', 'TikTok', 'assets/images/platform-logos/TikTok.png', '海外短视频，待接入', 330),
        (1101000000002634::bigint, 'youtube', 'YouTube', 'assets/images/platform-logos/YouTube.png', '海外视频，待接入', 340),
        (1101000000002635::bigint, 'facebook', 'Facebook', 'assets/images/platform-logos/Facebook.png', '海外社媒，待接入', 350),
        (1101000000002636::bigint, 'instagram', 'Instagram', 'assets/images/platform-logos/Instagram.png', '海外图文，待接入', 360),
        (1101000000002637::bigint, 'threads', 'Threads', 'assets/images/platform-logos/catalog/threads.net-b21d0b295038.ico', '社交媒体账号', 370),
        (1101000000002638::bigint, 'x', 'X', 'assets/images/platform-logos/catalog/x.com-7f7ed12dfe7a.png', '社交媒体账号', 380),
        (1101000000002639::bigint, 'pinterest', 'Pinterest', 'assets/images/platform-logos/catalog/pinterest.com-ff5effacb4d4.png', '图片社交账号', 390),
        (1101000000002640::bigint, 'linkedin', 'LinkedIn', 'assets/images/platform-logos/catalog/linkedin.com-68c1e55b7e75.png', '职业社交账号', 400),
        (1101000000002641::bigint, 'other', '其他账号', 'assets/images/platform-logos/其他账号.png', '自定义平台，待接入', 410)
)
INSERT INTO tb_social_platform (
    f_id, f_platform_key, f_name, f_logo_url, f_description, f_sort_order,
    f_catalog_stage, f_status, f_allow_add_account, f_allow_prepare, f_allow_submit
)
SELECT id, platform_key, name, logo_url, description, sort_order,
       'recordable', 'active', true, false, false
FROM directory
ON CONFLICT (f_platform_key) DO UPDATE
SET f_sort_order = CASE WHEN tb_social_platform.f_sort_order = 0 THEN EXCLUDED.f_sort_order ELSE tb_social_platform.f_sort_order END,
    f_logo_url = COALESCE(NULLIF(BTRIM(tb_social_platform.f_logo_url), ''), EXCLUDED.f_logo_url),
    f_version = tb_social_platform.f_version + 1,
    f_update_time = CURRENT_TIMESTAMP
WHERE tb_social_platform.f_deleted = 0
  AND (tb_social_platform.f_sort_order = 0
       OR NULLIF(BTRIM(tb_social_platform.f_logo_url), '') IS NULL);

-- 视频号不再单列入口；只收起未被使用或管理员改动的历史系统种子，保留原行与配置。
UPDATE tb_social_platform p
SET f_deleted = 1, f_version = f_version + 1, f_update_time = CURRENT_TIMESTAMP
WHERE p.f_id = 1101000000002505 AND p.f_platform_key = 'wechat_channels'
  AND p.f_deleted = 0 AND p.f_create_user_id = 0 AND p.f_update_user_id = 0
  AND p.f_publish_config_json::jsonb = '{"schemaVersion":1,"applications":[],"scenes":[]}'::jsonb
  AND NOT EXISTS (SELECT 1 FROM tb_platform_account a WHERE a.f_platform_key = p.f_platform_key);
-- END UNIFIED SOCIAL PLATFORM DIRECTORY

-- 兼容早期公众号目录：只补齐空的展示资料，不覆盖管理员维护值或对接配置。
UPDATE tb_social_platform
SET f_official_site = COALESCE(NULLIF(BTRIM(f_official_site), ''), 'https://mp.weixin.qq.com/'),
    f_documentation_url = COALESCE(NULLIF(BTRIM(f_documentation_url), ''), 'https://developers.weixin.qq.com/doc/offiaccount/Getting_Started/Overview.html'),
    f_service_region = COALESCE(NULLIF(BTRIM(f_service_region), ''), '中国大陆'),
    f_description = COALESCE(NULLIF(BTRIM(f_description), ''), '微信公众号面向订阅用户发布图文和图片。账号管理员从开发者控制台获取 AppID、AppSecret，填写后检查连接。'),
    f_version = f_version + 1,
    f_update_time = CURRENT_TIMESTAMP
WHERE f_platform_key = 'wechat_mp' AND f_deleted = 0
  AND (NULLIF(BTRIM(f_official_site), '') IS NULL
    OR NULLIF(BTRIM(f_documentation_url), '') IS NULL
    OR NULLIF(BTRIM(f_service_region), '') IS NULL
    OR NULLIF(BTRIM(f_description), '') IS NULL);


-- 创作初始值：只补已声明形式的空字段，已有自定义值优先，画布整组保留。
WITH initial_defaults AS (
    SELECT $content_defaults${
      "article": {"targetWords": 800},
      "image": {"canvas": {"mode": "ratio", "ratioWidth": 16, "ratioHeight": 9}, "imageCount": 3},
      "video": {"canvas": {"mode": "ratio", "ratioWidth": 16, "ratioHeight": 9}, "durationSeconds": 60, "resolution": "1080p", "frameRate": 30, "subtitles": true},
      "audio": {"durationSeconds": 60, "language": "zh-CN", "voice": "自然清晰", "pace": 1}
    }$content_defaults$::jsonb AS value
), filled AS (
    SELECT p.f_id, p.f_content_defaults_json::jsonb || jsonb_object_agg(d.key,
        d.value || jsonb_strip_nulls(COALESCE(NULLIF(p.f_content_defaults_json::jsonb -> d.key, 'null'::jsonb), '{}'::jsonb))) AS value
    FROM tb_social_platform p CROSS JOIN initial_defaults i
    CROSS JOIN LATERAL jsonb_each(i.value) d
    WHERE p.f_deleted = 0 AND p.f_content_types_json::jsonb ? d.key
    GROUP BY p.f_id, p.f_content_defaults_json
)
UPDATE tb_social_platform p
SET f_content_defaults_json = filled.value::text,
    f_version = p.f_version + 1, f_update_time = CURRENT_TIMESTAMP
FROM filled WHERE p.f_id = filled.f_id AND p.f_content_defaults_json::jsonb IS DISTINCT FROM filled.value;

-- 只更新旧种子的展示名称/说明，保留参数、绑定、协议及账号采用的技术版本。
WITH method_labels(old_name, name, description) AS (
    VALUES
      ('OAuth 对接参数（待接入）', '前往平台授权', '登录平台并确认授权，由连接器获取账号信息。'),
      ('扫码连接（待接入）', '扫码登录', '使用平台 App 扫码，并在手机上确认登录。'),
      ('本地登录连接（待接入）', '浏览器登录', '在平台登录窗口中登录自己的账号。')
), updated AS (
    SELECT p.f_id, jsonb_set(p.f_connection_config_json::jsonb, '{methods}',
      jsonb_agg(CASE WHEN l.old_name IS NULL THEN m.value ELSE
        m.value || jsonb_build_object('displayName', l.name,
          'description', CASE WHEN m.value->>'description' IN (
            '仅保存已有账号标识和已获令牌；尚未接入授权跳转、续期或连接检测，保存不等于完成授权。',
            '仅记录已有平台账号标识；尚未提供二维码签发、扫码授权或账号核实，不会生成二维码。',
            '仅记录已有平台账号标识；创作者会话由未来受控本地执行器管理，当前不读取 Cookie、不登录或投稿。'
          ) THEN l.description ELSE m.value->>'description' END)
        END ORDER BY m.ordinality)) AS value
    FROM tb_social_platform p
    CROSS JOIN LATERAL jsonb_array_elements(p.f_connection_config_json::jsonb->'methods') WITH ORDINALITY m
    LEFT JOIN method_labels l ON m.value->>'displayName' = l.old_name
    WHERE p.f_deleted = 0
    GROUP BY p.f_id, p.f_connection_config_json
    HAVING bool_or(l.old_name IS NOT NULL)
)
UPDATE tb_social_platform p SET f_connection_config_json = updated.value::text,
    f_version = p.f_version + 1, f_update_time = CURRENT_TIMESTAMP
FROM updated WHERE p.f_id = updated.f_id;

-- 旧账号参数种子校正：授权或登录自动取得身份/令牌，不让普通用户手填。
-- 只匹配原始字段完整结构和无技术绑定的内置方法；自定义字段/协议/绑定、账号快照与密文不变。
WITH legacy_fields AS (
    SELECT '[{"key":"externalAccountId","label":"已有平台账号 ID","inputType":"text","required":false,"secret":false,"maxLength":255,"options":[]}]'::jsonb AS identity_fields,
           '[{"key":"accessToken","label":"已有 Access Token","inputType":"password","required":false,"secret":true,"maxLength":4096,"options":[]},
             {"key":"refreshToken","label":"已有 Refresh Token（可选）","inputType":"password","required":false,"secret":true,"maxLength":4096,"options":[]}]'::jsonb AS token_fields
), legacy_methods AS (
    SELECT jsonb_build_object('key', 'oauth', 'type', 'oauth', 'fields', identity_fields || token_fields) AS value FROM legacy_fields
    UNION ALL
    SELECT jsonb_build_object('key', 'qrcode', 'type', 'qrcode', 'fields', identity_fields) FROM legacy_fields
    UNION ALL
    SELECT jsonb_build_object('key', 'localSession', 'type', 'localSession', 'fields', identity_fields) FROM legacy_fields
), updated AS (
    SELECT p.f_id, jsonb_set(p.f_connection_config_json::jsonb, '{methods}',
        jsonb_agg(CASE WHEN l.value IS NOT NULL THEN jsonb_set(m.value, '{fields}', '[]'::jsonb)
            ELSE m.value END ORDER BY m.ordinality)) AS value
    FROM tb_social_platform p
    CROSS JOIN LATERAL jsonb_array_elements(p.f_connection_config_json::jsonb->'methods') WITH ORDINALITY m
    LEFT JOIN legacy_methods l ON m.value - ARRAY['displayName', 'description', 'guide'] = l.value
    WHERE p.f_deleted = 0 AND p.f_connection_config_json::jsonb->>'schemaVersion' = '1'
      AND p.f_platform_key IN ('douyin', 'xiaohongshu', 'kuaishou', 'bilibili', 'wechat_channels',
        'tiktok', 'youtube', 'facebook', 'instagram', 'threads', 'x', 'pinterest', 'linkedin')
    GROUP BY p.f_id, p.f_connection_config_json
    HAVING bool_or(l.value IS NOT NULL)
)
UPDATE tb_social_platform p
SET f_connection_config_json = updated.value::text,
    f_connection_config_version = p.f_connection_config_version + 1,
    f_version = p.f_version + 1, f_update_time = CURRENT_TIMESTAMP
FROM updated WHERE p.f_id = updated.f_id;

-- 场景及应用配置原位放入平台行；重复种子只追加缺失成员，不替换已有治理配置。
WITH scene_seed(member) AS (
    VALUES
        (jsonb_build_object('id', 1101000000002011::bigint, 'platformKey', 'wechat_mp',
            'sceneKey', 'wechat_mp.article.draft', 'name', '公众号文章草稿', 'contentType', 'article',
            'presentationSubtype', 'richArticle', 'deliveryMode', 'serverApi', 'deliveryAction', 'saveDraft',
            'currentRuleBundleId', NULL, 'canaryRuleBundleId', NULL, 'nextVersionNo', 1,
            'disabled', true, 'emergencyDisabled', false, 'version', 0, 'deleted', 0,
            'refreshTime', 0, 'createUserId', 0, 'updateUserId', 0,
            'createTime', CURRENT_TIMESTAMP::timestamp, 'updateTime', CURRENT_TIMESTAMP::timestamp)),
        (jsonb_build_object('id', 1101000000002012::bigint, 'platformKey', 'wechat_mp',
            'sceneKey', 'wechat_mp.newspic.draft', 'name', '公众号贴图草稿', 'contentType', 'image',
            'presentationSubtype', 'imageGallery', 'deliveryMode', 'serverApi', 'deliveryAction', 'saveDraft',
            'currentRuleBundleId', NULL, 'canaryRuleBundleId', NULL, 'nextVersionNo', 1,
            'disabled', true, 'emergencyDisabled', false, 'version', 0, 'deleted', 0,
            'refreshTime', 0, 'createUserId', 0, 'updateUserId', 0,
            'createTime', CURRENT_TIMESTAMP::timestamp, 'updateTime', CURRENT_TIMESTAMP::timestamp))
)
UPDATE tb_social_platform p
SET f_publish_config_json = jsonb_set(p.f_publish_config_json::jsonb, '{scenes}',
    COALESCE(p.f_publish_config_json::jsonb -> 'scenes', '[]'::jsonb) || COALESCE((
        SELECT jsonb_agg(seed.member ORDER BY seed.member ->> 'sceneKey') FROM scene_seed seed
        WHERE NOT EXISTS (SELECT 1 FROM jsonb_array_elements(COALESCE(p.f_publish_config_json::jsonb -> 'scenes', '[]'::jsonb)) existing
            WHERE existing ->> 'sceneKey' = seed.member ->> 'sceneKey')
    ), '[]'::jsonb))::text
WHERE p.f_platform_key = 'wechat_mp';

-- 示例应用仅含受控引用，保持停用；不因此取得平台授权。
UPDATE tb_social_platform p
SET f_publish_config_json = jsonb_set(p.f_publish_config_json::jsonb, '{applications}',
    COALESCE(p.f_publish_config_json::jsonb -> 'applications', '[]'::jsonb) || jsonb_build_object(
        'id', 1101000000002051::bigint, 'platformKey', 'wechat_mp', 'applicationKey', 'wechat_mp_default',
        'applicationName', '微信公众号默认接入应用', 'credentialRef', 'env:WECHAT_MP_DEMO_CREDENTIAL',
        'authType', 'appCredential', 'scopesJson', '[]', 'callbackPolicy', NULL, 'tokenRefreshPolicy', NULL,
        'revokePolicy', NULL, 'externalIdentityMappingJson', '{"externalAccountId":"externalAccountId"}',
        'appVersion', NULL, 'status', 'disabled',
        'disabledReason', '示例应用仅用于结构验证，未完成真实平台应用审核与授权',
        'createUserId', 1101000000000001::bigint, 'updateUserId', 1101000000000001::bigint,
        'refreshTime', 0, 'version', 0, 'deleted', 0,
        'createTime', CURRENT_TIMESTAMP::timestamp, 'updateTime', CURRENT_TIMESTAMP::timestamp))::text
WHERE p.f_platform_key = 'wechat_mp' AND NOT EXISTS (
    SELECT 1 FROM jsonb_array_elements(COALESCE(p.f_publish_config_json::jsonb -> 'applications', '[]'::jsonb)) member
    WHERE member ->> 'applicationKey' = 'wechat_mp_default'
);

-- 默认资源只描述两个已存在微信场景的交付边界，不激活场景规则。
INSERT INTO tb_platform_media_policy (
    f_id, f_scene_key, f_rule_bundle_id, f_role, f_mime_types_json,
    f_container_types_json, f_codecs_json, f_min_count, f_max_count,
    f_acquisition_mode, f_processing_policy_json, f_rights_policy_json,
    f_status, f_create_user_id, f_update_user_id
)
SELECT
    seed.id, seed.scene_key, NULL, seed.role, seed.mime_types::jsonb,
    '[]'::jsonb, '[]'::jsonb, seed.min_count, seed.max_count,
    'platformUpload', '{}'::jsonb, '{}'::jsonb, 'active',
    1101000000000001, 1101000000000001
FROM (
    VALUES
        (1101000000002301::bigint, 'wechat_mp.article.draft', 'cover', '["image/jpeg","image/png"]', 0, 1),
        (1101000000002302::bigint, 'wechat_mp.article.draft', 'inlineImages', '["image/jpeg","image/png"]', 0, 20),
        (1101000000002303::bigint, 'wechat_mp.newspic.draft', 'images', '["image/jpeg","image/png"]', 1, 20)
) AS seed(id, scene_key, role, mime_types, min_count, max_count)
WHERE NOT EXISTS (
    SELECT 1 FROM tb_platform_media_policy existing
    WHERE existing.f_scene_key = seed.scene_key
      AND existing.f_rule_bundle_id IS NULL
      AND existing.f_role = seed.role
);

INSERT INTO tb_platform_style_template (
    f_id, f_platform_key, f_scene_key, f_content_type, f_template_key,
    f_template_version, f_schema_json, f_preview_json, f_adapter_key,
    f_min_adapter_version, f_max_adapter_version, f_status,
    f_create_user_id, f_update_user_id
)
SELECT
    seed.id, 'wechat_mp', seed.scene_key, seed.content_type, 'professional-clean',
    1, seed.schema_json::jsonb, seed.preview_json::jsonb, 'wechat_mp_draft_adapter',
    1, 1, 'draft', 1101000000000001, 1101000000000001
FROM (
    VALUES
        (1101000000002351::bigint, 'wechat_mp.article.draft', 'article',
         '{"allowedBlocks":["heading","paragraph","quote","list","image","link"],"externalScripts":false}',
         '{"notes":["微信公众号文章样式预览，不代表平台最终渲染"]}'),
        (1101000000002352::bigint, 'wechat_mp.newspic.draft', 'image',
         '{"allowedBlocks":["title","caption","image"],"externalScripts":false}',
         '{"notes":["微信公众号图集样式预览，不代表平台最终渲染"]}')
) AS seed(id, scene_key, content_type, schema_json, preview_json)
WHERE NOT EXISTS (
    SELECT 1 FROM tb_platform_style_template existing
    WHERE existing.f_scene_key = seed.scene_key
      AND existing.f_template_key = 'professional-clean'
      AND existing.f_template_version = 1
);

INSERT INTO tb_platform_account (
    f_id, f_workspace_id, f_platform_key, f_account_name, f_display_name,
    f_external_account_id, f_author_name, f_auth_status, f_credential_ref,
    f_active, f_status, f_meta_json, f_create_user_id, f_update_user_id
)
SELECT
    1101000000002101,
    1101000000000101,
    'wechat_mp',
    '演示公众号',
    'Pip Studio 演示号',
    'demo-wechat-account',
    'Pip Studio',
    'unconfigured',
    'env:WECHAT_MP_DEMO_CREDENTIAL',
    true,
    'active',
    '{"seed":"module-baseline","platformLabel":"微信公众号","draftSupported":true}',
    1101000000000001,
    1101000000000001
WHERE NOT EXISTS (SELECT 1 FROM tb_platform_account WHERE f_id = 1101000000002101);


-- 演示逻辑凭据保留原ID及不可用占位，不保存或生成真实Token。
UPDATE tb_platform_account SET f_credential_cipher_json = jsonb_build_object('schemaVersion',1,'slots',
    jsonb_build_object('env:WECHAT_MP_DEMO_CREDENTIAL',jsonb_build_object(
        'id',1101000000002151,'workspaceId',1101000000000101,'platformAccountId',NULL,
        'credentialRef','env:WECHAT_MP_DEMO_CREDENTIAL','credentialType','wechat_mp_secret',
        'credentialName','演示公众号凭据引用','secretValue','placeholder_ref_only',
        'cipherFormat','legacy_plaintext','keyId',NULL,'lastMaintenanceCommandId',NULL,
        'status','inactive','metaJson','{"seed":"module-baseline","secret":"placeholder_ref_only"}',
        'version',0,'deleted',0,'refreshTime',0,'createUserId',1101000000000001,
        'updateUserId',1101000000000001,'createTime',CURRENT_TIMESTAMP,'updateTime',CURRENT_TIMESTAMP)))::text
WHERE f_id=1101000000002101 AND f_workspace_id=1101000000000101 AND f_credential_cipher_json IS NULL;

UPDATE tb_platform_account SET
    f_profile_id=1101000000002201, f_profile_storage_version=0, f_profile_version=1,
    f_profile_schema_version=1, f_profile_source='legacy',
    f_ip_positioning='把复杂 AI 工具拆成普通人可执行的效率方法', f_domain='AI 工具与个人效率',
    f_content_columns_json='["AI 工具测评","Agent 工作流","自媒体效率","个人知识管理"]',
    f_target_audience='想用 AI 提升表达、工作流和内容产出的普通用户', f_persona='industry-observer',
    f_writing_style='克制、结构化、少夸张，多给操作步骤', f_visual_style='苹果级中性工作台、黑白灰、少量系统蓝',
    f_constraint_json='{"avoid":["过度营销","空泛口号","未经验证的收益承诺"]}',
    f_profile_meta_json='{"tone":"clear and pragmatic","defaultTheme":"professional-clean"}',
    f_profile_create_user_id=1101000000000001, f_profile_update_user_id=1101000000000001,
    f_profile_create_time=CURRENT_TIMESTAMP, f_profile_update_time=CURRENT_TIMESTAMP, f_profile_refresh_time=0
WHERE f_id=1101000000002101 AND f_workspace_id=1101000000000101 AND f_profile_id IS NULL;

UPDATE tb_platform_account SET f_publish_preference_version=0, f_publish_preference_json=jsonb_build_object(
    'id',1101000000002401,'workspaceId',1101000000000101,'platformAccountId',1101000000002101,
    'publishMode','wechat_draft','frequencyRule','weekly:3','autoPublishEnabled',false,'requireConfirmation',true,
    'riskRuleJson','{"highCostRequiresCommand":true,"draftSubmitRequiresJob":true}',
    'timeWindowJson','{"preferred":["09:00-11:00","20:00-22:00"]}','metaJson','{}',
    'version',0,'deleted',0,'refreshTime',0,'createUserId',1101000000000001,'updateUserId',1101000000000001,
    'createTime',CURRENT_TIMESTAMP,'updateTime',CURRENT_TIMESTAMP)::text
WHERE f_id=1101000000002101 AND f_workspace_id=1101000000000101 AND f_publish_preference_version IS NULL;


COMMIT;
