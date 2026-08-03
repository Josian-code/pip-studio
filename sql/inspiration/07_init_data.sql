-- Pip Studio inspiration initialization data.
-- Module: 灵感、公共热榜和 RSS 订阅
-- Boundary: all initialization data except platform and channel catalog rows.
-- Execution: full rebuild order is 01_schema.sql -> 02_platform.sql -> 03_platform_logo.sql
-- -> 04_channel_hotlist.sql -> 05_channel_subscription.sql -> 06_channel_template.sql -> 07_init_data.sql.

BEGIN;

CREATE TEMP TABLE tmp_inspiration_industry_seed (
    f_id bigint,
    f_industry_key varchar(64),
    f_industry_name varchar(128),
    f_sort_weight integer
) ON COMMIT DROP;

INSERT INTO tmp_inspiration_industry_seed VALUES
    (1101000000003401::bigint, 'ai', 'AI', 10),
    (1101000000003402::bigint, 'tech', '科技', 20),
    (1101000000003403::bigint, 'finance', '财经', 30),
    (1101000000003404::bigint, 'auto', '汽车', 40),
    (1101000000003405::bigint, 'real_estate', '房产', 50),
    (1101000000003406::bigint, 'education', '教育', 60),
    (1101000000003407::bigint, 'health', '健康', 70),
    (1101000000003408::bigint, 'entertainment', '娱乐', 80),
    (1101000000003409::bigint, 'game', '游戏', 90),
    (1101000000003410::bigint, 'sports', '体育', 100),
    (1101000000003411::bigint, 'consumer', '消费', 110),
    (1101000000003412::bigint, 'ecommerce', '电商', 120),
    (1101000000003413::bigint, 'local_life', '本地生活', 130),
    (1101000000003414::bigint, 'travel', '旅游', 140),
    (1101000000003415::bigint, 'food', '美食', 150),
    (1101000000003416::bigint, 'parenting', '育儿', 160),
    (1101000000003417::bigint, 'home', '家居', 170),
    (1101000000003418::bigint, 'career', '职场', 180),
    (1101000000003419::bigint, 'policy', '政策', 190),
    (1101000000003420::bigint, 'society', '社会', 200),
    (1101000000003421::bigint, 'international', '国际', 210),
    (1101000000003422::bigint, 'lifestyle', '生活', 220),
    (1101000000003423::bigint, 'creator', '内容创作', 230),
    (1101000000003424::bigint, 'overseas', '出海', 240),
    (1101000000003425::bigint, 'cross_border', '跨境电商', 250),
    (1101000000003426::bigint, 'agriculture', '三农', 260),
    (1101000000003427::bigint, 'anime', '动漫', 270),
    (1101000000003428::bigint, 'culture', '文化', 280),
    (1101000000003429::bigint, 'fashion', '时尚', 290),
    (1101000000003430::bigint, 'science', '科学', 300),
    (1101000000003431::bigint, 'digital', '数码', 310),
    (1101000000003432::bigint, 'movie', '电影', 320),
    (1101000000003433::bigint, 'media', '传媒', 330),
    (1101000000003434::bigint, 'military', '军事', 340),
    (1101000000003435::bigint, 'history', '历史', 350),
    (1101000000003436::bigint, 'emotion', '情感', 360),
    (1101000000003437::bigint, 'funny', '搞笑', 370),
    (1101000000003438::bigint, 'story', '故事', 380),
    (1101000000003439::bigint, 'pet', '宠物', 390),
    (1101000000003440::bigint, 'rumor', '辟谣', 400),
    (1101000000003441::bigint, 'other', '其他', 410);

INSERT INTO tb_inspiration_industry (
    f_id,
    f_industry_key,
    f_industry_name,
    f_path_key,
    f_sort_weight,
    f_lifecycle_status,
    f_visible
)
SELECT
    f_id,
    f_industry_key,
    f_industry_name,
    f_industry_key,
    f_sort_weight,
    'active',
    true
FROM tmp_inspiration_industry_seed
ON CONFLICT DO NOTHING;

