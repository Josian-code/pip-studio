#!/usr/bin/env python3
"""Shared platform identity rules for hotspot and RSS catalog generation."""

from __future__ import annotations

import html
import re
from urllib.parse import urlsplit


CORE_PLATFORM_NAMES = {
    "acast": "Acast",
    "anchor": "Anchor",
    "apple": "Apple",
    "arxiv": "arXiv",
    "blogger": "Blogger",
    "buzzsprout": "Buzzsprout",
    "castbox": "Castbox",
    "cnblogs": "博客园",
    "csdn": "CSDN",
    "devto": "DEV Community",
    "feed43": "Feed43",
    "feedblitz": "FeedBlitz",
    "feedpress": "FeedPress",
    "fireside": "Fireside",
    "firstory": "Firstory",
    "flashpoint": "Flashpoint",
    "golem": "Golem.de",
    "golemproject-net": "Golem Network",
    "google": "Google",
    "github": "GitHub",
    "github-pages": "GitHub Pages",
    "hackernews": "Hacker News",
    "hbr": "Harvard Business Review",
    "libsyn": "Libsyn",
    "linuxdo": "LINUX DO",
    "lizhi": "荔枝FM",
    "medium": "Medium",
    "mediapart": "Mediapart",
    "megaphone": "Megaphone",
    "microsoft": "Microsoft",
    "mirror": "Mirror",
    "netlify": "Netlify",
    "nytimes": "纽约时报",
    "podbean": "Podbean",
    "podigee": "Podigee",
    "podcaster-de": "podcaster.de",
    "quail": "Quail",
    "reddit": "Reddit",
    "redcircle": "RedCircle",
    "rss-app": "RSS.app",
    "rss-com": "RSS.com",
    "rsshub": "RSSHub",
    "simplecast": "Simplecast",
    "soundcloud": "SoundCloud",
    "soundon": "SoundOn",
    "spotify": "Spotify",
    "substack": "Substack",
    "techpinas": "TechPinas",
    "tingshuitz": "城市停水通知",
    "transistor": "Transistor",
    "twitter": "X (Twitter)",
    "wechat": "微信公众号",
    "wordpress": "WordPress.com",
    "ximalaya": "喜马拉雅",
    "xiaoyuzhou": "小宇宙",
    "youtube": "YouTube",
    "cloudflare-pages": "Cloudflare Pages",
    "vercel": "Vercel",
    "zeit": "ZEIT ONLINE",
    "cnpanda-net": "Panda 安全",
    "usepanda": "Panda",
    "diygod": "DIYGod",
    "both-sides-of-the-table": "Both Sides of the Table",
    "zhubai": "竹白",
    "han-xyz": "有闲",
    "gugusanyuan": "咕咕三原小窝",
}

