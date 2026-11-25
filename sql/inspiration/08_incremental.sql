-- Existing databases only. Do not rerun the destructive 01_schema.sql to add these fields.
BEGIN;
SET LOCAL lock_timeout = '5s';
ALTER TABLE tb_inspiration_user_follow
    ADD COLUMN IF NOT EXISTS f_custom_title varchar(255) NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS f_category varchar(1024) NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS f_is_private boolean NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS f_hide_from_timeline boolean NOT NULL DEFAULT false;
COMMENT ON COLUMN tb_inspiration_user_follow.f_custom_title IS '个人订阅别名，不修改共享渠道名称';
COMMENT ON COLUMN tb_inspiration_user_follow.f_category IS '个人订阅目录路径，OPML 层级以 / 分隔';
COMMENT ON COLUMN tb_inspiration_user_follow.f_is_private IS '个人订阅隐私偏好，关注关系始终按 Workspace 和用户隔离';
COMMENT ON COLUMN tb_inspiration_user_follow.f_hide_from_timeline IS '不在聚合订阅时间线展示，仍可直接阅读此渠道';
COMMIT;

-- 并发建立覆盖已删除关系的清理索引；必须在事务块外执行，不重建业务表。
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_tb_inspiration_industry_relation_retention
    ON tb_inspiration_industry_relation (f_target_type, f_target_id, f_match_type);
COMMENT ON INDEX idx_tb_inspiration_industry_relation_retention IS '保留清理按目标检查人工分类及删除自动关系，覆盖已逻辑删除记录';

-- 36氪资讯原域名返回验证页；仅迁移仍使用原始配置的系统频道。
UPDATE tb_inspiration_channel
SET f_source_url = 'https://www.36kr.com/feed',
    f_source_url_hash = '597b3e93ce00bf70ec4f0e8bfb923cad6897fb521552f6d2114f2836ec9a04e5',
    f_config_json = jsonb_set(f_config_json, '{feedUrl}', '"https://www.36kr.com/feed"'::jsonb),
    f_config_hash = '3a09b319304f3d4696fd96a411aab08ce919b041a669d86a12b53628c1d7847e',
    f_update_time = CURRENT_TIMESTAMP
WHERE f_channel_key = '36kr-rss' AND f_source_scope = 'system' AND f_deleted = 0
  AND f_source_url = 'https://36kr.com/feed'
  AND f_config_json = '{"feedUrl":"https://36kr.com/feed","sourceName":"36氪"}'::jsonb;

