export const INSPIRATION_TYPES = new Set([
  "article",
  "social",
  "image",
  "video",
  "audio",
]);

const SOCIAL_PLATFORM_KEYS = new Set([
  "bluesky",
  "bsky",
  "crossbell",
  "crush",
  "dcard",
  "discord",
  "facebook",
  "fanbox",
  "fansly",
  "farcaster",
  "fediverse",
  "gettr",
  "huitun",
  "instagram",
  "jike",
  "keep",
  "lemmy",
  "lens",
  "likeshop",
  "locals",
  "lofter",
  "mastodon",
  "misskey",
  "mixi2",
  "picnob",
  "picnob.info",
  "picuki",
  "plurk",
  "reddit",
  "rss3",
  "smartlink",
  "sotwe",
  "telegram",
  "threads",
  "trumpstruth-org",
  "tumblr",
  "twitter",
  "weibo",
  "xiaohongshu",
  "zsxq",
]);

const VIDEO_PLATFORM_KEYS = new Set([
  "141jav",
  "141ppv",
  "7mmtv",
  "91porn",
  "acfun",
  "cntv",
  "dailymotion",
  "devcouch-de",
  "douyu",
  "douyin",
  "iqiyi",
  "ixigua",
  "javdb",
  "javlibrary",
  "jable",
  "javtiful",
  "javtrailers",
  "kuaishou",
  "lang",
  "manyvids",
  "missav",
  "niconico",
  "nicovideo",
  "ntdm",
  "olevod",
  "pornhub",
  "qqvideo",
  "rule34video",
  "rutube",
  "spankbang",
  "tiktok",
  "twitch",
  "vimeo",
  "xhamster",
  "xvideos",
  "youku",
]);

const AUDIO_PLATFORM_KEYS = new Set([
  "acast",
  "anchor",
  "art19",
  "audioboom-com",
  "anyway-fm",
  "bowuzhi-fm",
  "bandcamp",
  "bitsundso-de",
  "buzzsprout",
  "castbox",
  "can-t-bowl-can-t-throw-cricket-show",
  "c3d2-de",
  "daswarschonkaputt-de",
  "deutschlandfunk-de",
  "fireside",
  "firstory",
  "kukfm-com",
  "konzentrik-de",
  "libsyn",
  "megaphone",
  "mixcloud",
  "omnycontent-com",
  "podbean",
  "podigee",
  "podomatic-com",
  "podshow-cn",
  "podwise",
  "qingting",
  "redcircle",
  "relay-fm",
  "radio",
  "rss-com",
  "simplecast",
  "soundcloud",
  "soundon",
  "spotify",
  "songexploder-net",
  "storyfm",
  "storyfm-cn",
  "talkgo-fm",
  "tingtingfm",
  "transistor",
  "wavpub-com",
  "wht-one",
  "xyrillian-de",
  "ximalaya",
  "xiaoyuzhou",
]);

const IMAGE_PLATFORM_KEYS = new Set([
  "500px",
  "500px-com",
  "behance",
  "cara",
  "danbooru",
  "dribbble",
  "flickr",
  "furaffinity",
  "gelbooru",
  "erowall",
  "one-big-photo",
  "unsplash",
]);

const HOTLIST_CHANNEL_TYPE_OVERRIDES = new Map([
  ["catalog-hot-autohome-video-ranking-466a1d3b40c6", "video"],
  ["iqiyi-hot-ranklist", "video"],
  ["qqvideo-hot-search", "video"],
]);

const TOKEN_END = "(?:$|[\\/_.:?-])";
const AUDIO_ROUTE_PATTERN = new RegExp(`(?:^|[\\/_=?&-])(?:audio|fm|mp3|m4a|podcast)${TOKEN_END}`, "u");
const IMAGE_ROUTE_PATTERN = new RegExp(`(?:^|[\\/_-])(?:apod|artwork|artworks|dailyphoto|gallery|illust|illustration|image|images|photo|photos|picture|pictures|wallpaper)${TOKEN_END}`, "u");
const VIDEO_ROUTE_PATTERN = new RegExp(`(?:^|[\\/_=?&-])(?:luxiang|mp4|shorts|video|videos|vsearch)${TOKEN_END}`, "u");
const SOCIAL_ROUTE_PATTERN = new RegExp(`(?:^|[\\/_-])(?:comment|comments|danmaku|dynamic|message|messages|pins|reply|replies|super_index)${TOKEN_END}`, "u");
const ARTICLE_ROUTE_PATTERN = new RegExp(`(?:^|[\\/_-])(?:article|articles|blog|column|daily|journal|news|newsletter|novel|novels|publication|readlist|review|reviews|story|stories)${TOKEN_END}`, "u");