PLATFORM_KEY_ALIASES = {
    "affordanything-com": "afford-anything",
    "anchor-fm": "anchor",
    "api-substack-com": "substack",
    "appinn-com": "appinn",
    "apple-com": "apple",
    "arstechnica-com": "arstechnica",
    "blog-csdn-net": "csdn",
    "blogger-com": "blogger",
    "blogspot-com": "blogger",
    "bestblogs-dev": "bestblogs",
    "blueskyweb-xyz": "bluesky",
    "bsky-app": "bluesky",
    "buzzsprout-com": "buzzsprout",
    "cnblogs-com": "cnblogs",
    "codinghorror-com": "coding-horror",
    "consequence-net": "consequence",
    "consequenceofsound-net": "consequence",
    "dev-to": "devto",
    "deepmind-google": "deepmind",
    "douban-com": "douban",
    "distill-pub": "distill",
    "feed-appinn-com": "appinn",
    "feed-cnblogs-com": "cnblogs",
    "feeds-acast-com": "acast",
    "feeds-buzzsprout-com": "buzzsprout",
    "feeds-fireside-fm": "fireside",
    "feeds-megaphone-fm": "megaphone",
    "feeds-simplecast-com": "simplecast",
    "feeds-soundcloud-com": "soundcloud",
    "feeds-soundon-fm": "soundon",
    "github-com": "github",
    "grahamcluley-com": "graham-cluley",
    "heimdal-security-blog": "heimdalsecurity",
    "heimdalsecurity-com": "heimdalsecurity",
    "helpnetsecurity-com": "help-net-security",
    "huxiu-com": "huxiu",
    "infoq-com": "infoq",
    "feed-infoq-com": "infoq",
    "flashpoint-intel-com": "flashpoint",
    "flashpoint-io": "flashpoint",
    "jianshu-com": "jianshu",
    "jiandan": "jandan",
    "medium-com": "medium",
    "microsoft-com": "microsoft",
    "mirror-xyz": "mirror",
    "mocehu-cn": "mocehu",
    "mocehu-top": "mocehu",
    "nautil-us": "nautil",
    "news-ycombinator-com": "hackernews",
    "nytimes-com": "nytimes",
    "openai-com": "openai",
    "osxdaily-com": "os-x-daily",
    "paradigm-xyz": "paradigm",
    "picnob": "instagram",
    "oschina-net": "oschina",
    "quail-ink": "quail",
    "reddit-com": "reddit",
    "rss-art19-com": "art19",
    "langchain-com": "langchain",
    "langchain-dev": "langchain",
    "linux-do": "linuxdo",
    "sspai-com": "sspai",
    "substack-com": "substack",
    "harvardbusinessreview": "hbr",
    "diygod-me": "diygod",
    "mediapart-fr": "mediapart",
    "techcrunch-com": "techcrunch",
    "techpinas-philippines-technology-news-tips-and-reviews-blog": "techpinas",
    "zeit-de": "zeit",
    "bothsidesofthetable-com": "both-sides-of-the-table",
    "thedailywtf-com": "the-daily-wtf",
    "thegradient-pub": "thegradient",
    "tencent-news": "qq-news",
    "thepaper-cn": "thepaper",
    "theguardian-com": "guardian",
    "theverge-com": "theverge",
    "wallstreetcn-com": "wallstreetcn",
    "web": "webdev",
    "web-dev": "webdev",
    "wordpress-com": "wordpress",
    "twistoy-cn": "twistoy",
    "twistoy-com": "twistoy",
    "uxmovement-com": "ux-movement",
    "ximalaya-com": "ximalaya",
    "xn-7ct-xyz": "han-xyz",
    "xn-ehqz9kbvaa-wang": "gugusanyuan",
    "xueqiu-com": "xueqiu",
    "youtube-com": "youtube",
    "少数派": "sspai",
    "华尔街见闻": "wallstreetcn",
    "小众软件": "appinn",
    "澎湃新闻": "thepaper",
    "知乎日报": "zhihu-daily",
    "纽约时报": "nytimes",
    "虎嗅": "huxiu",
    "豆瓣": "douban",
    "雪球": "xueqiu",
}