WITH inspiration_config_profile_seed(
    f_id,
    f_config_type,
    f_config_version,
    f_title,
    f_summary,
    f_config_json
) AS (
    VALUES
        (
            1101000000003601::bigint, 'heat', 'heat-v8', '热度算法',
            'Heat V8 使用唯一热度分：渠道内严格保持原榜单顺序，在榜不衰减；全网榜仅奖励不同平台共振、渠道内指标百分位和排名上升动量。',
            '{"version":"heat-v8","output":{"field":"heatScore","sourceRange":[0,80],"globalRange":[0,100]},"source":{"rankComponent":"R=0.70*exp(-0.08*(rank-1))+0.30*(N-rank)/(N-1)","formula":"sourceScore=80*R*platformWeight*channelWeight*credibility*freshness","missingRank":"returned_position","strictSourceOrder":true},"weights":{"platformField":"f_heat_weight","channelField":"f_heat_weight","combinedMin":0.25,"combinedMax":1.0},"credibility":{"field":"f_meta_json.heatCredibility","scope":"channel_or_batch_constant","itemMetricsDoNotReorderSource":true},"freshness":{"onBoardFactor":1.0,"decayStartsAfter":"authoritative_off_board","timeAnchor":"lastSeenTime","collectionFailureIsNotOffBoard":true,"graceRefreshMultiple":2,"graceMinSeconds":600,"graceMaxSeconds":86400,"halfLifeRefreshMultiple":6,"halfLifeMinSeconds":1800,"halfLifeMaxSeconds":172800},"aggregation":{"platformAggregation":"best_channel_per_distinct_platform","samePlatformMultipleChannelsBonus":false,"resonance":"X=(1-exp(-0.7*(platformCount-1)))*mergeConfidence*timeAlignment","metricPercentile":"recent_distribution_within_channel","momentum":"positive_source_rank_change","formula":"globalScore=clamp(A+15*X+3*metricPercentile+2*momentum,0,100)"},"history":{"observationField":"f_heat_score","singleScoreFamily":true}}'::jsonb
        ),
        (
            1101000000003602::bigint, 'dedup', 'dedup-v1', '聚合去重',
            '底层渠道事实保持幂等，只有公共热榜进入跨渠道归一化。',
            '{"channelItemProtected":true,"titleNormalize":true,"urlCanonical":true,"similarityThreshold":0.86,"mergeWindowHours":24}'::jsonb
        ),
        (
            1101000000003603::bigint, 'industry', 'industry-v1', '行业分类',
            '行业分类以人工修正优先，避免单关键词误判。',
            '{"manualOverrideFirst":true,"defaultIndustryAsWeakEvidence":true}'::jsonb
        ),
        (
            1101000000003608::bigint, 'collection', 'collection-v3', '采集节奏',
            '扫描到期渠道后并发分发，每个渠道独立超时、退避和故障隔离。',
            '{"scanIntervalSeconds":15,"defaultRefreshIntervalSeconds":1800,"channelTopNDefault":30,"channelTopNMax":50,"userRefreshTriggersCollection":false,"adminBatchGovernance":{"maxTargets":500,"previewTtlSeconds":600,"chunkSize":50,"maxConcurrency":4,"objectTimeoutSeconds":30,"jobTimeoutSeconds":3600,"maxRetries":2}}'::jsonb
        ),
        (
            1101000000003605::bigint, 'retention', 'retention-v2', '数据保留',
            '热榜、RSS 内容、采集记录和 observation 统一保留七天。',
            '{"channelItemDays":7,"publicHotspotDays":7,"collectRecordDays":7,"rawObservationDays":7}'::jsonb
        ),
        (
            1101000000003606::bigint, 'quality', 'quality-v1', '质量规则',
            '跟踪发布时间、热度证据、空结果和失败率，并触发人工介入。',
            '{"publishedAtRequired":true,"heatEvidenceRequiredForHotlist":true,"emptyResultAlertThreshold":3,"manualRequiredFailureThreshold":5}'::jsonb
        ),
        (
            1101000000003607::bigint, 'subscription', 'subscription-v3', '订阅规则',
            '原生 Feed 和受控 Workspace 网页转 RSS 只在存在有效关注时采集，单个新增立即抓取，OPML 导入分批激活。',
            '{"collectOnActiveFollowOnly":true,"firstFollowImmediate":true,"opmlBatchActivation":true,"stopAfterLastUnfollow":true,"unreadCacheSeconds":300,"publicFeedSharedGlobally":true,"workspaceHtmlToRssEnabled":true,"htmlToRssRequiresWorkspaceScope":true,"allowedInspirationTypes":["article","social","image","video","audio"]}'::jsonb
        )
)
INSERT INTO tb_inspiration_config_profile (
    f_id,
    f_config_type,
    f_scope_type,
    f_scope_key,
    f_config_version,
    f_schema_version,
    f_config_hash,
    f_status,
    f_title,
    f_summary,
    f_config_json,
    f_impact_preview_json,
    f_change_reason,
    f_published_time
)
SELECT
    seed.f_id,
    seed.f_config_type,
    'global',
    'global',
    seed.f_config_version,
    'inspiration-profile-v1',
    encode(sha256(convert_to(seed.f_config_json::text, 'UTF8')), 'hex'),
    'published',
    seed.f_title,
    seed.f_summary,
    seed.f_config_json,
    '{}'::jsonb,
    'system_default',
    CURRENT_TIMESTAMP
