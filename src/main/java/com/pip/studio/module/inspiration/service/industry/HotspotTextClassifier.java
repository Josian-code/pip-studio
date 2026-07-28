package com.pip.studio.module.inspiration.service.industry;

import com.pip.studio.common.util.JsonPayloads;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 热点文本行业分类器，负责基于标题、摘要和来源默认行业给热点打行业标签。
 */
@Service
public class HotspotTextClassifier {

    /**
     * 高置信规则命中的置信度。
     */
    private static final BigDecimal HIGH_CONFIDENCE = new BigDecimal("0.92");
    /**
     * 中置信规则命中的置信度。
     */
    private static final BigDecimal MEDIUM_CONFIDENCE = new BigDecimal("0.82");
    /**
     * 摘要弱信号命中的置信度。
     */
    private static final BigDecimal LOW_CONFIDENCE = new BigDecimal("0.58");
    /**
     * 来源默认行业兜底置信度。
     */
    private static final BigDecimal SOURCE_DEFAULT_CONFIDENCE = new BigDecimal("0.62");
    /**
     * 自动分类器版本。
     */
    public static final String CLASSIFIER_VERSION = "rule-v12";
    /**
     * 无法细分时统一落到的行业 key。
     */
    public static final String FALLBACK_INDUSTRY_KEY = "other";

    // 行业 key 到前台展示名称的稳定映射。
    private static final Map<String, String> INDUSTRY_NAMES = Map.ofEntries(
            Map.entry("agriculture", "三农"),
            Map.entry("ai", "AI"),
            Map.entry("anime", "动漫"),
            Map.entry("tech", "科技"),
            Map.entry("finance", "财经"),
            Map.entry("auto", "汽车"),
            Map.entry("real_estate", "房产"),
            Map.entry("education", "教育"),
            Map.entry("health", "健康"),
            Map.entry("entertainment", "娱乐"),
            Map.entry("emotion", "情感"),
            Map.entry("culture", "文化"),
            Map.entry("astrology", "星座"),
            Map.entry("history", "历史"),
            Map.entry("funny", "搞笑"),
            Map.entry("fashion", "时尚"),
            Map.entry("game", "游戏"),
            Map.entry("sports", "体育"),
            Map.entry("consumer", "消费"),
            Map.entry("ecommerce", "电商"),
            Map.entry("local_life", "本地生活"),
            Map.entry("travel", "旅游"),
            Map.entry("food", "美食"),
            Map.entry("parenting", "育儿"),
            Map.entry("home", "家居"),
            Map.entry("career", "职场"),
            Map.entry("policy", "政策"),
            Map.entry("society", "社会"),
            Map.entry("international", "国际"),
            Map.entry("lifestyle", "生活"),
            Map.entry("creator", "内容创作"),
            Map.entry("overseas", "出海"),
            Map.entry("cross_border", "跨境电商"),
            Map.entry("media", "传媒"),
            Map.entry("military", "军事"),
            Map.entry("pet", "宠物"),
            Map.entry("lottery", "彩票"),
            Map.entry("story", "故事"),
            Map.entry("science", "科学"),
            Map.entry("rumor", "辟谣"),
            Map.entry("movie", "电影"),
            Map.entry("digital", "数码"),
            Map.entry(FALLBACK_INDUSTRY_KEY, "其他")
    );