EXACT_HOST_PLATFORMS = {
    "anchor.fm": ("anchor", "Anchor"),
    "api.xgo.ing": ("twitter", "X (Twitter)"),
    "blog.csdn.net": ("csdn", "CSDN"),
    "blog.lilydjwg.me": ("lilydjwg", "依云's Blog"),
    "blog.google": ("google", "Google"),
    "blog.mozilla.org": ("mozilla", "Mozilla"),
    "blogger.com": ("blogger", "Blogger"),
    "cnblogs.com": ("cnblogs", "博客园"),
    "dev.to": ("devto", "DEV Community"),
    "diygod.cc": ("diygod", "DIYGod"),
    "diygod.me": ("diygod", "DIYGod"),
    "feed.cnblogs.com": ("cnblogs", "博客园"),
    "feed.firstory.me": ("firstory", "Firstory"),
    "feed.podbean.com": ("podbean", "Podbean"),
    "feed.xyzfm.space": ("xiaoyuzhou", "小宇宙"),
    "feed43.com": ("feed43", "Feed43"),
    "feedpress.me": ("feedpress", "FeedPress"),
    "feeds.acast.com": ("acast", "Acast"),
    "feeds.bbci.co.uk": ("bbc", "BBC"),
    "feeds.buzzsprout.com": ("buzzsprout", "Buzzsprout"),
    "feeds.captivate.fm": ("captivate", "Captivate"),
    "feeds.feedblitz.com": ("feedblitz", "FeedBlitz"),
    "feeds.fireside.fm": ("fireside", "Fireside"),
    "flashpoint-intel.com": ("flashpoint", "Flashpoint"),
    "flashpoint.io": ("flashpoint", "Flashpoint"),
    "feeds.megaphone.fm": ("megaphone", "Megaphone"),
    "feeds.a.dj.com": ("wsj", "华尔街日报"),
    "feeds.npr.org": ("npr", "NPR"),
    "feeds.redcircle.com": ("redcircle", "RedCircle"),
    "feeds.simplecast.com": ("simplecast", "Simplecast"),
    "feeds.soundcloud.com": ("soundcloud", "SoundCloud"),
    "feeds.soundon.fm": ("soundon", "SoundOn"),
    "feeds.transistor.fm": ("transistor", "Transistor"),
    "fetchrss.com": ("rss-app", "FetchRSS"),
    "github.com": ("github", "GitHub"),
    "github.blog": ("github", "GitHub"),
    "google.com": ("google", "Google"),
    "hnrss.org": ("hackernews", "Hacker News"),
    "hbr.org": ("hbr", "Harvard Business Review"),
    "medium.com": ("medium", "Medium"),
    "magazine.sebastianraschka.com": ("ahead-of-ai", "Ahead of AI"),
    "media.rss.com": ("rss-com", "RSS.com"),
    "mediapart.fr": ("mediapart", "Mediapart"),
    "microsoft.com": ("microsoft", "Microsoft"),
    "mozilla.org": ("mozilla", "Mozilla"),
    "mirror.xyz": ("mirror", "Mirror"),
    "node2.feed43.com": ("feed43", "Feed43"),
    "open.firstory.me": ("firstory", "Firstory"),
    "pinlyu.com": ("pinlyu", "频率"),
    "podcasts.files.bbci.co.uk": ("bbc", "BBC"),
    "quail.ink": ("quail", "Quail"),
    "reddit.com": ("reddit", "Reddit"),
    "roy.wang": ("roy-wang", "ROYWANG"),
    "furaffinity.net": ("furaffinity", "Fur Affinity"),
    "pixiv.net": ("pixiv", "pixiv"),
    "rss.acast.com": ("acast", "Acast"),
    "rss.app": ("rss-app", "RSS.app"),
    "rss.art19.com": ("art19", "ART19"),
    "rss.castbox.fm": ("castbox", "Castbox"),
    "rss.cnn.com": ("cnn", "CNN"),
    "rss.lizhi.fm": ("lizhi", "荔枝FM"),
    "rss.nytimes.com": ("nytimes", "纽约时报"),
    "rsshub.app": ("rsshub", "RSSHub"),
    "simplecast.com": ("simplecast", "Simplecast"),
    "soundon.fm": ("soundon", "SoundOn"),
    "substack.com": ("substack", "Substack"),
    "bothsidesofthetable.com": (
        "both-sides-of-the-table",
        "Both Sides of the Table",
    ),
    "cloudblog.withgoogle.com": ("google", "Google"),
    "cn.wsj.com": ("wsj", "华尔街日报"),
    "kyberturvallisuuskeskus.fi": ("ncsc-fi", "NCSC-FI"),
    "linux.do": ("linuxdo", "LINUX DO"),
    "tech.meituan.com": ("meituan", "美团"),
    "zeit.de": ("zeit", "ZEIT ONLINE"),
    "newsfeed.zeit.de": ("zeit", "ZEIT ONLINE"),
    "typlog.io": ("typlog", "Typlog"),
    "wulu.zone": ("wulu-zone", "Wulu's Blog"),
    "wechat2rss.bestblogs.dev": ("wechat", "微信公众号"),
    "wechat2rss.xlab.app": ("wechat", "微信公众号"),
    "werss.bestblogs.dev": ("wechat", "微信公众号"),
    "wordpress.com": ("wordpress", "WordPress.com"),
    "apple.com": ("apple", "Apple"),
    "aws.amazon.com": ("aws", "AWS"),
    "bing.com": ("bing", "Bing"),
    "facebook.com": ("facebook", "Facebook"),
    "mastodon.social": ("mastodon", "Mastodon"),
    "notion.so": ("notion", "Notion"),
    "tumblr.com": ("tumblr", "Tumblr"),
    "twitch.tv": ("twitch", "Twitch"),
    "yahoo.com": ("yahoo", "Yahoo"),
    "ximalaya.com": ("ximalaya", "喜马拉雅"),
    "xn--7ct.xyz": ("han-xyz", "有闲"),
    "xn--ehqz9kbvaa.wang": ("gugusanyuan", "咕咕三原小窝"),
    "yihui.org": ("yihui", "谢益辉"),
    "youtube.com": ("youtube", "YouTube"),
    "zu1k.com": ("zu1k", "zu1k"),
    "yidianliangdiansandiansidianwudianliudianqidianbadianjiudianshi.com": (
        "yidianliangdiansandiansidianwudianliudianqidianbadianjiudianshi",
        "陆个陆个人博客",
    ),
}