FROM inspiration_config_profile_seed seed
ON CONFLICT DO NOTHING;

-- 仅升级尚未被管理员维护过的旧系统默认采集策略。旧版本先归档，再发布一个新版本，
-- 避免 ON CONFLICT DO NOTHING 让已存在的 collection-v2 永久缺失后台批量治理参数。
DO $$
DECLARE
    legacy_profile_id bigint;
    batch_collection_config jsonb :=
        '{"scanIntervalSeconds":15,"defaultRefreshIntervalSeconds":1800,"channelTopNDefault":30,"channelTopNMax":50,"userRefreshTriggersCollection":false,"adminBatchGovernance":{"maxTargets":500,"previewTtlSeconds":600,"chunkSize":50,"maxConcurrency":4,"objectTimeoutSeconds":30,"jobTimeoutSeconds":3600,"maxRetries":2}}'::jsonb;
BEGIN
    SELECT f_id
    INTO legacy_profile_id
    FROM tb_inspiration_config_profile
    WHERE f_config_type = 'collection'
      AND f_scope_type = 'global'
      AND f_scope_key = 'global'
      AND f_status = 'published'
      AND f_deleted = 0
      AND f_change_reason = 'system_default'
      AND NOT (f_config_json ? 'adminBatchGovernance')
    ORDER BY f_published_time DESC NULLS LAST, f_id DESC
    LIMIT 1
    FOR UPDATE;

    IF legacy_profile_id IS NOT NULL THEN
        UPDATE tb_inspiration_config_profile
        SET f_status = 'archived',
            f_archived_time = CURRENT_TIMESTAMP,
            f_update_time = CURRENT_TIMESTAMP,
            f_version = f_version + 1
        WHERE f_id = legacy_profile_id;

        INSERT INTO tb_inspiration_config_profile (
            f_id,
            f_config_type,
            f_scope_type,
            f_scope_key,
            f_config_version,
            f_schema_version,
            f_config_hash,
            f_status,
            f_title,
            f_summary,
            f_config_json,
            f_impact_preview_json,
            f_previous_config_id,
            f_change_reason,
            f_published_time
        ) VALUES (
            1101000000003608::bigint,
            'collection',
            'global',
            'global',
            'collection-v3',
            'inspiration-profile-v1',
            encode(sha256(convert_to(batch_collection_config::text, 'UTF8')), 'hex'),
            'published',
            '采集节奏',
            '扫描到期渠道后并发分发，每个渠道独立超时、退避和故障隔离。',
            batch_collection_config,
            '{}'::jsonb,
            legacy_profile_id,
            'system_default',
            CURRENT_TIMESTAMP
        )
        ON CONFLICT DO NOTHING;
    END IF;
END
$$;

CREATE TEMP TABLE tmp_inspiration_source_industry_seed (
    f_id bigint,
    f_industry_key varchar(64),
    f_industry_name varchar(128),
    f_visible boolean,
    f_sort_weight integer
) ON COMMIT DROP;