-- 2026-11-24 全网热榜：平台覆盖面 × 渠道衡量的关注行为。仅校准现有系统热榜。
BEGIN;
CREATE TEMP TABLE changed_heat_platform (id bigint PRIMARY KEY) ON COMMIT DROP;
CREATE TEMP TABLE changed_heat_channel (id bigint PRIMARY KEY) ON COMMIT DROP;
WITH changed AS (UPDATE tb_inspiration_platform t
SET f_heat_weight = v.weight, f_version = t.f_version + 1, f_update_time = CURRENT_TIMESTAMP
FROM (VALUES
    ('36kr', 0.97, 0.68),
    ('51cto', 0.92, 0.54),
    ('acfun', 0.95, 0.62),
    ('baidu', 1, 1),
    ('bilibili', 1, 0.91),
    ('cankaoxiaoxi', 0.95, 0.76),
    ('autohome', 0.92, 0.68),
    ('kugou', 0.95, 0.68),
    ('breakingnews-ie', 0.92, 0.62),
    ('capi24-com', 0.92, 0.62),
    ('cbc-ca', 0.92, 0.8),
    ('cnbc', 0.92, 0.76),
    ('esa-int', 0.92, 0.58),
    ('google', 1, 0.96),
    ('huffpost-com', 0.95, 0.76),
    ('indiatimes-com', 0.95, 0.8),
    ('irishcentral-com', 0.92, 0.5),
    ('irishexaminer-com', 0.92, 0.5),
    ('japantimes-co-jp', 0.92, 0.62),
    ('nation-com-pk', 0.95, 0.5),
    ('ndtv-news', 0.92, 0.76),
    ('nytimes', 0.95, 0.8),
    ('yahoo-com', 0.92, 0.8),
    ('zhihu', 1, 0.94),
    ('cea', 0.94, 0.65),
    ('chongbuluo', 0.92, 0.5),
    ('cls', 0.97, 0.72),
    ('coolapk', 0.98, 0.62),
    ('csdn', 0.92, 0.65),
    ('dgtle', 0.92, 0.54),
    ('dongchedi', 0.95, 0.68),
    ('dongqiudi', 0.95, 0.68),
    ('douban', 0.97, 0.72),
    ('douyin', 1, 1),
    ('fastbull', 0.95, 0.58),
    ('gameres', 0.95, 0.5),
    ('geekpark', 0.95, 0.62),
    ('gelonghui', 0.95, 0.65),
    ('github', 0.97, 0.68),
    ('guokr', 0.94, 0.62),
    ('hackernews', 0.92, 0.65),
    ('hellogithub', 0.97, 0.54),
    ('hostloc', 0.93, 0.54),
    ('hupu', 0.97, 0.72),
    ('huxiu', 0.92, 0.65),
    ('ifanr', 0.92, 0.62),
    ('ifeng', 0.97, 0.91),
    ('iqiyi', 0.95, 0.68),
    ('ithome', 0.95, 0.65),
    ('jianshu', 0.92, 0.5),
    ('jin10', 0.95, 0.65),
    ('juejin', 0.98, 0.62),
    ('kaopu', 0.95, 0.58),
    ('kuaishou', 1, 0.98),
    ('linuxdo', 0.98, 0.54),
    ('lol', 0.92, 0.5),
    ('miyoushe', 0.93, 0.5),
    ('mktnews', 0.95, 0.58),
    ('netease-music', 0.97, 0.68),
    ('netease-news', 0.97, 0.94),
    ('newsmth', 0.98, 0.58),
    ('nga', 0.98, 0.62),
    ('nmc', 0.94, 0.65),
    ('nowcoder', 0.98, 0.5),
    ('producthunt', 0.92, 0.54),
    ('qq-news', 0.97, 0.96),
    ('qqvideo', 0.97, 0.68),
    ('quark', 0.95, 0.86),
    ('wechat', 1, 0.96),
    ('apnews', 0.95, 0.86),
    ('bestofjs', 0.92, 0.54),
    ('chsi', 0.95, 0.58),
    ('cnblogs', 0.9, 0.54),
    ('dev.to', 0.92, 0.54),
    ('guangdiu', 0.95, 0.46),
    ('hk01', 0.98, 0.76),
    ('hotukdeals', 0.92, 0.5),
    ('infzm', 0.92, 0.8),
    ('joshwcomeau', 0.92, 0.46),
    ('makerworld', 0.92, 0.46),
    ('plurk', 0.92, 0.54),
    ('mydrivers', 0.98, 0.62),
    ('mittrchina', 0.92, 0.5),
    ('nltimes', 0.98, 0.5),
    ('daily', 0.98, 0.54),
    ('themoviedb', 0.92, 0.54),
    ('readhub', 0.98, 0.54),
    ('gitstar-ranking', 0.92, 0.46),
    ('1point3acres', 0.9, 0.5),
    ('aisixiang', 0.92, 0.5),
    ('iehou', 0.98, 0.46),
    ('qianzhan', 0.92, 0.5),
    ('stcn', 0.92, 0.65),
    ('woshipm', 0.92, 0.5),
    ('yxdzqb', 0.92, 0.46),
    ('tfc-taiwan', 0.92, 0.46),
    ('weread', 1, 0.58),
    ('pubmed', 0.95, 0.58),
    ('wabei', 0.92, 0.5),
    ('reuters', 0.92, 0.86),
    ('sina', 0.97, 0.94),
    ('sina-news', 0.97, 0.94),
    ('smzdm', 0.92, 0.58),
    ('sspai', 0.92, 0.58),
    ('steam', 0.97, 0.68),
    ('thepaper', 0.97, 0.91),
    ('tieba', 1, 0.86),
    ('toutiao', 1, 0.98),
    ('v2ex', 0.93, 0.58),
    ('wallstreetcn', 0.97, 0.72),
    ('weibo', 1, 1),
    ('xiaohongshu', 1, 0.91),
    ('xueqiu', 0.98, 0.68),
    ('qq-music', 0.95, 0.68)
) v(key, previous_weight, weight)
WHERE t.f_platform_key = v.key AND t.f_deleted = 0
  AND EXISTS (SELECT 1 FROM tb_inspiration_channel c WHERE c.f_platform_id=t.f_id AND c.f_hotlist_enabled AND c.f_deleted=0)
  AND t.f_heat_weight = v.previous_weight AND t.f_heat_weight <> v.weight RETURNING t.f_id)