HOST_SUFFIX_PLATFORMS = (
    (".blogspot.com", ("blogger", "Blogger")),
    (".libsyn.com", ("libsyn", "Libsyn")),
    (".medium.com", ("medium", "Medium")),
    (".mirror.xyz", ("mirror", "Mirror")),
    (".podcaster.de", ("podcaster-de", "podcaster.de")),
    (".podigee.io", ("podigee", "Podigee")),
    (".quail.ink", ("quail", "Quail")),
    (".simplecast.com", ("simplecast", "Simplecast")),
    (".substack.com", ("substack", "Substack")),
    (".typlog.io", ("typlog", "Typlog")),
    (".wordpress.com", ("wordpress", "WordPress.com")),
)

STATIC_SITE_HOST_SUFFIXES = (
    ".github.io",
    ".netlify.app",
    ".pages.dev",
    ".vercel.app",
)

STATIC_SITE_PROVIDER_HOSTS = {
    ".github.io": {"github.com", "github.io"},
    ".netlify.app": {"netlify.app", "netlify.com"},
    ".pages.dev": {"cloudflare.com", "pages.dev"},
    ".vercel.app": {"vercel.app", "vercel.com"},
}

TECHNICAL_HOST_PLATFORM_KEYS = {
    "cloudflare-pages",
    "github-pages",
    "netlify",
    "vercel",
}

RSSHUB_HOSTS = {
    "rsshub",
    "rsshub.app",
    "rsshub.bestblogs.dev",
    "rsshub.feeded.xyz",
    "rsshub.pseudoyu.com",
    "rsshub.rssforever.com",
}

GENERIC_SYNDICATION_HOSTS = {
    "feed43.com",
    "feedburner.com",
    "feedpress.me",
    "feeds.feedburner.com",
    "feeds2.feedburner.com",
    "feeds.feedblitz.com",
    "fetchrss.com",
    "feedx.net",
    "node2.feed43.com",
    "plink.anyfeeder.com",
    "rss.app",
}

COMMON_SUBDOMAINS = {
    "api",
    "blog",
    "blogs",
    "feed",
    "feeds",
    "m",
    "media",
    "news",
    "podcast",
    "podcasts",
    "rss",
    "www",
}

