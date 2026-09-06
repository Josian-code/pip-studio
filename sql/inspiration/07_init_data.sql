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
    (1101000000003441::bigint, 'other', '其他', 410),
    (1101000000003442::bigint, 'astrology', '星座', 420),
    (1101000000003443::bigint, 'lottery', '彩票', 430);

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

-- Content keyword defaults migrated from rule-v12; never overwrite operator-maintained rules.
WITH word_seed(industry_key, keywords, match_weight) AS (VALUES
    ('agriculture', '["三农","农业","农村","农民","农产品","粮食","种植","养殖","春耕","秋收","乡村振兴","agriculture","farming","farmer","farmers","rural","crop","crops","livestock"]'::jsonb, 1000),
    ('anime', '["动漫","动画","漫画","国漫","番剧","二次元","声优","anime","manga","animation","cartoon","cosplay"]'::jsonb, 999),
    ('movie', '["电影","影片","院线","票房","导演","演员","路演","影评","cinema","box office","movie","movies","film","films","director","theater","theatre"]'::jsonb, 998),
    ('digital', '["数码","手机","平板","相机","耳机","智能硬件","旗舰机","折叠屏","影像芯片","digital gadget","smartphone","smartphones","tablet","camera","headphones","wearable","wearables"]'::jsonb, 997),
    ('science', '["科学","科研","科学家","天文","物理","化学","生物","太空","航天","实验室","science","scientist","scientists","physics","chemistry","biology","astronomy","space exploration","nasa"]'::jsonb, 996),
    ('rumor', '["辟谣","谣言","不实信息","网传","事实核查","澄清","虚假消息","fake news","misinformation","disinformation","fact check","fact-check","debunk","debunked"]'::jsonb, 995),
    ('pet', '["宠物","养宠","猫咪","狗狗","猫狗","宠物医院","宠物用品","疫苗驱虫","铲屎官","pet","pets","cat","cats","dog","dogs","veterinary","vet clinic"]'::jsonb, 994),
    ('media', '["传媒","媒体","新闻业","广电","出版","发行","宣发","广告投放","内容平台","media","journalism","publisher","publishers","newsroom","broadcast","advertising"]'::jsonb, 993),
    ('military', '["军事","军队","军演","演训","国防","军工","航母","导弹","战机","military","defense","defence","army","navy","air force","missile","aircraft carrier"]'::jsonb, 992),
    ('culture', '["文化","传统文化","非遗","博物馆","文物","艺术","展览","文学","戏剧","culture","museum","museums","heritage","art exhibition","literature","theatre"]'::jsonb, 991),
    ('history', '["历史","古代","考古","文物","朝代","史料","文明","historical","history","archaeology","ancient","civilization","civilisation"]'::jsonb, 990),
    ('fashion', '["时尚","穿搭","潮流","美妆","护肤","服饰","妆容","种草","fashion","style","beauty","skincare","makeup","outfit","trendwear"]'::jsonb, 989),
    ('funny', '["搞笑","段子","梗图","喜剧","脱口秀","整活","笑话","funny","comedy","comedian","joke","meme","memes","humor","humour"]'::jsonb, 988),
    ('emotion', '["情感","婚恋","恋爱","分手","复合","亲密关系","心理陪伴","relationship","relationships","dating","breakup","marriage","emotional support"]'::jsonb, 987),
    ('astrology', '["星座","运势","水逆","占星","塔罗","十二星座","horoscope","astrology","zodiac","mercury retrograde","tarot"]'::jsonb, 986),
    ('lottery', '["彩票","双色球","大乐透","开奖","奖池","足彩","lottery","jackpot","powerball","mega millions"]'::jsonb, 985),
    ('story', '["故事","真实故事","人物故事","小说","连载","纪实","story","stories","fiction","novel","memoir","case story"]'::jsonb, 984),
    ('ai', '["ai","openai","anthropic","ai agent","ai agents","autonomous agent","autonomous agents","大模型","模型","智能体","推理","训练","llm","gpt"]'::jsonb, 983),
    ('real_estate', '["房产","房地产","楼市","买房","卖房","租房","房贷","按揭","房价","住宅","商品房","real estate","housing","mortgage","home price","home prices","brokerage","brokerages","realtor","rent","rental","property market","housing market","hits the market","on the market","listed","listing","listings","home listing","home listings"]'::jsonb, 982),
    ('career', '["职场","就业","招聘","求职","裁员","薪资","岗位","人力资源","劳动者","工会","劳动法","workplace","workforce","employee","employees","employer","employers","hiring","layoff","layoffs","career","job market","human resources","hr","labor market","union","payroll","compensation","benefits"]'::jsonb, 981),
    ('finance', '["股票","股价","a股","美股","港股","财报","融资","利率","基金","债券","央行","通胀","fintech","business","markets","economy","inflation","startup","earnings","bank","banks","banking","lending","lender","lenders","loan","loans","credit","deposit","deposits","payment","payments"]'::jsonb, 980),
    ('auto', '["汽车","新能源车","电动车","车企","智能驾驶","自动驾驶","特斯拉","比亚迪","electric vehicle","electric vehicles","ev","tesla","byd","charging","autonomous driving"]'::jsonb, 979),
    ('education', '["教育","高考","考研","学校","课程","培训","老师","学生","education","school","schools","student","students","teacher","teachers","college","university","universities","campus","classroom","district","districts","k-12","higher ed","enrollment","tutoring"]'::jsonb, 978),
    ('health', '["医疗","医药","医院","健康","药物","疫苗","临床","医保","health","medicine","medical","drug","vaccine","clinical","disease","cancer"]'::jsonb, 977),
    ('entertainment', '["娱乐","电视剧","综艺","明星","音乐","演唱会","热播","追星","艺人","music","tv","television","streaming","netflix","concert","concerts","grammy","grammys","awards season","documentary","actor","actress","celebrity"]'::jsonb, 976),
    ('game', '["游戏","steam","电竞","主机","手游","原神","崩坏","ps5","xbox","nintendo","playstation","video game","gaming"]'::jsonb, 975),
    ('sports', '["体育","足球","篮球","nba","英超","中超","世界杯","奥运","nfl","mlb","nhl","tennis","soccer","basketball"]'::jsonb, 974),
    ('food', '["美食","食品","餐饮","restaurant","restaurants","food","foods","foodservice","fast food","menu","menus","grocery","grocer","grocers","meal","meals","beverage","beverages"]'::jsonb, 973),
    ('consumer', '["消费","品牌","零售","餐饮","旅游","酒店","咖啡","食品","retail","retailer","retailers","shopper","shoppers","shopping","brand","brands","store","stores","consumer","consumers","black friday","prime day"]'::jsonb, 972),
    ('ecommerce', '["电商","淘宝","京东","拼多多","直播带货","双11","618","ecommerce","e-commerce","online merchant","online merchants","marketplace","marketplaces","seller","sellers","seller-fulfilled","shopping platform"]'::jsonb, 971),
    ('local_life', '["本地生活","同城","社区","街区","商圈","城市服务","公共交通","地铁","停车","city","cities","local","neighborhood","neighborhoods","transit","public transit","parking","public safety","city services","community event","community events","local council"]'::jsonb, 970),
    ('travel', '["旅游","旅行","酒店","民宿","航班","度假","景点","travel","traveler","travellers","vacation","vacations","resort","resorts","destination","destinations","flight","flights","airbnb","luggage","getaway","getaways"]'::jsonb, 969),
    ('parenting', '["母婴","育儿","亲子","婴儿","宝宝","儿童","孩子","孕产","怀孕","月子","baby","babies","parent","parents","parenting","childcare","child care","pregnancy","pregnant","postpartum","pediatrician","pediatricians","toddler","toddlers"]'::jsonb, 968),
    ('home', '["家居","装修","室内设计","收纳","家具","软装","home","homes","apartment","apartments","kitchen","bedroom","bathroom","backyard","decor","decoration","furniture","interiors","interior design","storage","renter-friendly","renovation","makeover","paint"]'::jsonb, 967),
    ('policy', '["政策","监管","条例","法规","发改委","工信部","证监会","policy","policies","regulation","regulations","regulatory","rulemaking","legislation","compliance","government","federal","agency","agencies","public policy","supreme court","court","courts","legal","law","administrative law","lawmaker","lawmakers","justice","judge","judges"]'::jsonb, 966),
    ('society', '["社会","民生","警方","公安","事故","案件","交通事故","公共安全","居民","群众","救援","通报","social issue","public safety","accident","residents","community safety"]'::jsonb, 965),
    ('international', '["国际","美国","欧洲","日本","韩国","联合国","白宫","外交","world news","global affairs","reuters","bbc"]'::jsonb, 964),
    ('creator', '["创作者","自媒体","公众号","小红书","短视频","内容创作","写作","seo","search engine","content marketing","creator economy","newsletter","marketing","advertising","advertiser","advertisers","campaign","campaigns","brand marketer","brand marketers","social media","short-form video"]'::jsonb, 963),
    ('cross_border', '["出海","跨境","亚马逊","tiktok shop","独立站","shopify","global expansion","cross-border","cross border","e-commerce","ecommerce","amazon","etsy","ebay","eu customs","customs duty","de minimis"]'::jsonb, 962),
    ('overseas', '["出海","海外市场","全球化","china tech","chinese startup","global market"]'::jsonb, 961),
    ('tech', '["科技","互联网","开发者","github","芯片","云计算","服务器","开源","软件","硬件","research","robot","robotics","semiconductor","computing","cybersecurity","cyber security","ransomware","malware","data breach","data breaches","phishing","hacker","hackers","zero-day","zeroday","cloud security","security patch"]'::jsonb, 960),
    ('other', '["其他","其它","杂项","综合频道","未明确归类","其它内容","其他内容","综合信息","未分类","暂未分类"]'::jsonb, 959)
)
UPDATE tb_inspiration_industry AS industry
SET f_keyword_json = seed.keywords, f_match_weight = seed.match_weight,
    f_version = industry.f_version + 1, f_update_time = now()
FROM word_seed AS seed
WHERE industry.f_classification_scope = 'content'
  AND industry.f_industry_key = seed.industry_key
  AND industry.f_deleted = 0 AND industry.f_operator_user_id IS NULL
  AND industry.f_keyword_json = '[]'::jsonb;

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

-- 种子中的可执行人工维护渠道进入运营待办，不把参数模板的暂停视为采集故障。
UPDATE tb_inspiration_channel
SET f_recovery_status = 'pending_operator',
    f_recovery_incident_id = gen_random_uuid()::text,
    f_recovery_started_time = COALESCE(f_manual_required_time, CURRENT_TIMESTAMP AT TIME ZONE 'UTC')
WHERE f_manual_required = true
  AND f_entry_type = 'executable_channel'
  AND f_recovery_status = 'healthy'
  AND f_recovery_incident_id IS NULL
  AND f_deleted = 0;

COMMIT;