INSERT INTO tmp_inspiration_source_industry_seed VALUES
    (1101987200147348::bigint, 'news', '新闻资讯', true, 10000),
    (1101624458890248::bigint, 'technology', '科技互联网', true, 10001),
    (1101705405703385::bigint, 'programming', '编程开发', true, 10002),
    (1102068552644383::bigint, 'ai', '人工智能', true, 10003),
    (1101700097097042::bigint, 'security', '网络安全', true, 10004),
    (1101960376168346::bigint, 'finance', '财经投资', true, 10005),
    (1101718315490077::bigint, 'business', '创业商业', true, 10006),
    (1101940125047431::bigint, 'education', '教育学术', true, 10007),
    (1101845302887848::bigint, 'science', '科学研究', true, 10008),
    (1101983360338255::bigint, 'public', '政府公共', true, 10009),
    (1102126056655708::bigint, 'society', '社会公共议题', true, 10010),
    (1101812033042646::bigint, 'international', '国际关系', true, 10011),
    (1101592051788689::bigint, 'history', '历史文化', true, 10012),
    (1102103635676035::bigint, 'reading', '阅读写作', true, 10013),
    (1101921560331816::bigint, 'comic', '漫画', true, 10014),
    (1102174127631074::bigint, 'anime', '动漫', true, 10015),
    (1102101043911367::bigint, 'game', '游戏', true, 10016),
    (1101690140603669::bigint, 'sport', '体育赛事', true, 10017),
    (1101837527683816::bigint, 'film_tv', '影视剧集', true, 10018),
    (1101724592798320::bigint, 'music', '音乐', true, 10019),
    (1102329481670104::bigint, 'podcast', '播客', true, 10020),
    (1102123777088762::bigint, 'video', '视频创作', true, 10021),
    (1101616804942293::bigint, 'photo', '摄影图片', true, 10022),
    (1101548734562601::bigint, 'design', '设计创意', true, 10023),
    (1102200763012606::bigint, 'fashion', '时尚美妆', true, 10024),
    (1101925269373516::bigint, 'mobility', '交通出行', true, 10025),
    (1101614219787643::bigint, 'travel', '旅游户外', true, 10026),
    (1101587745830540::bigint, 'food', '美食烹饪', true, 10027),
    (1102334692476787::bigint, 'home', '家居生活', true, 10028),
    (1101770298239710::bigint, 'health', '健康医疗', true, 10029),
    (1102189111474685::bigint, 'parenting', '育儿家庭', true, 10030),
    (1102076153594886::bigint, 'consumer', '电商消费', true, 10031),
    (1101878241354028::bigint, 'social', '社交社区', true, 10032),
    (1102103715313570::bigint, 'blog', '个人博客', true, 10033),
    (1101657176032684::bigint, 'general', '综合资讯', true, 10034),
    (1101763260115387::bigint, 'pending_review', '待核验', false, 999999);

INSERT INTO tb_inspiration_industry (
    f_id,
    f_classification_scope,
    f_industry_key,
    f_industry_name,
    f_path_key,
    f_level,
    f_visible,
    f_sort_weight,
    f_lifecycle_status,
    f_description,
    f_meta_json
)
SELECT
    seed.f_id,
    'source',
    seed.f_industry_key,
    seed.f_industry_name,
    seed.f_industry_key,
    1,
    seed.f_visible,
    seed.f_sort_weight,
    'active',
    '基于渠道官方页面、Feed 元数据和联网检索证据形成的来源场景分类。',
    '{"classificationMethod":"channel_first_official_evidence"}'::jsonb
FROM tmp_inspiration_source_industry_seed seed
ON CONFLICT (f_classification_scope, f_industry_key)
WHERE f_deleted = 0
DO UPDATE SET
    f_industry_name = EXCLUDED.f_industry_name,
    f_visible = EXCLUDED.f_visible,
    f_sort_weight = EXCLUDED.f_sort_weight,
    f_lifecycle_status = EXCLUDED.f_lifecycle_status,
    f_description = EXCLUDED.f_description,
    f_meta_json = EXCLUDED.f_meta_json,
    f_update_time = CURRENT_TIMESTAMP;

-- 平台和渠道行业关系由统一目录元数据生成；平台和渠道分片必须先于本文件执行。
DELETE FROM tb_inspiration_industry_relation relation
WHERE relation.f_target_type IN ('platform', 'channel')
  AND relation.f_match_type <> 'manual';