GENERIC_PLATFORM_NAMES = {
    "",
    "all",
    "all posts",
    "blog",
    "browse",
    "category",
    "channel",
    "classification",
    "feed",
    "global",
    "home",
    "latest",
    "list",
    "news",
    "posts",
    "rss",
    "site",
    "tag",
    "tags",
    "unknown",
    "user",
    "全部",
    "作者",
    "分类",
    "列表",
    "栏目",
    "标签",
    "通用",
    "首页",
    "主页",
    "专题",
    "新闻",
    "文章",
    "最新",
    "最新发表",
    "ニュース",
    "未命名频道",
    "未记录",
}

COMPOUND_SUFFIXES = {
    "ac.cn",
    "ac.jp",
    "ac.uk",
    "co.jp",
    "co.id",
    "co.il",
    "co.in",
    "co.ke",
    "co.kr",
    "co.nz",
    "co.th",
    "co.uk",
    "co.za",
    "com.au",
    "com.ar",
    "com.br",
    "com.cn",
    "com.co",
    "com.hk",
    "com.my",
    "com.mx",
    "com.ng",
    "com.ph",
    "com.pk",
    "com.sg",
    "com.tr",
    "com.tw",
    "com.ua",
    "com.vn",
    "edu.au",
    "edu.cn",
    "edu.hk",
    "edu.sg",
    "edu.tw",
    "gov.cn",
    "gov.hk",
    "gov.tw",
    "idv.tw",
    "net.cn",
    "net.tw",
    "org.cn",
    "org.tw",
    "org.uk",
}


def compact(value: object) -> str:
    return html.unescape(str(value or "")).strip()


def slug(value: str) -> str:
    normalized = re.sub(
        r"[^a-z0-9\u4e00-\u9fff]+",
        "-",
        compact(value).lower(),
    ).strip("-")
    return normalized[:96] or "unknown"


def normalize_platform_key(value: str, aliases: dict[str, str] | None = None) -> str:
    key = slug(value)
    merged_aliases = PLATFORM_KEY_ALIASES
    if aliases:
        key = aliases.get(key, key)
    return merged_aliases.get(key, key)


def canonicalize_known_platform_key(
    value: str,
    known_names: dict[str, str],
) -> str:
    key = normalize_platform_key(value)
    if key in known_names:
        return key
    suffixes = (
        "-com-cn",
        "-com-hk",
        "-com-tw",
        "-com-au",
        "-co-uk",
        "-org-uk",
        "-com",
        "-org",
        "-net",
        "-io",
        "-cn",
    )
    for suffix in suffixes:
        if key.endswith(suffix):
            candidate = key[: -len(suffix)]
            if candidate in known_names:
                return candidate
    return key


def normalize_host(value: str) -> str:
    host = compact(value).lower().split("@")[-1].split(":")[0]
    return host.removeprefix("www.")


def host_platform(host: str) -> tuple[str, str] | None:
    normalized = normalize_host(host)
    direct = EXACT_HOST_PLATFORMS.get(normalized)
    if direct:
        return direct
    for suffix, platform in HOST_SUFFIX_PLATFORMS:
        if normalized.endswith(suffix):
            return platform
    return None


def is_rsshub_host(host: str) -> bool:
    normalized = normalize_host(host)
    return normalized in RSSHUB_HOSTS or normalized.startswith("rsshub.")


def is_static_site_host(host: str) -> bool:
    normalized = normalize_host(host)
    return any(
        normalized.endswith(suffix)
        for suffix in STATIC_SITE_HOST_SUFFIXES
    )


def static_site_identity(
    host: str,
    title: str,
    known_names: dict[str, str],
) -> tuple[str, str]:
    normalized_host = normalize_host(host)
    suffix = next(
        suffix
        for suffix in STATIC_SITE_HOST_SUFFIXES
        if normalized_host.endswith(suffix)
    )
    site_slug = normalized_host[: -len(suffix)].rstrip(".").split(".")[-1]
    known = match_known_platform_name(title, known_names)
    if known:
        return known
    cleaned_title = clean_platform_name(title)
    platform_name = (
        cleaned_title
        if cleaned_title
        and not is_dirty_platform_name(cleaned_title)
        and cleaned_title.lower() not in GENERIC_PLATFORM_NAMES
        and not cleaned_title.startswith(("./", "/"))
        else site_slug
    )
    platform_key = normalize_platform_key(
        f"{site_slug}-{suffix.removeprefix('.').replace('.', '-')}"
    )
    return platform_key, platform_name