INSERT INTO changed_heat_platform SELECT f_id FROM changed;
WITH changed AS (UPDATE tb_inspiration_channel t
SET f_heat_weight = v.weight, f_version = t.f_version + 1, f_update_time = CURRENT_TIMESTAMP
FROM (VALUES
    ('36kr-hot-ranking', 1, 0.82),
    ('36kr-quick', 1, 0.64),
    ('51cto-recommend', 0.82, 0.64),
    ('acfun-ranking', 1, 0.82),
    ('baidu-history-today', 1, 0.28),
    ('baidu-hot-search', 0.95, 1),
    ('bilibili-hot', 1, 0.9),
    ('bilibili-hot-search', 0.95, 0.96),
    ('bilibili-ranking', 1, 0.82),
    ('cankaoxiaoxi-latest', 0.65, 0.64),
    ('catalog-hot-autohome-article-ranking-4f994b05a67f', 1, 0.82),
    ('catalog-hot-autohome-video-ranking-466a1d3b40c6', 1, 0.82),
    ('catalog-hot-baidu-tv-ranking-a9564fa95294', 1, 0.52),
    ('catalog-hot-kugou-music-ranking-c65999f15c7e', 1, 0.52),
    ('catalog-rss-breakingnews-ie-url-feeds-breakingnews-ie-bntopstories-4b50f7031de0', 1, 0.79),
    ('catalog-rss-capi24-com-url-feeds-capi24-com-v1-search-articles-news24-topstor-f36157b9a930', 0.95, 0.79),
    ('catalog-rss-cbc-ca-url-cbc-ca-cmlink-rss-topstories-54f626401eda', 1, 0.79),
    ('catalog-rss-cnbc-url-cnbc-com-id-100003114-device-rss-rss-html-aa79d6bd3166', 1, 0.79),
    ('catalog-rss-cnbc-url-cnbc-com-id-100727362-device-rss-rss-html-0ee40f30a2d6', 1, 0.79),
    ('catalog-rss-esa-int-url-esa-int-rssfeed-our-activities-space-news-1cba085304ee', 1, 0.79),
    ('catalog-rss-google-url-news-google-com-rss-9123045fad10', 1, 0.79),
    ('catalog-rss-huffpost-com-url-huffpost-com-section-world-news-feed-a6e560be679f', 1, 0.79),
    ('catalog-rss-indiatimes-com-url-timesofindia-indiatimes-com-rssfeedstopstories-cms-e721aaa3e8e3', 1, 0.79),
    ('catalog-rss-irishcentral-com-url-feeds-feedburner-com-irishcentral-73a4fcdb0e6d', 1, 0.79),
    ('catalog-rss-irishexaminer-com-url-feeds-feedburner-com-ietopstories-482a2a5aabaf', 1, 0.79),
    ('catalog-rss-japantimes-co-jp-url-japantimes-co-jp-feed-topstories-e914bbd5d518', 0.65, 0.64),
    ('catalog-rss-nation-com-pk-url-nation-com-pk-rss-top-stories-c70fd256ddae', 1, 0.79),
    ('catalog-rss-ndtv-news-url-feeds-feedburner-com-ndtvnews-top-stories-afcb422e0e95', 1, 0.79),
    ('catalog-rss-nytimes-url-rss-nytimes-com-services-xml-rss-nyt-homepage-xml-442f3d9117e8', 1, 0.79),
    ('catalog-rss-yahoo-com-url-news-yahoo-com-rss-mostviewed-54db17b41aa7', 0.65, 0.64),
    ('catalog-rss-zhihu-url-plink-anyfeeder-com-zhihu-daily-b21111cdb53b', 1, 0.64),
    ('cea-earthquake-latest', 0.65, 0.7),
    ('chongbuluo-hot', 1, 0.82),
    ('cls-depth', 1, 0.66),
    ('cls-hot', 1, 0.88),
    ('cls-telegraph', 1, 0.64),
    ('coolapk-hot', 1, 0.82),
    ('csdn-hot', 1, 0.82),
    ('dgtle-hot', 1, 0.82),
    ('dongchedi-hot', 1, 0.82),
    ('dongqiudi-headline', 1, 0.82),
    ('douban-group-curated', 0.82, 0.72),
    ('douban-hot-movies', 1, 0.72),
    ('douban-movie-chart', 1, 0.61),
    ('douyin-hot', 1, 1),
    ('fastbull-express', 1, 0.64),
    ('fastbull-news', 1, 0.82),
    ('gameres-latest', 0.65, 0.64),
    ('geekpark-popular', 1, 0.82),
    ('gelonghui-events', 1, 0.82),
    ('github-trending', 1, 0.82),
    ('guokr-hot', 1, 0.82),
    ('hacker-news', 1, 0.82),
    ('hellogithub-ranking', 0.82, 0.64),
    ('hostloc-latest-fallback', 0.65, 0.64),
    ('hupu-hot-posts', 1, 0.82),
    ('huxiu-moment', 1, 0.82),
    ('ifanr-buzz', 1, 0.64),
    ('ifeng-hot', 1, 0.94),
    ('iqiyi-hot-ranklist', 1, 0.67),
    ('ithome-hot', 1, 0.82),
    ('ithome-xijiayi', 1, 0.45),
    ('jianshu-hot', 0.82, 0.64),
    ('jin10-flash', 1, 0.64),
    ('juejin-hot', 1, 0.82),
    ('juejin-weekly-trending', 1, 0.65),
    ('kaopu-news', 1, 0.82),
    ('kuaishou-hot', 1, 1),
    ('linuxdo-hot-feed', 1, 0.82),
    ('lol-update-notices', 1, 0.52),
    ('miyoushe-genshin', 1, 0.52),
    ('miyoushe-honkai3', 1, 0.52),
    ('miyoushe-starrail', 1, 0.52),
    ('mktnews-flash', 1, 0.64),
    ('netease-music-new-songs', 1, 0.55),
    ('netease-news-hot', 1, 0.97),
    ('newsmth-hot', 1, 0.82),
    ('nga-hot', 1, 0.82),
    ('nmc-weather-alerts', 1, 0.66),
    ('nowcoder-hot', 0.95, 0.82),
    ('nowcoder-hot-subjects', 1, 0.82),
    ('producthunt-hot-feed', 1, 0.82),
    ('qq-news-hot', 1, 0.98),
    ('qqvideo-hot-search', 0.95, 0.65),
    ('quark-hot', 1, 0.96),
    ('rsshub-24h-23b2f8f7eff5', 1, 0.76),
    ('rsshub-ap-top-news-ap-news-f98291ea8b0f', 1, 0.79),
    ('rsshub-bestofjs-bestofjs-rankings-monthly-84c8c2acbdc8', 1, 0.55),
    ('rsshub-b-f3e976a709a0', 1, 0.62),
    ('rsshub-chsi-chsi-hotnews-32fabe6ed663', 1, 0.82),
    ('rsshub-cnblogs-cnblogs-aggsite-topdiggs-410dac520dde', 0.82, 0.65),
    ('rsshub-dev.to-dev-to-guides-d2d7d2577a5c', 1, 0.82),
    ('rsshub-guangdiu-guangdiu-rank-4d1df81ae051', 1, 0.62),
    ('rsshub-hk01-hk01-hot-40c4d5dc419b', 1, 0.82),
    ('rsshub-hotukdeals-hotukdeals-hottest-80471ac1e6f3', 1, 0.62),
    ('rsshub-infzm-infzm-hot-c8fb44f3f7e4', 1, 0.82),
    ('rsshub-joshwcomeau-joshwcomeau-popular-64cceac48280', 1, 0.62),
    ('rsshub-makerworld-makerworld-trending-0e0f0e17f71b', 1, 0.62),
    ('rsshub-plurk-plurk-hotlinks-c955de3cef85', 1, 0.82),
    ('rsshub-rsshub-juejin-trending-all-weekly-5252c739ba7b', 1, 0.66),
    ('rsshub-top-108296-4121b2415636', 1, 0.49),
    ('rsshub-top-24-60fdc6fb6302', 1, 0.82),
    ('rsshub-top-dev-to-top-week-a56c2817425d', 1, 0.65),
    ('rsshub-top-hellogithub-9dffecee9457', 1, 0.82),
    ('rsshub-top-it-24-a1d52b476030', 1, 0.82),
    ('rsshub-top-it-7-613ad7fee570', 1, 0.65),
    ('rsshub-top-mit-d0a72e5203af', 1, 0.65),
    ('rsshub-top-nl-times-top-stories-e732c6b6c5f4', 1, 0.79),
    ('rsshub-top-popular-posts-on-daily-dev-74debf26878b', 1, 0.82),
    ('rsshub-top-popular-tv-shows-tmdb-4768e216a463', 1, 0.62),
    ('rsshub-top-readhub-ai-d594c230caa3', 1, 0.82),
    ('rsshub-top-repositories-ranking-gitstar-ranking-509f873c4411', 1, 0.62),
    ('rsshub-top-rsshub-1point3acres-thread-hot-904886ab72ab', 1, 0.82),
    ('rsshub-top-rsshub-aisixiang-ranking-1-30-e9af82baf703', 1, 0.55),
    ('rsshub-top-rsshub-aisixiang-ranking-1-7-195cf3bb83e7', 1, 0.65),
    ('rsshub-top-rsshub-coolapk-hot-e54b790b3635', 1, 0.82),
    ('rsshub-top-rsshub-coolapk-hot-scb-weekly-c066c9c30c60', 1, 0.65),
    ('rsshub-top-rsshub-douban-book-rank-fe868b5c0c24', 1, 0.57),
    ('rsshub-top-rsshub-douban-book-rank-fiction-20a331be864f', 1, 0.5),
    ('rsshub-top-rsshub-douban-movie-weekly-043605f67657', 1, 0.65),
    ('rsshub-top-rsshub-douban-movie-weekly-tv-chinese-best-weekly-6288d76cc95f', 1, 0.65),
    ('rsshub-top-rsshub-gelonghui-hot-article-176c27479f1d', 1, 0.82),
    ('rsshub-top-rsshub-iehou-weekhot-8e015afa54f3', 1, 0.65),
    ('rsshub-top-rsshub-juejin-trending-frontend-weekly-0933020f196b', 1, 0.56),
    ('rsshub-top-rsshub-qianzhan-analyst-rank-b2962b39309f', 1, 0.55),
    ('rsshub-top-rsshub-qianzhan-analyst-rank-week-b699054a3e67', 1, 0.65),
    ('rsshub-top-rsshub-stcn-article-rank-yw-31f19880f49e', 1, 0.82),
    ('rsshub-top-rsshub-woshipm-popular-weekly-3b190c1ed910', 1, 0.65),
    ('rsshub-top-rsshub-yxdzqb-popular-cn-b51266b58066', 1, 0.52),
    ('rsshub-top-steam-fca673b7b74d', 1, 0.52),
    ('rsshub-top-top10-444caaa16842', 1, 0.5),
    ('rsshub-top-top50-328e3ff1f972', 0.95, 0.6),
    ('rsshub-top-top50-878b5fee985e', 1, 0.46),
    ('rsshub-top-trending-news-what-s-new-around-the-world-ap-news-5fc252700aa2', 1, 0.79),
    ('rsshub-top-trending-page-pubmed-307de82c6f6c', 1, 0.82),
    ('rsshub-wabei-wabei-hot-recommend-0078597e326d', 0.82, 0.64),
    ('rsshub-world-news-latest-top-stories-reuters-ec781adf64ec', 0.65, 0.64),
    ('sina-hot', 1, 0.94),
    ('sina-news-ranking', 1, 0.92),
    ('smzdm-hot', 1, 0.62),
    ('sspai-hot', 1, 0.82),
    ('steam-player-stats', 1, 0.65),
    ('thepaper-hot', 1, 0.97),
    ('tieba-hot', 1, 0.94),
    ('toutiao-hot', 1, 1),
    ('v2ex-hot-topics', 1, 0.82),
    ('v2ex-share', 1, 0.6),
    ('wallstreetcn-hot', 1, 0.88),
    ('wallstreetcn-news', 0.65, 0.64),
    ('wallstreetcn-quick', 1, 0.64),
    ('weibo-hot', 0.95, 1),
    ('weibo-news', 1, 0.87),
    ('weread-rising', 1, 0.55),
    ('woshipm-hot', 1, 0.82),
    ('xiaohongshu-hot', 1, 0.96),
    ('xueqiu-hot-posts', 1, 0.82),
    ('zhihu-hot', 1, 0.98),
    ('qq-music-popularity-index', 1, 0.64),
    ('autohome-hot-ranking', 1, 0.82)
) v(key, previous_weight, weight)
WHERE t.f_channel_key = v.key AND t.f_deleted = 0
  AND t.f_source_scope = 'system' AND t.f_hotlist_enabled
  AND t.f_heat_weight = v.previous_weight AND t.f_heat_weight <> v.weight RETURNING t.f_id)