const AUDIO_LABEL_PATTERN = /podcast|(?:^|\W)fm(?:$|\W)|播客|电台|音频节目|有声节目|广播节目|歌手专辑|歌手歌曲|音乐专辑|音乐歌单|歌单|立体声/u;
const IMAGE_LABEL_PATTERN = /pixiv|photo of the day|astronomy picture|每日一图|每日一拍|摄影|图片集|图集|插画|相册|画廊|壁纸/u;
const VIDEO_LABEL_PATTERN = /视频|录像|每周必看|直播间|直播分区|直播回看/u;
const SOCIAL_LABEL_PATTERN = /twitter\s*@|微博|个人时间线|用户时间线|用户动态|关注动态|社区帖子|community posts|回复我的|收到的赞|超话/u;
const ARTICLE_LABEL_PATTERN = /专栏|文章|博客|新闻|资讯|日报|周报|周刊|公告|期刊|论文|小说|newsletter/u;

function normalize(value) {
  return String(value ?? "").trim().toLowerCase();
}

function categorySet(values) {
  return new Set((values || []).map((value) => (
    normalize(value).replaceAll("-", "_")
  )));
}

function stripRouteNamespace(value) {
  const normalized = normalize(value);
  if (!normalized.startsWith("/")) return normalized;
  const segments = normalized.split("/");
  return segments.length > 2 ? `/${segments.slice(2).join("/")}` : normalized;
}

function routeCategories(channel) {
  return categorySet([
    ...(channel.f_meta_json?.routeCategories || []),
    ...(channel.f_config_json?.rsshubMetadata?.categories || []),
  ]);
}

function legacyCategoryKeys(channel) {
  return categorySet([
    ...(channel.f_meta_json?.sourceClassification?.categoryKeys || []),
    ...(channel.f_meta_json?.routeCategories || []),
    ...(channel.f_config_json?.rsshubMetadata?.categories || []),
  ]);
}

function legacyPlatformCategoryKeys(platform) {
  return categorySet(platform?.f_meta_json?.sourceClassification?.categoryKeys || []);
}

function classifyNonSubscriptionChannel(channel, platform, explicitType) {
  const channelTypeOverride = HOTLIST_CHANNEL_TYPE_OVERRIDES.get(normalize(channel.f_channel_key));
  if (channelTypeOverride) {
    return result(channelTypeOverride, "explicit:hotlist-channel-override");
  }
  if (INSPIRATION_TYPES.has(explicitType)) {
    return result(explicitType, "explicit:non-subscription");
  }
  const categories = legacyCategoryKeys(channel);
  if (["audio", "music", "podcast"].some((key) => categories.has(key))) {
    return result("audio", "legacy:non-subscription-audio");
  }
  if (["video", "multimedia"].some((key) => categories.has(key))) {
    return result("video", "legacy:non-subscription-video");
  }
  if (["image", "photo", "picture", "photography"].some((key) => categories.has(key))) {
    return result("image", "legacy:non-subscription-image");
  }
  if (["social", "social_media", "community", "bbs", "forum"]
    .some((key) => categories.has(key))) {
    return result("social", "legacy:non-subscription-social");
  }

  const platformType = normalize(platform?.f_platform_type);
  if (["audio", "music"].includes(platformType)) {
    return result("audio", "legacy:non-subscription-platform-audio");
  }
  if (platformType === "video") {
    return result("video", "legacy:non-subscription-platform-video");
  }
  if (["image", "photo"].includes(platformType)) {
    return result("image", "legacy:non-subscription-platform-image");
  }
  const platformCategories = legacyPlatformCategoryKeys(platform);
  if (["social", "community"].includes(platformType)
      && !platformCategories.has("general")
      && !platformCategories.has("news")) {
    return result("social", "legacy:non-subscription-platform-social");
  }
  return result("article", "legacy:non-subscription-article");
}