def is_generic_syndication_host(host: str) -> bool:
    normalized = normalize_host(host)
    return (
        normalized in GENERIC_SYNDICATION_HOSTS
        or normalized.endswith(".feedburner.com")
    )


def registrable_host(host: str) -> str:
    normalized = normalize_host(host)
    labels = [label for label in normalized.split(".") if label]
    while len(labels) > 2 and labels[0] in COMMON_SUBDOMAINS:
        labels.pop(0)
    if len(labels) <= 2:
        return ".".join(labels)
    suffix = ".".join(labels[-2:])
    if suffix in COMPOUND_SUFFIXES and len(labels) >= 3:
        return ".".join(labels[-3:])
    return ".".join(labels[-2:])


def platform_key_from_host(host: str) -> str:
    return normalize_platform_key(registrable_host(host))


def clean_platform_name(value: str) -> str:
    name = compact(value)
    name = re.sub(r"^#{1,6}\s*", "", name)
    name = re.sub(r"https?://\S+", "", name)
    name = re.sub(r"\s+", " ", name).strip(" -|:：;；")
    name = re.sub(
        r"\s*(?:[-|:：]\s*)?(?:official\s+)?(?:rss|atom)(?:\s+feed)?$",
        "",
        name,
        flags=re.IGNORECASE,
    ).strip(" -|:：;；")
    name = re.sub(
        r"\s*(?:[-|:：]\s*)?(?:feed|bridge|site)$",
        "",
        name,
        flags=re.IGNORECASE,
    ).strip(" -|:：;；")
    pieces = [
        piece.strip(" -|:：;；")
        for piece in re.split(
            r"\s+(?:\|\||::|--)\s+|\s+[|—–-]\s+|\s*[:：]\s+",
            name,
        )
        if piece.strip(" -|:：;；")
    ]
    generic_piece_prefixes = (
        "articles",
        "blog archive",
        "comments on",
        "cybercrime",
        "engineering",
        "environment + energy",
        "featured posts",
        "firefox archives",
        "latest",
        "latest content",
        "latest news",
        "latest stories",
        "news",
        "podcast",
        "rss",
        "rss feed",
        "section page",
        "sports",
        "stories archives",
        "technical posts archives",
    )
    if len(pieces) > 1:
        preferred = next(
            (
                piece
                for piece in pieces
                if 2 <= len(piece) <= 48
                and not piece.lower().startswith(generic_piece_prefixes)
                and piece.lower() not in GENERIC_PLATFORM_NAMES
            ),
            "",
        )
        if preferred:
            name = preferred
    if len(name) > 48:
        sentence = re.split(r"[。.!?！？]\s+", name, maxsplit=1)[0].strip()
        if 2 <= len(sentence) <= 48:
            name = sentence
    return name


def is_dirty_platform_name(value: str) -> bool:
    name = compact(value)
    if name.lower() in GENERIC_PLATFORM_NAMES:
        return True
    if len(name) > 72 or "\n" in name:
        return True
    if re.search(r"https?://|www\.|\.xml\b|\.atom\b", name, re.IGNORECASE):
        return True
    return False