    // 按优先级执行的内置行业关键词规则。
    private static final List<IndustryRule> RULES = List.of(
            new IndustryRule("agriculture", List.of("三农", "农业", "农村", "农民", "农产品", "粮食", "种植", "养殖", "春耕", "秋收", "乡村振兴", "agriculture", "farming", "farmer", "farmers", "rural", "crop", "crops", "livestock")),
            new IndustryRule("anime", List.of("动漫", "动画", "漫画", "国漫", "番剧", "二次元", "声优", "anime", "manga", "animation", "cartoon", "cosplay")),
            new IndustryRule("movie", List.of("电影", "影片", "院线", "票房", "导演", "演员", "路演", "影评", "cinema", "box office", "movie", "movies", "film", "films", "director", "theater", "theatre")),
            new IndustryRule("digital", List.of("数码", "手机", "平板", "相机", "耳机", "智能硬件", "旗舰机", "折叠屏", "影像芯片", "digital gadget", "smartphone", "smartphones", "tablet", "camera", "headphones", "wearable", "wearables")),
            new IndustryRule("science", List.of("科学", "科研", "科学家", "天文", "物理", "化学", "生物", "太空", "航天", "实验室", "science", "scientist", "scientists", "physics", "chemistry", "biology", "astronomy", "space exploration", "nasa")),
            new IndustryRule("rumor", List.of("辟谣", "谣言", "不实信息", "网传", "事实核查", "澄清", "虚假消息", "fake news", "misinformation", "disinformation", "fact check", "fact-check", "debunk", "debunked")),
            new IndustryRule("pet", List.of("宠物", "养宠", "猫咪", "狗狗", "猫狗", "宠物医院", "宠物用品", "疫苗驱虫", "铲屎官", "pet", "pets", "cat", "cats", "dog", "dogs", "veterinary", "vet clinic")),
            new IndustryRule("media", List.of("传媒", "媒体", "新闻业", "广电", "出版", "发行", "宣发", "广告投放", "内容平台", "media", "journalism", "publisher", "publishers", "newsroom", "broadcast", "advertising")),
            new IndustryRule("military", List.of("军事", "军队", "军演", "演训", "国防", "军工", "航母", "导弹", "战机", "military", "defense", "defence", "army", "navy", "air force", "missile", "aircraft carrier")),
            new IndustryRule("culture", List.of("文化", "传统文化", "非遗", "博物馆", "文物", "艺术", "展览", "文学", "戏剧", "culture", "museum", "museums", "heritage", "art exhibition", "literature", "theatre")),
            new IndustryRule("history", List.of("历史", "古代", "考古", "文物", "朝代", "史料", "文明", "historical", "history", "archaeology", "ancient", "civilization", "civilisation")),
            new IndustryRule("fashion", List.of("时尚", "穿搭", "潮流", "美妆", "护肤", "服饰", "妆容", "种草", "fashion", "style", "beauty", "skincare", "makeup", "outfit", "trendwear")),
            new IndustryRule("funny", List.of("搞笑", "段子", "梗图", "喜剧", "脱口秀", "整活", "笑话", "funny", "comedy", "comedian", "joke", "meme", "memes", "humor", "humour")),
            new IndustryRule("emotion", List.of("情感", "婚恋", "恋爱", "分手", "复合", "亲密关系", "心理陪伴", "relationship", "relationships", "dating", "breakup", "marriage", "emotional support")),
            new IndustryRule("astrology", List.of("星座", "运势", "水逆", "占星", "塔罗", "十二星座", "horoscope", "astrology", "zodiac", "mercury retrograde", "tarot")),
            new IndustryRule("lottery", List.of("彩票", "双色球", "大乐透", "开奖", "奖池", "足彩", "lottery", "jackpot", "powerball", "mega millions")),
            new IndustryRule("story", List.of("故事", "真实故事", "人物故事", "小说", "连载", "纪实", "story", "stories", "fiction", "novel", "memoir", "case story")),
            new IndustryRule("ai", List.of("ai", "openai", "anthropic", "ai agent", "ai agents", "autonomous agent", "autonomous agents", "大模型", "模型", "智能体", "推理", "训练", "llm", "gpt")),
            new IndustryRule("real_estate", List.of("房产", "房地产", "楼市", "买房", "卖房", "租房", "房贷", "按揭", "房价", "住宅", "商品房", "real estate", "housing", "mortgage", "home price", "home prices", "brokerage", "brokerages", "realtor", "rent", "rental", "property market", "housing market", "hits the market", "on the market", "listed", "listing", "listings", "home listing", "home listings")),
            new IndustryRule("career", List.of("职场", "就业", "招聘", "求职", "裁员", "薪资", "岗位", "人力资源", "劳动者", "工会", "劳动法", "workplace", "workforce", "employee", "employees", "employer", "employers", "hiring", "layoff", "layoffs", "career", "job market", "human resources", "hr", "labor market", "union", "payroll", "compensation", "benefits")),
            new IndustryRule("finance", List.of("股票", "股价", "a股", "美股", "港股", "财报", "融资", "利率", "基金", "债券", "央行", "通胀", "fintech", "business", "markets", "economy", "inflation", "startup", "earnings", "bank", "banks", "banking", "lending", "lender", "lenders", "loan", "loans", "credit", "deposit", "deposits", "payment", "payments")),
            new IndustryRule("auto", List.of("汽车", "新能源车", "电动车", "车企", "智能驾驶", "自动驾驶", "特斯拉", "比亚迪", "electric vehicle", "electric vehicles", "ev", "tesla", "byd", "charging", "autonomous driving")),
            new IndustryRule("education", List.of("教育", "高考", "考研", "学校", "课程", "培训", "老师", "学生", "education", "school", "schools", "student", "students", "teacher", "teachers", "college", "university", "universities", "campus", "classroom", "district", "districts", "k-12", "higher ed", "enrollment", "tutoring")),
            new IndustryRule("health", List.of("医疗", "医药", "医院", "健康", "药物", "疫苗", "临床", "医保", "health", "medicine", "medical", "drug", "vaccine", "clinical", "disease", "cancer")),
            new IndustryRule("entertainment", List.of("娱乐", "电视剧", "综艺", "明星", "音乐", "演唱会", "热播", "追星", "艺人", "music", "tv", "television", "streaming", "netflix", "concert", "concerts", "grammy", "grammys", "awards season", "documentary", "actor", "actress", "celebrity")),
            new IndustryRule("game", List.of("游戏", "steam", "电竞", "主机", "手游", "原神", "崩坏", "ps5", "xbox", "nintendo", "playstation", "video game", "gaming")),
            new IndustryRule("sports", List.of("体育", "足球", "篮球", "nba", "英超", "中超", "世界杯", "奥运", "nfl", "mlb", "nhl", "tennis", "soccer", "basketball")),
            new IndustryRule("food", List.of("美食", "食品", "餐饮", "restaurant", "restaurants", "food", "foods", "foodservice", "fast food", "menu", "menus", "grocery", "grocer", "grocers", "meal", "meals", "beverage", "beverages")),
            new IndustryRule("consumer", List.of("消费", "品牌", "零售", "餐饮", "旅游", "酒店", "咖啡", "食品", "retail", "retailer", "retailers", "shopper", "shoppers", "shopping", "brand", "brands", "store", "stores", "consumer", "consumers", "black friday", "prime day")),
            new IndustryRule("ecommerce", List.of("电商", "淘宝", "京东", "拼多多", "直播带货", "双11", "618", "ecommerce", "e-commerce", "online merchant", "online merchants", "marketplace", "marketplaces", "seller", "sellers", "seller-fulfilled", "shopping platform")),
            new IndustryRule("local_life", List.of("本地生活", "同城", "社区", "街区", "商圈", "城市服务", "公共交通", "地铁", "停车", "city", "cities", "local", "neighborhood", "neighborhoods", "transit", "public transit", "parking", "public safety", "city services", "community event", "community events", "local council")),
            new IndustryRule("travel", List.of("旅游", "旅行", "酒店", "民宿", "航班", "度假", "景点", "travel", "traveler", "travellers", "vacation", "vacations", "resort", "resorts", "destination", "destinations", "flight", "flights", "airbnb", "luggage", "getaway", "getaways")),
            new IndustryRule("parenting", List.of("母婴", "育儿", "亲子", "婴儿", "宝宝", "儿童", "孩子", "孕产", "怀孕", "月子", "baby", "babies", "parent", "parents", "parenting", "childcare", "child care", "pregnancy", "pregnant", "postpartum", "pediatrician", "pediatricians", "toddler", "toddlers")),
            new IndustryRule("home", List.of("家居", "装修", "室内设计", "收纳", "家具", "软装", "home", "homes", "apartment", "apartments", "kitchen", "bedroom", "bathroom", "backyard", "decor", "decoration", "furniture", "interiors", "interior design", "storage", "renter-friendly", "renovation", "makeover", "paint")),
            new IndustryRule("policy", List.of("政策", "监管", "条例", "法规", "发改委", "工信部", "证监会", "policy", "policies", "regulation", "regulations", "regulatory", "rulemaking", "legislation", "compliance", "government", "federal", "agency", "agencies", "public policy", "supreme court", "court", "courts", "legal", "law", "administrative law", "lawmaker", "lawmakers", "justice", "judge", "judges")),
            new IndustryRule("society", List.of("社会", "民生", "警方", "公安", "事故", "案件", "交通事故", "公共安全", "居民", "群众", "救援", "通报", "social issue", "public safety", "accident", "residents", "community safety")),
            new IndustryRule("international", List.of("国际", "美国", "欧洲", "日本", "韩国", "联合国", "白宫", "外交", "world news", "global affairs", "reuters", "bbc")),
            new IndustryRule("creator", List.of("创作者", "自媒体", "公众号", "小红书", "短视频", "内容创作", "写作", "seo", "search engine", "content marketing", "creator economy", "newsletter", "marketing", "advertising", "advertiser", "advertisers", "campaign", "campaigns", "brand marketer", "brand marketers", "social media", "short-form video")),
            new IndustryRule("cross_border", List.of("出海", "跨境", "亚马逊", "tiktok shop", "独立站", "shopify", "global expansion", "cross-border", "cross border", "e-commerce", "ecommerce", "amazon", "etsy", "ebay", "eu customs", "customs duty", "de minimis")),
            new IndustryRule("overseas", List.of("出海", "海外市场", "全球化", "china tech", "chinese startup", "global market")),
            new IndustryRule("tech", List.of("科技", "互联网", "开发者", "github", "芯片", "云计算", "服务器", "开源", "软件", "硬件", "research", "robot", "robotics", "semiconductor", "computing", "cybersecurity", "cyber security", "ransomware", "malware", "data breach", "data breaches", "phishing", "hacker", "hackers", "zero-day", "zeroday", "cloud security", "security patch")),
            new IndustryRule(FALLBACK_INDUSTRY_KEY, List.of("其他", "其它", "杂项", "综合频道", "未明确归类", "其它内容", "其他内容", "综合信息", "未分类", "暂未分类"))
    );