function routeText(channel) {
  const routes = [
    channel.f_meta_json?.fullRoute,
    channel.f_meta_json?.rsshubUrl,
    channel.f_config_json?.route,
    channel.f_config_json?.routeTemplate,
  ].map(stripRouteNamespace);
  const sourceUrl = String(channel.f_source_url ?? "").trim();
  if (sourceUrl) {
    try {
      const parsed = new URL(sourceUrl);
      routes.push(`${parsed.pathname}${parsed.search}`);
    } catch {
      routes.push(sourceUrl);
    }
  }
  return routes.map(normalize).filter(Boolean).join(" ");
}

function labelText(channel) {
  return [
    channel.f_channel_name,
    channel.f_meta_json?.routeName,
    channel.f_config_json?.sourceName,
  ].map(normalize).filter(Boolean).join(" ");
}

function sourceUrl(channel) {
  return normalize(channel.f_source_url);
}

function sourceHost(channel) {
  const value = String(channel.f_source_url ?? "").trim();
  if (!value) return "";
  try {
    return normalize(new URL(value).hostname);
  } catch {
    return "";
  }
}

function result(type, reason, confidence = "high") {
  return { type, reason, confidence };
}

function classifyBilibili(route, label) {
  if (AUDIO_ROUTE_PATTERN.test(route) || AUDIO_LABEL_PATTERN.test(label)) {
    return result("audio", "platform:bilibili-audio");
  }
  if (ARTICLE_ROUTE_PATTERN.test(route) || ARTICLE_LABEL_PATTERN.test(label)) {
    return result("article", "platform:bilibili-article");
  }
  if (/\/(?:app|hot-search|mall|manga)(?:\/|$)/u.test(route)
      || /会员购|漫画|更新情报|热搜/u.test(label)) {
    return result("article", "platform:bilibili-article");
  }
  if (SOCIAL_ROUTE_PATTERN.test(route) || SOCIAL_LABEL_PATTERN.test(label)) {
    return result("social", "platform:bilibili-social");
  }
  if (/\/(?:followers|followings)(?:\/|$)/u.test(route)) {
    return result("social", "platform:bilibili-social");
  }
  return result("video", "platform:bilibili-video");
}

function classify163(route) {
  if (/\/music\//u.test(route)) {
    if (/\/music\/user\/events(?:\/|$)/u.test(route)) {
      return result("social", "platform:163-music-social");
    }
    if (SOCIAL_ROUTE_PATTERN.test(route)) return result("social", "platform:163-music-social");
    return result("audio", "platform:163-music-audio");
  }
  return null;
}

function classifyYoutube(route, label) {
  if (/(?:^|[\/_-])community(?:$|[\/_:?-])/u.test(route)
      || /community posts/u.test(label)) {
    return result("social", "platform:youtube-community");
  }
  return result("video", "platform:youtube-video");
}

function classifyVideoPlatform(platformKey, route, label) {
  if (ARTICLE_ROUTE_PATTERN.test(route) || ARTICLE_LABEL_PATTERN.test(label)) {
    return result("article", `platform:${platformKey}-article`);
  }
  if (SOCIAL_ROUTE_PATTERN.test(route) || SOCIAL_LABEL_PATTERN.test(label)) {
    return result("social", `platform:${platformKey}-social`);
  }
  return result("video", `platform:${platformKey}`);
}

function classifyPixiv(route, label) {
  if (/(?:^|[\/_-])novel(?:s|$|[\/_:?-])/u.test(route)
      || /novel|小说/u.test(label)) {
    return result("article", "platform:pixiv-novel");
  }
  return result("image", "platform:pixiv-image");
}

function classifyDouban(route) {
  if (IMAGE_ROUTE_PATTERN.test(route)) return result("image", "platform:douban-image");
  if (SOCIAL_ROUTE_PATTERN.test(route)
      || /\/(?:group|discussion|replied|replies|topic)(?:\/|$)/u.test(route)) {
    return result("social", "platform:douban-social");
  }
  return result("article", "platform:douban-article");
}

function classifyZhihu(route) {
  if (SOCIAL_ROUTE_PATTERN.test(route)
      || /\/(?:activities|people\/pins|pin)(?:\/|$)/u.test(route)) {
    return result("social", "platform:zhihu-social");
  }
  return result("article", "platform:zhihu-article");
}