def match_known_platform_name(
    value: str,
    known_names: dict[str, str],
) -> tuple[str, str] | None:
    cleaned = clean_platform_name(value)
    normalized = re.sub(r"[^a-z0-9\u4e00-\u9fff]+", "", cleaned.lower())
    if len(normalized) < 2:
        return None
    matches = []
    for key, name in known_names.items():
        candidate = re.sub(r"[^a-z0-9\u4e00-\u9fff]+", "", name.lower())
        if len(candidate) < 3:
            continue
        if normalized == candidate:
            matches.append((3, len(candidate), normalize_platform_key(key), name))
        elif candidate in normalized:
            matches.append((2, len(candidate), normalize_platform_key(key), name))
        elif normalized in candidate and len(normalized) >= 4:
            matches.append((1, len(normalized), normalize_platform_key(key), name))
    if not matches:
        return None
    _, _, key, name = max(matches)
    return key, name


def derive_platform_name(host: str, title: str) -> str:
    normalized_host = registrable_host(host)
    cleaned = clean_platform_name(title)
    domain_label = normalized_host.split(".")[0]
    normalized_title = re.sub(
        r"[^a-z0-9\u4e00-\u9fff]+",
        "",
        cleaned.lower(),
    )
    normalized_label = re.sub(r"[^a-z0-9]+", "", domain_label.lower())
    if (
        cleaned
        and not is_dirty_platform_name(cleaned)
        and len(cleaned) <= 48
        and len(normalized_label) >= 3
        and (
            normalized_label in normalized_title
            or (
                len(normalized_title) >= 4
                and normalized_title in normalized_label
            )
        )
    ):
        return cleaned
    return normalized_host or cleaned or "unknown"


def canonical_platform_name(
    platform_key: str,
    names: list[str],
    known_names: dict[str, str],
) -> str:
    key = normalize_platform_key(platform_key)
    if key in known_names:
        return known_names[key]
    if key in CORE_PLATFORM_NAMES:
        return CORE_PLATFORM_NAMES[key]
    candidates = [
        clean_platform_name(name)
        for name in names
        if clean_platform_name(name)
        and not is_dirty_platform_name(clean_platform_name(name))
    ]
    candidates = [
        name
        for name in candidates
        if name.lower() not in GENERIC_PLATFORM_NAMES
    ]
    if not candidates:
        return key
    candidates.sort(
        key=lambda name: (
            bool(
                re.fullmatch(
                    r"[a-z0-9.-]+\.(?:com|org|net|io|fm|dev|app|xyz|top|site|cn|co\.uk)",
                    name,
                    re.IGNORECASE,
                )
            ),
            bool(re.search(r"\b(?:rss|feed|bridge)\b", name, re.IGNORECASE)),
            len(name),
            name.lower(),
        )
    )
    return candidates[0]