    /**
     * 对热点文本进行行业分类。
     *
     * @param title              热点标题
     * @param summary            热点摘要
     * @param defaultIndustryKey 来源默认行业 key
     * @return 行业分类结果，按置信度从高到低排序
     */
    public List<IndustryMatch> classify(String title, String summary, String defaultIndustryKey) {
        String titleHaystack = JsonPayloads.valueOrEmpty(title).toLowerCase(Locale.ROOT);
        String summaryHaystack = JsonPayloads.valueOrEmpty(summary).toLowerCase(Locale.ROOT);
        LinkedHashMap<String, IndustryMatch> matches = new LinkedHashMap<>();
        for (IndustryRule rule : RULES) {
            long titleHitCount = rule.keywords().stream().filter(keyword -> matchesKeyword(titleHaystack, keyword)).count();
            long summaryHitCount = rule.keywords().stream().filter(keyword -> matchesKeyword(summaryHaystack, keyword)).count();
            long hitCount = titleHitCount + summaryHitCount;
            if (hitCount <= 0) {
                continue;
            }
            BigDecimal confidence = keywordConfidence(titleHitCount, summaryHitCount);
            matches.put(rule.industryKey(), new IndustryMatch(
                    rule.industryKey(),
                    industryName(rule.industryKey()),
                    confidence,
                    "keyword:" + rule.industryKey(),
                    CLASSIFIER_VERSION
            ));
        }
        String cleanDefault = normalizeIndustryKey(defaultIndustryKey);
        if (INDUSTRY_NAMES.containsKey(cleanDefault)) {
            IndustryMatch defaultMatch = new IndustryMatch(
                    cleanDefault,
                    industryName(cleanDefault),
                    SOURCE_DEFAULT_CONFIDENCE,
                    "source_default",
                    CLASSIFIER_VERSION
            );
            IndustryMatch current = matches.get(cleanDefault);
            if (current == null || current.confidence().compareTo(SOURCE_DEFAULT_CONFIDENCE) < 0) {
                matches.put(cleanDefault, defaultMatch);
            }
        }
        if (matches.isEmpty()) {
            matches.put(FALLBACK_INDUSTRY_KEY, new IndustryMatch(
                    FALLBACK_INDUSTRY_KEY,
                    industryName(FALLBACK_INDUSTRY_KEY),
                    new BigDecimal("0.10"),
                    "fallback",
                    CLASSIFIER_VERSION
            ));
        }
        ArrayList<IndustryMatch> result = new ArrayList<>(matches.values());
        result.sort(Comparator.comparing(IndustryMatch::confidence).reversed());
        return result;
    }