function classifyTyplog(channel, route, label) {
  if (IMAGE_LABEL_PATTERN.test(label)) return result("image", "platform:typlog-image");
  const categories = categorySet(channel.f_meta_json?.sourceClassification?.categoryKeys || []);
  if (AUDIO_ROUTE_PATTERN.test(route)
      || AUDIO_LABEL_PATTERN.test(label)
      || categories.has("podcast")) {
    return result("audio", "platform:typlog-audio");
  }
  return result("article", "platform:typlog-article");
}

function classifyGanjingWorld(route) {
  if (/\/channel\/articles(?:\/|$)/u.test(route)) {
    return result("article", "platform:ganjingworld-article");
  }
  if (/\/channel\/(?:shorts|videos)(?:\/|$)/u.test(route)) {
    return result("video", "platform:ganjingworld-video");
  }
  if (/\/channel\/posts(?:\/|$)/u.test(route)) {
    return result("social", "platform:ganjingworld-social");
  }
  return null;
}

function classifyLinkedIn(route) {
  if (/\/jobs(?:\/|$)/u.test(route)) {
    return result("article", "platform:linkedin-jobs");
  }
  if (/\/posts(?:\/|$)/u.test(route)) {
    return result("social", "platform:linkedin-posts");
  }
  return null;
}

function classifyMit(route) {
  if (/\/scratch\/user-comments(?:\/|$)/u.test(route)) {
    return result("social", "platform:mit-comments");
  }
  return result("article", "platform:mit-article");
}

function classifyNewrank(route) {
  if (/\/douyin(?:\/|$)/u.test(route)) {
    return result("video", "platform:newrank-video");
  }
  return result("article", "platform:newrank-article");
}

function classifyOtobanana(route) {
  if (/\/(?:cast|livestream)(?:\/|$)/u.test(route)) {
    return result("audio", "platform:otobanana-audio");
  }
  return result("social", "platform:otobanana-social");
}

function classifyQq(route) {
  if (/\/kg\/reply(?:\/|$)/u.test(route)) {
    return result("social", "platform:qq-karaoke-social");
  }
  if (/\/kg(?:\/|$)/u.test(route)) {
    return result("audio", "platform:qq-karaoke-audio");
  }
  if (/\/pd\/guild(?:\/|$)/u.test(route)) {
    return result("social", "platform:qq-channel-social");
  }
  return result("article", "platform:qq-article");
}

function classifySdo(route, label) {
  if (/\/user-dynamics(?:\/|$)/u.test(route)
      || /\/timeline(?:\/|$)/u.test(route)
      || /用户动态|时间线/u.test(label)) {
    return result("social", "platform:sdo-social");
  }
  return result("article", "platform:sdo-article");
}

function classifyXueqiu(route) {
  if (/\/(?:favorite|stock_comments|timeline|user|user_stock)(?:\/|$)/u.test(route)) {
    return result("social", "platform:xueqiu-social");
  }
  return result("article", "platform:xueqiu-article");
}