def infer_platform_identity(
    feed_url: str,
    homepage_url: str,
    title: str,
    existing_key: str,
    existing_name: str,
    known_names: dict[str, str],
) -> tuple[str, str]:
    normalized_feed_url = compact(feed_url)
    if re.fullmatch(
        r"(?:www\.)?[a-z0-9.-]+\.[a-z]{2,}(?:/.*)?",
        normalized_feed_url,
        re.IGNORECASE,
    ):
        normalized_feed_url = f"https://{normalized_feed_url}"
    normalized_homepage_url = compact(homepage_url)
    if re.fullmatch(
        r"(?:www\.)?[a-z0-9.-]+\.[a-z]{2,}(?:/.*)?",
        normalized_homepage_url,
        re.IGNORECASE,
    ):
        normalized_homepage_url = f"https://{normalized_homepage_url}"
    feed_parts = urlsplit(normalized_feed_url)
    home_parts = urlsplit(normalized_homepage_url)
    feed_host = normalize_host(feed_parts.netloc)
    home_host = normalize_host(home_parts.netloc)
    path_segments = [segment for segment in feed_parts.path.split("/") if segment]

    if feed_host == "api.xgo.ing" and feed_parts.path.startswith("/rss/user/"):
        return "twitter", "X (Twitter)"
    if feed_host in {
        "wechat2rss.bestblogs.dev",
        "wechat2rss.xlab.app",
        "werss.bestblogs.dev",
    }:
        return "wechat", "微信公众号"
    if feed_host == "plink.anyfeeder.com" and path_segments:
        route_key = canonicalize_known_platform_key(
            path_segments[0],
            known_names,
        )
        if route_key in {"weixin", "wechat"}:
            return "wechat", "微信公众号"
        if route_key in known_names:
            return route_key, known_names[route_key]
        known = match_known_platform_name(title, known_names)
        if known:
            return known
        return route_key, clean_platform_name(title) or route_key
    if is_rsshub_host(feed_host):
        route_key = canonicalize_known_platform_key(
            path_segments[0] if path_segments else existing_key or title,
            known_names,
        )
        if route_key in known_names or route_key in CORE_PLATFORM_NAMES:
            return route_key, known_names.get(
                route_key,
                CORE_PLATFORM_NAMES.get(route_key, route_key),
            )
        known = match_known_platform_name(title, known_names)
        if known:
            return known
        cleaned_title = clean_platform_name(title)
        return route_key, (
            cleaned_title
            if cleaned_title and not is_dirty_platform_name(cleaned_title)
            else route_key
        )

    if is_static_site_host(feed_host):
        static_suffix = next(
            suffix
            for suffix in STATIC_SITE_HOST_SUFFIXES
            if feed_host.endswith(suffix)
        )
        if (
            home_host
            and home_host != feed_host
            and not is_static_site_host(home_host)
            and not is_generic_syndication_host(home_host)
            and registrable_host(home_host)
            not in STATIC_SITE_PROVIDER_HOSTS[static_suffix]
        ):
            home_platform = host_platform(home_host)
            if home_platform:
                return home_platform
            home_key = canonicalize_known_platform_key(
                platform_key_from_host(home_host),
                known_names,
            )
            return home_key, known_names.get(
                home_key,
                derive_platform_name(home_host, title),
            )
        normalized_existing_key = canonicalize_known_platform_key(
            existing_key,
            known_names,
        )
        if (
            normalized_existing_key
            and normalized_existing_key != "unknown"
            and normalized_existing_key not in TECHNICAL_HOST_PLATFORM_KEYS
        ):
            return normalized_existing_key, known_names.get(
                normalized_existing_key,
                clean_platform_name(existing_name or title)
                or normalized_existing_key,
            )
        return static_site_identity(feed_host, title, known_names)

    feed_platform = host_platform(feed_host)
    if feed_platform and not is_generic_syndication_host(feed_host):
        return feed_platform

    normalized_existing_key = canonicalize_known_platform_key(
        existing_key,
        known_names,
    )
    if normalized_existing_key in known_names:
        return normalized_existing_key, known_names[normalized_existing_key]

    if is_generic_syndication_host(feed_host):
        if home_host and not is_generic_syndication_host(home_host):
            home_platform = host_platform(home_host)
            if home_platform:
                return home_platform
            home_key = canonicalize_known_platform_key(
                platform_key_from_host(home_host),
                known_names,
            )
            return home_key, known_names.get(
                home_key,
                derive_platform_name(home_host, title),
            )
        known = match_known_platform_name(title, known_names)
        if known:
            return known
        cleaned_title = clean_platform_name(title)
        key = canonicalize_known_platform_key(
            existing_key or cleaned_title,
            known_names,
        )
        return key, known_names.get(
            key,
            cleaned_title if not is_dirty_platform_name(cleaned_title) else key,
        )

    if home_host:
        home_platform = host_platform(home_host)
        if home_platform:
            return home_platform
    selected_host = home_host or feed_host
    if selected_host:
        key = canonicalize_known_platform_key(
            platform_key_from_host(selected_host),
            known_names,
        )
        return key, known_names.get(
            key,
            derive_platform_name(selected_host, existing_name or title),
        )

    key = canonicalize_known_platform_key(
        existing_key or title,
        known_names,
    )
    return key, known_names.get(
        key,
        CORE_PLATFORM_NAMES.get(
            key,
            clean_platform_name(existing_name or title) or key,
        ),
    )