    /**
     * 获取行业展示名。
     *
     * @param industryKey 行业 key
     * @return 行业展示名
     */
    public String industryName(String industryKey) {
        return INDUSTRY_NAMES.getOrDefault(normalizeIndustryKey(industryKey), JsonPayloads.valueOrEmpty(industryKey));
    }

    /**
     * 归一化行业 key。
     *
     * @param industryKey 原始行业 key
     * @return 归一化行业 key
     */
    public String normalizeIndustryKey(String industryKey) {
        String normalized = JsonPayloads.valueOrEmpty(industryKey).trim().toLowerCase(Locale.ROOT).replace("-", "_");
        return switch (normalized) {
            case "其它", "未分类", "其他" -> FALLBACK_INDUSTRY_KEY;
            default -> normalized;
        };
    }

    private BigDecimal keywordConfidence(long titleHitCount, long summaryHitCount) {
        long hitCount = titleHitCount + summaryHitCount;
        if (hitCount >= 4) {
            return new BigDecimal("0.96");
        }
        if (hitCount >= 3) {
            return new BigDecimal("0.94");
        }
        if (hitCount >= 2) {
            return HIGH_CONFIDENCE;
        }
        if (titleHitCount > 0) {
            return MEDIUM_CONFIDENCE;
        }
        return LOW_CONFIDENCE;
    }

    private boolean matchesKeyword(String haystack, String keyword) {
        String cleanKeyword = JsonPayloads.valueOrEmpty(keyword).trim().toLowerCase(Locale.ROOT);
        if (cleanKeyword.isBlank()) {
            return false;
        }
        if (!isAsciiKeyword(cleanKeyword)) {
            return haystack.contains(cleanKeyword);
        }
        String pattern = "(?<![a-z0-9])" + Pattern.quote(cleanKeyword) + "(?![a-z0-9])";
        return Pattern.compile(pattern).matcher(haystack).find();
    }

    private boolean isAsciiKeyword(String keyword) {
        for (int i = 0; i < keyword.length(); i++) {
            if (keyword.charAt(i) > 127) {
                return false;
            }
        }
        return true;
    }

    /**
     * 行业分类命中结果。
     *
     * @param industryKey       行业 key
     * @param industryName      行业展示名
     * @param confidence        置信度
     * @param evidence          分类证据
     * @param classifierVersion 分类器版本
     */
    public record IndustryMatch(String industryKey, String industryName, BigDecimal confidence, String evidence, String classifierVersion) {
    }

    private record IndustryRule(String industryKey, List<String> keywords) {
    }
}