function classifyMixedNewsAudioPlatform(platformKey, channel, route) {
  const url = sourceUrl(channel);
  const host = sourceHost(channel);
  if (platformKey === "apple") {
    return /\/podcast(?:\/|$)/u.test(route)
      ? result("audio", "platform:apple-podcast")
      : result("article", "platform:apple-article");
  }
  if (platformKey === "bbc") {
    return /(?:^|\.)podcasts?\./u.test(host) || /\/podcast(?:\/|$)/u.test(route)
      ? result("audio", "platform:bbc-podcast")
      : result("article", "platform:bbc-article");
  }
  if (platformKey === "npr") {
    return /\/podcast\.xml(?:$|[?#])/u.test(url) || /\/podcast(?:\/|$)/u.test(route)
      ? result("audio", "platform:npr-podcast")
      : result("article", "platform:npr-article");
  }
  return null;
}

/**
 * Classifies the recommended workspace view for a subscribable channel.
 * The recommendation describes the channel's primary entry shape, not its topic.
 */
export function classifyRecommendedInspirationType(channel, platform) {
  const explicitType = normalize(channel.f_recommended_inspiration_type);
  if (channel.f_subscription_enabled !== true) {
    return classifyNonSubscriptionChannel(channel, platform, explicitType);
  }
  if (channel.f_meta_json?.recommendedInspirationTypeLocked === true
      && INSPIRATION_TYPES.has(explicitType)) {
    return result(explicitType, "explicit:locked");
  }

  const platformKey = normalize(platform?.f_platform_key);
  const route = routeText(channel);
  const label = labelText(channel);
  const routeCategoryKeys = routeCategories(channel);
  const platform163Type = platformKey === "163" ? classify163(route) : null;
  const mixedNewsAudioType = classifyMixedNewsAudioPlatform(
    platformKey,
    channel,
    route,
  );

  if (platform163Type) return platform163Type;
  if (mixedNewsAudioType) return mixedNewsAudioType;
  if (platformKey === "bilibili") return classifyBilibili(route, label);
  if (platformKey === "youtube") return classifyYoutube(route, label);
  if (platformKey === "pixiv") return classifyPixiv(route, label);
  if (platformKey === "douban") return classifyDouban(route);
  if (platformKey === "zhihu") return classifyZhihu(route);
  if (platformKey === "typlog") return classifyTyplog(channel, route, label);
  if (platformKey === "ganjingworld") {
    return classifyGanjingWorld(route) || result("article", "platform:ganjingworld-article");
  }
  if (platformKey === "linkedin") {
    return classifyLinkedIn(route) || result("article", "platform:linkedin-article");
  }
  if (platformKey === "mit") return classifyMit(route);
  if (platformKey === "newrank") return classifyNewrank(route);
  if (platformKey === "otobanana") return classifyOtobanana(route);
  if (platformKey === "qq") return classifyQq(route);
  if (platformKey === "sdo") return classifySdo(route, label);
  if (platformKey === "xueqiu") return classifyXueqiu(route);
  if (platformKey === "changba") return result("audio", "platform:changba-audio");
  if (platformKey === "cntv") return result("video", "platform:cntv-video");
  if (platformKey === "nio" && /\/nioradio(?:\/|$)/u.test(route)) {
    return result("audio", "platform:nio-radio");
  }
  if (["coolapk"].includes(platformKey)) {
    return result("social", `platform:${platformKey}`);
  }
  if (["jianshu", "jinse", "pingwest", "radio-canada", "rfi", "utgd"].includes(platformKey)) {
    return result("article", `platform:${platformKey}-article`);
  }

  if (SOCIAL_PLATFORM_KEYS.has(platformKey)) {
    return result("social", `platform:${platformKey}`);
  }
  if (VIDEO_PLATFORM_KEYS.has(platformKey)) {
    return classifyVideoPlatform(platformKey, route, label);
  }
  if (AUDIO_PLATFORM_KEYS.has(platformKey)) {
    return result("audio", `platform:${platformKey}`);
  }
  if (IMAGE_PLATFORM_KEYS.has(platformKey)) {
    return result("image", `platform:${platformKey}`);
  }

  if (IMAGE_LABEL_PATTERN.test(label)) return result("image", "label:image");
  if (AUDIO_LABEL_PATTERN.test(label)) return result("audio", "label:audio");
  if (VIDEO_LABEL_PATTERN.test(label)) return result("video", "label:video");
  if (SOCIAL_LABEL_PATTERN.test(label)) return result("social", "label:social");
  if (ARTICLE_LABEL_PATTERN.test(label)) return result("article", "label:article");

  if (AUDIO_ROUTE_PATTERN.test(route)) return result("audio", "route:audio");
  if (ARTICLE_ROUTE_PATTERN.test(route)) return result("article", "route:article");
  if (IMAGE_ROUTE_PATTERN.test(route)) return result("image", "route:image");
  if (VIDEO_ROUTE_PATTERN.test(route)) return result("video", "route:video");
  if (SOCIAL_ROUTE_PATTERN.test(route)) return result("social", "route:social");

  if (["podcast", "audio"].some((key) => routeCategoryKeys.has(key))) {
    return result("audio", "route-category:audio");
  }
  if (["picture", "photo", "photography"].some((key) => routeCategoryKeys.has(key))) {
    return result("image", "route-category:image");
  }
  return result("article", "default:article", "medium");
}