WITH raw_category AS (
    SELECT
        'platform'::varchar(32) AS f_target_type,
        platform.f_id AS f_target_id,
        encode(sha256(convert_to(platform.f_platform_key, 'UTF8')), 'hex') AS f_target_fingerprint,
        category.value AS f_raw_key,
        category.ordinality AS f_ordinality
    FROM tb_inspiration_platform platform
    CROSS JOIN LATERAL jsonb_array_elements_text(
        CASE
            WHEN jsonb_typeof(platform.f_meta_json #> '{sourceClassification,categoryKeys}') = 'array'
                THEN platform.f_meta_json #> '{sourceClassification,categoryKeys}'
            ELSE jsonb_build_array(
                CASE platform.f_platform_type
                    WHEN 'social' THEN 'social'
                    WHEN 'community' THEN 'social'
                    WHEN 'media' THEN 'news'
                    WHEN 'government' THEN 'public'
                    WHEN 'university' THEN 'education'
                    ELSE 'general'
                END
            )
        END
    ) WITH ORDINALITY category(value, ordinality)
    WHERE platform.f_deleted = 0

    UNION ALL

    SELECT
        'channel'::varchar(32),
        channel.f_id,
        channel.f_config_hash,
        category.value,
        category.ordinality
    FROM tb_inspiration_channel channel
    JOIN tb_inspiration_platform platform
      ON platform.f_id = channel.f_platform_id
     AND platform.f_deleted = 0
    CROSS JOIN LATERAL jsonb_array_elements_text(
        CASE
            WHEN jsonb_typeof(channel.f_meta_json #> '{sourceClassification,categoryKeys}') = 'array'
                THEN channel.f_meta_json #> '{sourceClassification,categoryKeys}'
            WHEN jsonb_typeof(channel.f_meta_json -> 'routeCategories') = 'array'
                THEN channel.f_meta_json -> 'routeCategories'
            WHEN jsonb_typeof(channel.f_config_json #> '{rsshubMetadata,categories}') = 'array'
                THEN channel.f_config_json #> '{rsshubMetadata,categories}'
            ELSE jsonb_build_array(
                CASE platform.f_platform_type
                    WHEN 'social' THEN 'social'
                    WHEN 'community' THEN 'social'
                    WHEN 'media' THEN 'news'
                    WHEN 'government' THEN 'public'
                    WHEN 'university' THEN 'education'
                    ELSE 'general'
                END
            )
        END
    ) WITH ORDINALITY category(value, ordinality)
    WHERE channel.f_source_scope = 'system'
      AND channel.f_deleted = 0
),
normalized_category AS (
    SELECT DISTINCT
        raw.f_target_type,
        raw.f_target_id,
        raw.f_target_fingerprint,
        CASE lower(replace(raw.f_raw_key, '-', '_'))
            WHEN 'new_media' THEN 'news'
            WHEN 'traditional_media' THEN 'news'
            WHEN 'multimedia' THEN 'video'
            WHEN 'shopping' THEN 'consumer'
            WHEN 'government' THEN 'public'
            WHEN 'social_media' THEN 'social'
            WHEN 'picture' THEN 'photo'
            WHEN 'photography' THEN 'photo'
            WHEN 'sports' THEN 'sport'
            WHEN 'gaming' THEN 'game'
            WHEN 'academic' THEN 'education'
            ELSE lower(replace(raw.f_raw_key, '-', '_'))
        END AS f_industry_key,
        raw.f_ordinality
    FROM raw_category raw
),
resolved_category AS (
    SELECT
        normalized.*,
        industry.f_id AS f_industry_id,
        row_number() OVER (
            PARTITION BY normalized.f_target_type, normalized.f_target_id
            ORDER BY normalized.f_ordinality, normalized.f_industry_key
        ) AS f_category_no
    FROM normalized_category normalized
    JOIN tb_inspiration_industry industry
      ON industry.f_classification_scope = 'source'
     AND industry.f_industry_key = normalized.f_industry_key
     AND industry.f_deleted = 0
),
numbered_relation AS (
    SELECT
        resolved.*,
        row_number() OVER (
            ORDER BY resolved.f_target_type, resolved.f_target_id, resolved.f_industry_key
        ) AS f_relation_no
    FROM resolved_category resolved
)
INSERT INTO tb_inspiration_industry_relation (
    f_id, f_target_type, f_target_id, f_target_fingerprint,
    f_industry_id, f_is_primary, f_match_type, f_confidence,
    f_evidence_json, f_classifier_version, f_industry_profile_id,
    f_correction_reason
)
SELECT
    1114000000000000::bigint + relation.f_relation_no,
    relation.f_target_type,
    relation.f_target_id,
    relation.f_target_fingerprint,
    relation.f_industry_id,
    relation.f_category_no = 1,
    'official',
    0.8500,
    jsonb_build_object(
        'schemaVersion', 'source-catalog-classification-v1',
        'categoryKey', relation.f_industry_key
    ),
    'source-catalog-classification-v1',
    1101000000003603::bigint,
    'none'
FROM numbered_relation relation;

COMMIT;