INSERT INTO changed_heat_channel SELECT f_id FROM changed;
INSERT INTO changed_heat_channel
SELECT c.f_id FROM tb_inspiration_channel c JOIN changed_heat_platform p ON p.id = c.f_platform_id
WHERE c.f_hotlist_enabled AND c.f_deleted = 0 ON CONFLICT DO NOTHING;

UPDATE tb_hotspot_item h
SET f_refresh_time = 1, f_version = h.f_version + 1, f_update_time = CURRENT_TIMESTAMP
WHERE h.f_deleted = 0 AND h.f_refresh_time = 0 AND h.f_display_status IN ('active', 'suppressed')
  AND h.f_last_seen_time >= (CURRENT_TIMESTAMP AT TIME ZONE 'UTC') - INTERVAL '7 days'
  AND EXISTS (
      SELECT 1 FROM jsonb_array_elements_text(h.f_source_channel_item_ids_json) source(id)
      JOIN tb_inspiration_channel_item i ON i.f_id = source.id::bigint AND i.f_deleted = 0
      JOIN changed_heat_channel c ON c.id = i.f_channel_id
  );
COMMIT;

-- 历史日历保留渠道榜与采集记录，仅退出全网计分。
UPDATE tb_inspiration_channel
SET f_meta_json = COALESCE(f_meta_json, '{}'::jsonb) || '{"globalHeatEligible":false}'::jsonb,
    f_version = f_version + 1, f_update_time = CURRENT_TIMESTAMP
WHERE f_channel_key = 'baidu-history-today' AND f_source_scope = 'system' AND f_deleted = 0
  AND NOT jsonb_exists(COALESCE(f_meta_json, '{}'::jsonb), 'globalHeatEligible');

-- 将旧公式的活跃数据交给现有增量任务分批回填，已升级的记录不重复标脏。
UPDATE tb_hotspot_item
SET f_refresh_time = 1, f_version = f_version + 1, f_update_time = CURRENT_TIMESTAMP
WHERE f_display_status IN ('active', 'suppressed') AND f_deleted = 0 AND f_refresh_time = 0
  AND f_last_seen_time >= (CURRENT_TIMESTAMP AT TIME ZONE 'UTC') - INTERVAL '7 days'
  AND jsonb_exists(f_merge_evidence_json, 'heatVersion');
