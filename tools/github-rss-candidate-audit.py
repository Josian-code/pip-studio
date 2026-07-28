#!/usr/bin/env python3
"""Extract and deduplicate fixed RSS feed candidates from audited GitHub projects."""

from __future__ import annotations

import argparse
import csv
import html
import json
import os
import re
import xml.etree.ElementTree as ET
from collections import defaultdict
from pathlib import Path
from urllib.parse import parse_qsl, urlencode, urlsplit

from hotspot_platform_normalization import (
    CORE_PLATFORM_NAMES,
    TECHNICAL_HOST_PLATFORM_KEYS,
    canonical_platform_name,
    infer_platform_identity,
    is_dirty_platform_name,
    normalize_platform_key,
)


REPO_ROOT = Path(__file__).resolve().parents[1]
DATA_DIR = Path(
    os.environ.get(
        "HOTSPOT_REFERENCE_DATA_DIR",
        REPO_ROOT / "tools/.cache/hotspot-reference-coverage",
    )
)
DEFAULT_SOURCE_ROOT = Path("/tmp/github-rss-audit")

PROJECTS = [
    {
        "repo": "plenaryapp/awesome-rss-feeds",
        "kind": "全球分类 OPML",
        "value": "国家、语言和主题分类的固定 Feed 目录",
        "source": "awesome-rss-feeds-master",
        "parser": "plenary",
        "priority": "高",
    },
    {
        "repo": "saveweb/rss-list",
        "kind": "中文 RSS 集合",
        "value": "中文独立博客、播客和 Newsletter 发布版 OPML",
        "source": "saveweb-All.opml.xml",
        "parser": "opml",
        "priority": "高",
    },
    {
        "repo": "timqian/chinese-independent-blogs",
        "kind": "中文博客 OPML",
        "value": "中文独立博客固定 Feed",
        "source": "chinese-independent-blogs-master/feed.opml",
        "parser": "opml",
        "priority": "高",
    },
    {
        "repo": "zhengjim/Chinese-Security-RSS",
        "kind": "中文安全 OPML",
        "value": "中文网络安全媒体、博客和公众号 Feed",
        "source": "Chinese-Security-RSS-master/Chinese-Security-RSS.opml",
        "parser": "opml",
        "priority": "高",
    },
    {
        "repo": "superleeyom/my-feed-OPML",
        "kind": "中文技术 OPML",
        "value": "技术博客和 Newsletter 精选 Feed",
        "source": "my-feed-OPML-master/feed.opml",
        "parser": "opml",
        "priority": "中",
    },
    {
        "repo": "impressivewebs/frontend-feeds",
        "kind": "前端专项 OPML",
        "value": "前端开发博客固定 Feed",
        "source": "frontend-feeds-master/frontend-feeds.opml",
        "parser": "opml",
        "priority": "中",
    },
    {
        "repo": "simevidas/web-dev-feeds",
        "kind": "Web 开发 OPML",
        "value": "Web 开发技术 Feed 大目录",
        "source": "web-dev-feeds-master/feeds.opml",
        "parser": "opml",
        "priority": "中",
    },
    {
        "repo": "chainfeeds/RSSAggregatorforWeb3",
        "kind": "Web3 专项 OPML",
        "value": "Web3、区块链和加密行业 Feed",
        "source": "RSSAggregatorforWeb3-main/RAW.opml",
        "parser": "opml",
        "priority": "中",
    },
    {
        "repo": "weekend-project-space/top-rss-list",
        "kind": "中文热门 RSS",
        "value": "按订阅热度整理的中文固定 Feed",
        "source": "top-rss-list-main/README.md",
        "parser": "markdown",
        "priority": "高",
    },
    {
        "repo": "alaskasquirrel/Email-newsletter-RSS",
        "kind": "Newsletter 目录",
        "value": "Newsletter 固定 Feed 和发现入口",
        "source": "Email-newsletter-RSS-main/README.md",
        "parser": "markdown",
        "priority": "中",
    },
    {
        "repo": "tuan3w/awesome-tech-rss",
        "kind": "技术与创业 OPML",
        "value": "创业、科技、产品和工程博客 Feed",
        "source": "awesome-tech-rss-main/feeds.opml",
        "parser": "opml",
        "priority": "高",
    },
    {
        "repo": "zer0yu/CyberSecurityRSS",
        "kind": "安全专项 OPML",
        "value": "安全研究、漏洞、攻防和安全媒体 Feed",
        "source": "CyberSecurityRSS-master/CyberSecurityRSS.opml",
        "parser": "opml",
        "priority": "高",
    },
    {
        "repo": "phretor/infosec-opml",
        "kind": "安全专项 OPML",
        "value": "安全告警、漏洞、研究和媒体分类 Feed",
        "source": "infosec-opml-main/feeds.xml",
        "parser": "opml",
        "priority": "高",
    },
    {
        "repo": "Martinviv/rss-sources",
        "kind": "全球分类 Feed",
        "value": "国家和主题分类的结构化 JSON Feed 目录",
        "source": "rss-sources-main",
        "parser": "json-directory",
        "priority": "高",
    },
    {
        "repo": "EngineeringKiosk/GermanTechPodcasts",
        "kind": "播客专项目录",
        "value": "德语技术播客固定 Feed，并区分活跃和归档",
        "source": "GermanTechPodcasts-README.md",
        "parser": "german-podcasts",
        "priority": "中",
    },
    {
        "repo": "alaskasquirrel/Chinese-Podcasts",
        "kind": "中文播客目录",
        "value": "中文播客和音频频道 Feed",
        "source": "Chinese-Podcasts-master/README.md",
        "parser": "chinese-podcasts",
        "priority": "高",
    },
    {
        "repo": "vishalshar/awesome_ML_AI_RSS_feed",
        "kind": "AI/ML 专项 OPML",
        "value": "机器学习、人工智能和研究 Feed",
        "source": "awesome_ML_AI_RSS_feed-master/feed.opml",
        "parser": "opml",
        "priority": "中",
    },
    {
        "repo": "JackyST0/awesome-rsshub-routes",
        "kind": "中文精选 Feed",
        "value": "AI、技术社区、媒体、安全、设计和官方博客 Feed，附上游健康检查",
        "source": "awesome-rsshub-routes-feeds.opml",
        "parser": "checked-opml",
        "priority": "高",
    },
    {
        "repo": "RSS-Renaissance/awesome-blogCN-feeds",
        "kind": "中文独立博客 OPML",
        "value": "优质中文独立博客固定 Feed",
        "source": "awesome-blogCN-feeds-master/feedlist.opml",
        "parser": "opml",
        "priority": "中",
    },
    {
        "repo": "Han0nly/SecurityRSS",
        "kind": "安全专项 OPML",
        "value": "网络安全固定 Feed，项目较旧，仅作为低优先级补充",
        "source": "SecurityRSS-master/SecureRss.opml",
        "parser": "opml",
        "priority": "低",
    },
    {
        "repo": "ginobefun/BestBlogs",
        "kind": "高质量技术内容 OPML",
        "value": "编程、AI、产品、播客、视频和社交来源",
        "source": "BestBlogs_RSS_ALL.opml",
        "parser": "opml",
        "priority": "高",
    },
    {
        "repo": "zhaoolee/garss",
        "kind": "中文精选 OPML",
        "value": "中文资讯、技术博客和 RSSHub 实例频道",
        "source": "garss-subscriptions-v2.opml",
        "parser": "opml",
        "priority": "中",
    },
    {
        "repo": "rachelos/we-mp-rss",
        "kind": "动态转换器",
        "value": "微信公众号转 RSS",
        "source": "we-mp-rss-main",
        "parser": "capability",
        "priority": "高",
    },
    {
        "repo": "johnwarne/upvote-rss",
        "kind": "动态转换器",
        "value": "Reddit、Hacker News、Lemmy、Lobsters、PieFed、Mbin 和 GitHub 聚合",
        "source": "upvote-rss-main",
        "parser": "capability",
        "priority": "中",
    },
    {
        "repo": "stefansundin/rssbox",
        "kind": "动态转换器",
        "value": "YouTube、Vimeo、SoundCloud、Mixcloud、Dailymotion 和 Instagram 转换",
        "source": "rssbox-master",
        "parser": "capability",
        "priority": "中",
    },
    {
        "repo": "mxpv/podsync",
        "kind": "动态转换器",
        "value": "YouTube 和 Vimeo 转播客 Feed",
        "source": "podsync-main",
        "parser": "capability",
        "priority": "中",
    },
    {
        "repo": "lilydjwg/morerssplz",
        "kind": "动态转换器",
        "value": "知乎专栏、知乎动态和 V2EX 评论转 RSS",
        "source": "morerssplz-master",
        "parser": "capability",
        "priority": "中",
    },
    {
        "repo": "wezm/rsspls",
        "kind": "通用转换器",
        "value": "使用 CSS 规则把普通网页转为 RSS",
        "source": "rsspls-main",
        "parser": "capability",
        "priority": "中",
    },
    {
        "repo": "Olshansk/rss-feeds",
        "kind": "固定 Feed 生成器",
        "value": "对 AI 和科技网站定时生成固定 Feed",
        "source": "rss-feeds-main",
        "parser": "capability",
        "priority": "中",
    },
    {
        "repo": "eikowagenknecht/lootscraper",
        "kind": "垂直 Feed 生成器",
        "value": "Steam、Epic、Amazon、GOG、Humble 和 itch.io 免费游戏 Feed",
        "source": "lootscraper-main",
        "parser": "capability",
        "priority": "中",
    },
    {
        "repo": "mshibanami/GitHubTrendingRSS",
        "kind": "榜单 Feed 生成器",
        "value": "GitHub Trending 多语言、多周期 Feed",
        "source": "GitHubTrendingRSS-master",
        "parser": "capability",
        "priority": "中",
    },
]

DISABLED_CATEGORY_PATTERNS = (
    "rss出错",
    "墓场轨道",
    "不再提供rss",
    "ssl出错",
    "失效",
    "停止更新",
    "dead",
    "invalid",
    "error",
)

RSSHUB_HOST_PATTERNS = (
    "rsshub.app",
    "rsshub.rssforever.com",
    "rsshub.bestblogs.dev",
    "rsshub.pseudoyu.com",
    "rsshub.feeded.xyz",
)

SYNDICATION_HOSTS = {
    "feeds.feedburner.com",
    "feeds2.feedburner.com",
    "feedburner.com",
    "anchor.fm",
    "feeds.soundcloud.com",
    "feed.podbean.com",
    "feeds.buzzsprout.com",
    "feeds.transistor.fm",
    "feeds.redcircle.com",
    "substack.com",
    "plink.anyfeeder.com",
    "feed43.com",
    "node2.feed43.com",
    "wechat2rss.xlab.app",
    "werss.bestblogs.dev",
}

PLATFORM_NAME_OVERRIDES = {
    **CORE_PLATFORM_NAMES,
    "36kr": "36氪",
    "bilibili": "哔哩哔哩",
    "coolapk": "酷安",
    "douban": "豆瓣",
    "douyin": "抖音",
    "github": "GitHub",
    "ithome": "IT之家",
    "juejin": "稀土掘金",
    "manong-weekly": "码农周刊",
    "telegram": "Telegram",
    "twitter": "X (Twitter)",
    "wechat": "微信公众号",
    "weibo": "微博",
    "xiaohongshu": "小红书",
    "ximalaya": "喜马拉雅",
    "youtube": "YouTube",
    "zhihu": "知乎",
}

PLATFORM_KEY_ALIASES = {
    "36氪": "36kr",
    "哔哩哔哩": "bilibili",
    "抖音": "douyin",
    "微博": "weibo",
    "喜马拉雅": "ximalaya",
    "小红书": "xiaohongshu",
    "知乎": "zhihu",
}


def load_current_platform_names() -> dict[str, str]:
    path = DATA_DIR / "current-platform-coverage.json"
    if not path.is_file():
        return {}
    rows = json.loads(path.read_text(encoding="utf-8"))
    return {
        normalize_platform_key(
            row.get("platformKey", ""),
            PLATFORM_KEY_ALIASES,
        ): str(row.get("platformName") or "").strip()
        for row in rows
        if row.get("platformKey") and row.get("platformName")
    }


PLATFORM_NAME_OVERRIDES = {
    **load_current_platform_names(),
    **PLATFORM_NAME_OVERRIDES,
}

HIGH_PRIORITY_CHANNEL_PROJECTS = {
    "JackyST0/awesome-rsshub-routes",
    "ginobefun/BestBlogs",
    "weekend-project-space/top-rss-list",
}

METADATA_FILENAMES = {
    "tuan3w/awesome-tech-rss": "meta-awesome-tech-rss.json",
    "zer0yu/CyberSecurityRSS": "meta-CyberSecurityRSS.json",
    "phretor/infosec-opml": "meta-infosec-opml.json",
    "Martinviv/rss-sources": "meta-rss-sources.json",
    "EngineeringKiosk/GermanTechPodcasts": "meta-GermanTechPodcasts.json",
    "alaskasquirrel/Chinese-Podcasts": "meta-Chinese-Podcasts.json",
    "vishalshar/awesome_ML_AI_RSS_feed": "meta-awesome-ml-ai-rss.json",
    "JackyST0/awesome-rsshub-routes": "meta-awesome-rsshub-routes.json",
    "RSS-Renaissance/awesome-blogCN-feeds": "meta-awesome-blogCN-feeds.json",
    "Han0nly/SecurityRSS": "meta-Han0nly-SecurityRSS.json",
    "ginobefun/BestBlogs": "meta-ginobefun-BestBlogs.json",
    "zhaoolee/garss": "meta-zhaoolee-garss.json",
}


def compact(value: object) -> str:
    return html.unescape(str(value or "")).strip()


def normalize_feed_url(value: str) -> str:
    value = html.unescape(compact(value)).replace("&amp;", "&")
    if not value.startswith(("http://", "https://")):
        return ""
    try:
        parts = urlsplit(value)
    except ValueError:
        return ""
    if not parts.netloc:
        return ""
    host = parts.netloc.lower()
    if host.startswith("www."):
        host = host[4:]
    path = re.sub(r"/+", "/", parts.path or "/")
    query = [
        (key, val)
        for key, val in parse_qsl(parts.query, keep_blank_values=True)
        if not key.lower().startswith("utm_")
        and key.lower() not in {"code", "spm", "from", "source"}
    ]
    query_text = urlencode(sorted(query), doseq=True)
    normalized = f"https://{host}{path}"
    if query_text:
        normalized += f"?{query_text}"
    return normalized


def feed_identity(value: str) -> str:
    normalized = normalize_feed_url(value)
    if not normalized:
        return ""
    parts = urlsplit(normalized)
    host = parts.netloc.lower()
    path = (parts.path.rstrip("/") or "/").lower()
    query = f"?{parts.query.lower()}" if parts.query else ""
    if host in RSSHUB_HOST_PATTERNS or host.startswith("rsshub."):
        return f"route:{path}{query}"
    return f"url:{host}{path}{query}"


def looks_like_feed_url(value: str) -> bool:
    normalized = normalize_feed_url(value)
    if not normalized:
        return False
    parts = urlsplit(normalized)
    host = parts.netloc.lower()
    path_text = f"{host}{parts.path}".lower()
    if host in {"api.star-history.com", "raw.githubusercontent.com"}:
        return False
    if any(host in parts.netloc.lower() for host in RSSHUB_HOST_PATTERNS):
        return True
    if re.search(r"(^|[./?=_-])(rss|atom|feed|feeds|podcast)([./?=&_-]|$)", path_text):
        return True
    if parts.path.lower().endswith((".xml", ".rss", ".atom", ".rdf")):
        return True
    query = dict(parse_qsl(parts.query, keep_blank_values=True))
    if any(
        key.lower() in {"feed", "format", "output", "type"}
        and re.search(r"rss|atom|xml|feed", value, re.I)
        for key, value in query.items()
    ):
        return True
    if parts.netloc.lower() in {
        "hnrss.org",
        "news.ycombinator.com",
        "rss.nytimes.com",
        "rss.arxiv.org",
    }:
        return True
    return False


def read_existing_identities() -> set[str]:
    path = DATA_DIR / "rss-channels-reviewed.csv"
    identities: set[str] = set()
    with path.open(encoding="utf-8-sig", newline="") as handle:
        for row in csv.DictReader(handle):
            key = compact(row.get("RSS渠道Key"))
            if key.startswith("/"):
                identities.add(f"route:{key.lower().rstrip('/') or '/'}")
            for value in compact(row.get("Route或Feed URL")).split("|"):
                value = value.strip()
                if value.startswith("/"):
                    identities.add(f"route:{value.lower().rstrip('/') or '/'}")
                identity = feed_identity(value)
                if identity:
                    identities.add(identity)
    return identities


def xml_root(path: Path) -> ET.Element:
    text = path.read_text(encoding="utf-8-sig", errors="ignore")
    text = re.sub(r"&(?!#?[a-zA-Z0-9]+;)", "&amp;", text)
    return ET.fromstring(text)


def parse_opml(path: Path, project: dict) -> list[dict]:
    try:
        root = xml_root(path)
    except ET.ParseError:
        return parse_opml_fallback(path, project)

    rows: list[dict] = []

    def walk(node: ET.Element, ancestors: list[str]):
        for child in list(node):
            if child.tag.lower().endswith("outline"):
                attrs = {key.lower(): compact(value) for key, value in child.attrib.items()}
                title = attrs.get("title") or attrs.get("text") or "未命名频道"
                feed_url = attrs.get("xmlurl") or attrs.get("url")
                homepage_url = attrs.get("htmlurl")
                if feed_url and normalize_feed_url(feed_url):
                    rows.append(
                        make_feed(
                            project,
                            title,
                            feed_url,
                            homepage_url,
                            ancestors,
                            str(path),
                        )
                    )
                else:
                    walk(child, ancestors + ([title] if title else []))
            else:
                walk(child, ancestors)

    walk(root, [])
    return rows


def parse_opml_fallback(path: Path, project: dict) -> list[dict]:
    text = path.read_text(encoding="utf-8-sig", errors="ignore")
    rows = []
    for tag in re.findall(r"<outline\b[^>]*>", text, re.I):
        attrs = {
            key.lower(): html.unescape(value)
            for key, _, value in re.findall(
                r"([:\w-]+)\s*=\s*([\"'])(.*?)\2",
                tag,
                re.S,
            )
        }
        feed_url = attrs.get("xmlurl") or attrs.get("url")
        if not feed_url or not normalize_feed_url(feed_url):
            continue
        rows.append(
            make_feed(
                project,
                attrs.get("title") or attrs.get("text") or "未命名频道",
                feed_url,
                attrs.get("htmlurl", ""),
                [],
                str(path),
            )
        )
    return rows


def parse_plenary(path: Path, project: dict) -> list[dict]:
    rows = []
    for opml_path in sorted((path / "recommended/with_category").glob("*.opml")):
        for row in parse_opml(opml_path, project):
            row["categories"].insert(0, opml_path.stem)
            rows.append(row)
    for opml_path in sorted((path / "countries/with_category").glob("*.opml")):
        for row in parse_opml(opml_path, project):
            row["categories"].insert(0, opml_path.stem)
            rows.append(row)
    return rows


def parse_json_directory(path: Path, project: dict) -> list[dict]:
    rows = []
    for directory_name in ("recommended", "countries"):
        for json_path in sorted((path / directory_name).glob("*.json")):
            try:
                payload = json.loads(json_path.read_text(encoding="utf-8-sig"))
            except (OSError, json.JSONDecodeError):
                continue
            category = compact(payload.get("title")) or json_path.stem
            for feed in payload.get("feeds", []):
                feed_url = compact(feed.get("url"))
                if not normalize_feed_url(feed_url):
                    continue
                rows.append(
                    make_feed(
                        project,
                        compact(feed.get("title") or feed.get("text")) or "未命名频道",
                        feed_url,
                        "",
                        [category],
                        str(json_path),
                        compact(feed.get("description")),
                    )
                )
    return rows


def markdown_links(text: str) -> list[tuple[str, str]]:
    return [
        (re.sub(r"<[^>]+>", "", compact(label)), compact(url))
        for label, url in re.findall(r"(?<!!)\[([^\]]*)\]\((https?://[^)\s]+)\)", text)
    ]


def clean_markdown_text(value: str) -> str:
    value = re.sub(r"!\[[^\]]*\]\([^)]*\)", "", value)
    value = re.sub(r"\[([^\]]+)\]\([^)]*\)", r"\1", value)
    value = re.sub(r"<[^>]+>|[*_`]", "", value)
    return re.sub(r"\s+", " ", html.unescape(value)).strip(" |:-")


def is_non_feed_asset(value: str) -> bool:
    normalized = normalize_feed_url(value)
    if not normalized:
        return True
    parts = urlsplit(normalized)
    return parts.path.lower().endswith(
        (".png", ".jpg", ".jpeg", ".gif", ".svg", ".webp", ".ico", ".pdf")
    )


def parse_markdown(path: Path, project: dict) -> list[dict]:
    text = path.read_text(encoding="utf-8-sig", errors="ignore")
    rows = []
    current_heading = ""
    for line in text.splitlines():
        heading = re.match(r"^#{1,6}\s+(.+)$", line)
        if heading:
            current_heading = re.sub(r"[*_`]", "", heading.group(1)).strip()
        if line.lstrip().startswith("|"):
            cells = [cell.strip() for cell in line.strip().strip("|").split("|")]
            if len(cells) >= 2:
                title = clean_markdown_text(cells[0])
                source_links = markdown_links(cells[1])
                if source_links and not re.fullmatch(r"[-:\s]+", cells[0]):
                    _, url = source_links[0]
                    if not is_non_feed_asset(url):
                        rows.append(
                            make_feed(
                                project,
                                title or urlsplit(url).netloc,
                                url,
                                "",
                                [current_heading] if current_heading else [],
                                str(path),
                            )
                        )
                        continue
        for label, url in markdown_links(line):
            if is_non_feed_asset(url) or not looks_like_feed_url(url):
                continue
            rows.append(
                make_feed(
                    project,
                    clean_markdown_text(label) or urlsplit(url).netloc,
                    url,
                    "",
                    [current_heading] if current_heading else [],
                    str(path),
                )
            )
    return rows


def parse_chinese_podcasts(path: Path, project: dict) -> list[dict]:
    text = path.read_text(encoding="utf-8-sig", errors="ignore")
    rows = []
    current_heading = "中文播客"
    for line in text.splitlines():
        heading = re.match(r"^#{1,6}\s+(.+)$", line)
        if heading:
            current_heading = re.sub(r"[*_`：:]", "", heading.group(1)).strip()
        for match in re.finditer(r"(?:\[RSS\]\((https?://[^)\s]+)\))", line, re.I):
            url = match.group(1)
            prefix = line[: match.start()]
            labels = re.findall(r"\[([^\]]+)\]\([^)]*\)", prefix)
            plain = re.sub(r"<[^>]+>|\[[^\]]+\]\([^)]*\)|[|*`]", " ", prefix)
            title = compact(labels[-1] if labels else plain)
            title = re.sub(r"\s+", " ", title).strip(" .:-") or urlsplit(url).netloc
            rows.append(
                make_feed(
                    project,
                    title[:180],
                    url,
                    "",
                    [current_heading, "播客"],
                    str(path),
                )
            )
    return rows


def parse_german_podcasts(path: Path, project: dict) -> list[dict]:
    text = path.read_text(encoding="utf-8-sig", errors="ignore")
    archived_at = text.find("## Archived podcasts")
    rows = []
    pattern = re.compile(r"\[([^\]]+?) Podcast RSS\]\((https?://[^)\s]+)\)", re.I)
    for match in pattern.finditer(text):
        lifecycle = "disabled" if archived_at >= 0 and match.start() > archived_at else "candidate"
        row = make_feed(
            project,
            html.unescape(match.group(1)),
            match.group(2),
            "",
            ["播客", "德国技术"],
            str(path),
        )
        row["lifecycle"] = lifecycle
        if lifecycle == "disabled":
            row["notes"] = "上游项目已归档该播客。"
        rows.append(row)
    return rows


def load_checked_status(source_root: Path) -> dict[str, dict]:
    path = source_root / "awesome-rsshub-routes-feed-status.json"
    if not path.is_file():
        return {}
    payload = json.loads(path.read_text(encoding="utf-8"))
    return {
        feed_identity(item.get("url", "")): item
        for item in payload.get("feeds", [])
        if feed_identity(item.get("url", ""))
    }


def make_feed(
    project: dict,
    title: str,
    feed_url: str,
    homepage_url: str,
    categories: list[str],
    source_file: str,
    notes: str = "",
) -> dict:
    return {
        "project": project["repo"],
        "project_kind": project["kind"],
        "project_priority": project["priority"],
        "title": sanitize_title(title, feed_url),
        "feed_url": normalize_feed_url(feed_url),
        "homepage_url": normalize_feed_url(homepage_url),
        "categories": [compact(item) for item in categories if compact(item)],
        "source_file": source_file,
        "lifecycle": "candidate",
        "upstream_status": "unknown",
        "notes": compact(notes),
    }


def sanitize_title(value: str, feed_url: str) -> str:
    title = compact(value)
    if title.lower() in {"", "null", "none", "nan", "undefined"}:
        return urlsplit(normalize_feed_url(feed_url)).netloc or "未命名频道"
    if re.fullmatch(r"[#*_\-\s.]+", title):
        return urlsplit(normalize_feed_url(feed_url)).netloc or "未命名频道"
    if title.startswith(("http://", "https://")):
        return urlsplit(normalize_feed_url(title)).netloc or title
    return title


def load_project_metadata(source_root: Path, repo: str) -> dict:
    filename = METADATA_FILENAMES.get(repo)
    if not filename:
        return {}
    path = source_root / filename
    if not path.is_file():
        return {}
    try:
        payload = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError):
        return {}
    return {
        "stars": payload.get("stargazers_count", ""),
        "pushed_at": payload.get("pushed_at", ""),
        "archived": "是" if payload.get("archived") else "否",
        "description": compact(payload.get("description")),
    }


def load_project_feeds(source_root: Path, project: dict) -> list[dict]:
    parser = project["parser"]
    if parser == "capability":
        return []
    path = source_root / project["source"]
    if not path.exists():
        return []
    if parser in {"opml", "checked-opml"}:
        rows = parse_opml(path, project)
    elif parser == "plenary":
        rows = parse_plenary(path, project)
    elif parser == "json-directory":
        rows = parse_json_directory(path, project)
    elif parser == "markdown":
        rows = parse_markdown(path, project)
    elif parser == "chinese-podcasts":
        rows = parse_chinese_podcasts(path, project)
    elif parser == "german-podcasts":
        rows = parse_german_podcasts(path, project)
    else:
        raise ValueError(f"Unknown parser: {parser}")

    if parser == "checked-opml":
        statuses = load_checked_status(source_root)
        for row in rows:
            status = statuses.get(feed_identity(row["feed_url"]))
            if not status:
                continue
            row["upstream_status"] = compact(status.get("status")) or "unknown"
            if status.get("status") == "invalid":
                row["lifecycle"] = "disabled"
            if status.get("status") == "limited":
                row["notes"] = f"上游探测受限: {compact(status.get('error'))}"
            elif status.get("status") == "valid":
                row["notes"] = "上游项目健康检查有效；仍需我方生产网络复验。"

    for row in rows:
        category_text = " ".join(row["categories"]).lower()
        if any(pattern in category_text for pattern in DISABLED_CATEGORY_PATTERNS):
            row["lifecycle"] = "disabled"
            row["notes"] = compact(
                f"{row['notes']} 上游分类标记为失效、停更或错误。"
            )
    return rows


def slug(value: str) -> str:
    value = value.lower()
    value = re.sub(r"[^a-z0-9\u4e00-\u9fff]+", "-", value).strip("-")
    return value[:96] or "unknown"


def is_xgo_twitter_user_feed(feed_url: str) -> bool:
    parts = urlsplit(feed_url)
    return (
        parts.netloc.lower() == "api.xgo.ing"
        and parts.path.startswith("/rss/user/")
    )


def is_wechat_rss_proxy_feed(feed_url: str) -> bool:
    parts = urlsplit(feed_url)
    host = parts.netloc.lower()
    return (
        host in {
            "wechat2rss.xlab.app",
            "wechat2rss.bestblogs.dev",
        }
        and parts.path.startswith("/feed/")
    ) or (
        host == "werss.bestblogs.dev"
        and parts.path.startswith("/feeds/")
    )


def infer_platform(row: dict) -> tuple[str, str]:
    platform_key, platform_name = infer_platform_identity(
        row["feed_url"],
        row["homepage_url"],
        row["title"],
        "",
        "",
        PLATFORM_NAME_OVERRIDES,
    )
    platform_key = normalize_platform_key(platform_key, PLATFORM_KEY_ALIASES)
    return platform_key, canonical_platform_name(
        platform_key,
        [platform_name],
        PLATFORM_NAME_OVERRIDES,
    )


def infer_discovery_category(row: dict) -> str:
    if is_xgo_twitter_user_feed(row["feed_url"]):
        return "社交媒体"
    text = " ".join(
        [
            row["title"],
            row["feed_url"],
            row["homepage_url"],
            *row["categories"],
            row["project_kind"],
        ]
    ).lower()
    if re.search(r"podcast|audio|music|soundcloud|播客|音频|音乐|电台", text):
        return "音视频"
    if re.search(r"youtube|video|直播|视频|影视|电影|动画", text):
        return "音视频"
    if re.search(r"photo|photography|image|design|dribbble|摄影|图片|插画|设计", text):
        return "图片"
    if re.search(r"security|infosec|cyber|漏洞|安全|攻防", text):
        return "网络安全"
    if re.search(r"finance|stock|business|economy|财经|金融|股票|商业", text):
        return "金融"
    if re.search(r"science|research|arxiv|academic|科研|科学|论文|期刊", text):
        return "科学期刊"
    if re.search(r"program|developer|engineering|code|software|tech|编程|开发|技术", text):
        return "编程"
    if re.search(r"reddit|twitter|mastodon|weibo|facebook|instagram|社交", text):
        return "社交媒体"
    if re.search(r"newsletter|周刊|邮件", text):
        return "Newsletter"
    if re.search(r"blog|博客", text):
        return "博客"
    if re.search(r"news|media|日报|新闻|资讯|媒体", text):
        return "新媒体"
    return "其他"


def infer_content_shape_signal(row: dict) -> str:
    """Return a discovery-priority signal; this is not persisted as an RSS type."""
    if is_xgo_twitter_user_feed(row["feed_url"]):
        return "social"
    text = " ".join(
        [row["title"], row["feed_url"], *row["categories"], row["project_kind"]]
    ).lower()
    if re.search(r"podcast|audio|music|soundcloud|播客|音频|音乐|电台", text):
        return "audio"
    if re.search(r"youtube|video|直播|视频|影视|电影|动画", text):
        return "video"
    if re.search(r"photo|photography|image|dribbble|摄影|图片|插画", text):
        return "image"
    if re.search(r"reddit|twitter|mastodon|weibo|facebook|instagram|社交", text):
        return "social"
    return "article"


def merge_candidates(raw_rows: list[dict], existing: set[str]) -> list[dict]:
    grouped: dict[str, list[dict]] = defaultdict(list)
    for row in raw_rows:
        identity = feed_identity(row["feed_url"])
        if identity:
            grouped[identity].append(row)

    output = []
    for identity, rows in grouped.items():
        if identity in existing:
            continue
        rows.sort(
            key=lambda item: (
                item["lifecycle"] == "disabled",
                item["project_priority"] != "高",
                len(item["title"]),
            )
        )
        primary = rows[0]
        platform_key, platform_name = infer_platform(primary)
        projects = sorted({row["project"] for row in rows})
        project_kinds = sorted({row["project_kind"] for row in rows})
        categories = sorted(
            {
                category
                for row in rows
                for category in row["categories"]
                if category
            }
        )
        titles = sorted({row["title"] for row in rows if row["title"]})
        homepages = sorted(
            {row["homepage_url"] for row in rows if row["homepage_url"]}
        )
        statuses = {row["upstream_status"] for row in rows}
        lifecycle = (
            "candidate"
            if any(row["lifecycle"] != "disabled" for row in rows)
            else "disabled"
        )
        upstream_status = (
            "valid"
            if "valid" in statuses
            else "limited"
            if "limited" in statuses
            else "invalid"
            if statuses == {"invalid"}
            else "unknown"
        )
        classification_row = dict(primary)
        classification_row["categories"] = categories
        classification_row["title"] = " ".join(titles[:12])
        content_shape_signal = infer_content_shape_signal(classification_row)
        discovery_category = infer_discovery_category(classification_row)
        priority = (
            "低"
            if lifecycle == "disabled"
            else "高"
            if upstream_status == "valid"
            or bool(set(projects).intersection(HIGH_PRIORITY_CHANNEL_PROJECTS))
            or content_shape_signal in {"social", "image", "video", "audio"}
            or discovery_category == "Newsletter"
            else "中"
        )
        verification = (
            "待我方验证（上游有效）"
            if upstream_status == "valid"
            else "待我方验证（上游受限）"
            if upstream_status == "limited"
            else "待我方验证"
        )
        recommendation = (
            "不导入正式目录；保留失效证据，后续只在人工确认恢复后启用。"
            if lifecycle == "disabled"
            else "进入第一批批量连通性、Content-Type、XML 和更新时间验证。"
            if priority == "高"
            else "进入第二批验证；通过后加入系统 RSS 发现目录。"
            if priority == "中"
            else "低优先级保留；仅在补齐垂直分类时验证。"
        )
        output.append(
            {
                "建议平台Key": platform_key,
                "建议平台名称": platform_name,
                "RSS渠道名称": primary["title"],
                "Feed URL": primary["feed_url"],
                "主页URL": homepages[0] if homepages else "",
                "Feed身份": identity,
                "来源类型": "|".join(project_kinds),
                "原始分类": "|".join(categories),
                "建议平台订阅类型": discovery_category,
                "与现有目录关系": "新增候选",
                "跨GitHub项目重复数": len(projects),
                "来源项目": "|".join(projects),
                "来源标题别名": "|".join(titles[:12]),
                "上游健康状态": upstream_status,
                "验证状态": verification,
                "生命周期": lifecycle,
                "优先级": priority,
                "推荐动作": recommendation,
                "来源文件或仓库": "|".join(
                    sorted({f"{row['project']}:{Path(row['source_file']).name}" for row in rows})
                ),
                "备注": " ".join(
                    sorted({row["notes"] for row in rows if row["notes"]})
                )[:1000],
            }
        )
    priority_order = {"高": 0, "中": 1, "低": 2}
    output.sort(
        key=lambda row: (
            priority_order[row["优先级"]],
            row["生命周期"] == "disabled",
            row["建议平台订阅类型"],
            row["建议平台名称"].lower(),
            row["RSS渠道名称"].lower(),
        )
    )
    return output


def build_project_rows(
    source_root: Path,
    raw_by_project: dict[str, list[dict]],
    existing: set[str],
) -> list[dict]:
    rows = []
    for project in PROJECTS:
        feeds = raw_by_project.get(project["repo"], [])
        identities = {feed_identity(row["feed_url"]) for row in feeds}
        identities.discard("")
        overlap = identities & existing
        metadata = load_project_metadata(source_root, project["repo"])
        parser = project["parser"]
        source_exists = (source_root / project["source"]).exists()
        rows.append(
            {
                "GitHub项目": project["repo"],
                "项目类型": project["kind"],
                "主要能力": project["value"],
                "是否提供固定Feed": "否" if parser == "capability" else "是",
                "解析状态": (
                    "能力参考，不生成固定渠道"
                    if parser == "capability" and source_exists
                    else "已解析"
                    if source_exists
                    else "本地源码缺失"
                ),
                "项目内唯一Feed": len(identities),
                "与现有目录重合": len(overlap),
                "项目内初步新增": len(identities - existing),
                "建议优先级": project["priority"],
                "最后推送时间": metadata.get("pushed_at", ""),
                "Stars": metadata.get("stars", ""),
                "是否归档": metadata.get("archived", ""),
                "项目地址": f"https://github.com/{project['repo']}",
                "推荐动作": (
                    "吸收适配能力，不把动态参数能力预生成为固定渠道。"
                    if parser == "capability"
                    else "固定 Feed 进入候选层，完成我方批量验证后再导入正式目录。"
                ),
                "备注": metadata.get("description", ""),
            }
        )
    return rows


def write_csv(path: Path, rows: list[dict]):
    path.parent.mkdir(parents=True, exist_ok=True)
    if not rows:
        raise ValueError(f"No rows generated for {path.name}")
    with path.open("w", encoding="utf-8-sig", newline="") as handle:
        writer = csv.DictWriter(handle, fieldnames=list(rows[0].keys()))
        writer.writeheader()
        writer.writerows(rows)


def validate_candidates(rows: list[dict]):
    identity_counts = defaultdict(int)
    for row in rows:
        identity_counts[row["Feed身份"]] += 1
    duplicate_identities = [
        identity
        for identity, count in identity_counts.items()
        if count > 1
    ]
    if duplicate_identities:
        raise ValueError(f"Duplicate candidate identities: {duplicate_identities[:5]}")
    if any(row["与现有目录关系"] != "新增候选" for row in rows):
        raise ValueError("Candidate output contains existing feeds")
    if any(not row["Feed URL"] or not row["RSS渠道名称"] for row in rows):
        raise ValueError("Candidate output contains blank feed URL or title")
    invalid_xgo_rows = [
        row
        for row in rows
        if is_xgo_twitter_user_feed(row["Feed URL"])
        and (
            row["建议平台Key"] != "twitter"
            or row["建议平台名称"] != "X (Twitter)"
            or row["建议平台订阅类型"] != "社交媒体"
        )
    ]
    if invalid_xgo_rows:
        raise ValueError(
            f"X user feeds are mapped incorrectly: {invalid_xgo_rows[:3]}"
        )
    invalid_wechat_rows = [
        row
        for row in rows
        if is_wechat_rss_proxy_feed(row["Feed URL"])
        and (
            row["建议平台Key"] != "wechat"
            or row["建议平台名称"] != "微信公众号"
        )
    ]
    if invalid_wechat_rows:
        raise ValueError(
            f"WeChat proxy feeds are mapped incorrectly: {invalid_wechat_rows[:3]}"
        )
    dirty_platform_names = [
        row
        for row in rows
        if is_dirty_platform_name(row["建议平台名称"])
    ]
    if dirty_platform_names:
        raise ValueError(
            f"Candidate platform names are polluted: {dirty_platform_names[:3]}"
        )
    technical_host_platforms = [
        row
        for row in rows
        if any(
            urlsplit(row["Feed URL"]).netloc.lower().endswith(suffix)
            for suffix in (
                ".github.io",
                ".netlify.app",
                ".pages.dev",
                ".vercel.app",
            )
        )
        and row["建议平台Key"] in TECHNICAL_HOST_PLATFORM_KEYS
    ]
    if technical_host_platforms:
        raise ValueError(
            "Static hosting services are not content platforms: "
            f"{technical_host_platforms[:3]}"
        )
    host_expectations = {
        "medium.com": ("medium", "Medium"),
        "youtube.com": ("youtube", "YouTube"),
        "reddit.com": ("reddit", "Reddit"),
        "ximalaya.com": ("ximalaya", "喜马拉雅"),
        "anchor.fm": ("anchor", "Anchor"),
        "feeds.fireside.fm": ("fireside", "Fireside"),
        "feeds.megaphone.fm": ("megaphone", "Megaphone"),
        "feeds.simplecast.com": ("simplecast", "Simplecast"),
        "feeds.soundon.fm": ("soundon", "SoundOn"),
        "feeds.buzzsprout.com": ("buzzsprout", "Buzzsprout"),
        "feeds.acast.com": ("acast", "Acast"),
        "feeds.soundcloud.com": ("soundcloud", "SoundCloud"),
    }
    for host, expected in host_expectations.items():
        invalid = [
            row
            for row in rows
            if host in row["Feed URL"].lower()
            and (
                row["建议平台Key"],
                row["建议平台名称"],
            )
            != expected
        ]
        if invalid:
            raise ValueError(
                f"{host} account feeds are split into platforms: {invalid[:3]}"
            )


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--source-root", type=Path, default=DEFAULT_SOURCE_ROOT)
    args = parser.parse_args()

    existing = read_existing_identities()
    raw_by_project: dict[str, list[dict]] = {}
    raw_rows = []
    for project in PROJECTS:
        rows = load_project_feeds(args.source_root, project)
        raw_by_project[project["repo"]] = rows
        raw_rows.extend(rows)

    project_rows = build_project_rows(args.source_root, raw_by_project, existing)
    candidate_rows = merge_candidates(raw_rows, existing)
    validate_candidates(candidate_rows)

    project_path = DATA_DIR / "github-rss-candidate-projects.csv"
    candidate_path = DATA_DIR / "github-rss-new-channel-candidates.csv"
    write_csv(project_path, project_rows)
    write_csv(candidate_path, candidate_rows)

    print(
        json.dumps(
            {
                "projectCount": len(project_rows),
                "projectsWithFixedFeeds": sum(
                    row["是否提供固定Feed"] == "是" for row in project_rows
                ),
                "rawFeedReferences": len(raw_rows),
                "newCandidateCount": len(candidate_rows),
                "highPriorityCandidateCount": sum(
                    row["优先级"] == "高" and row["生命周期"] != "disabled"
                    for row in candidate_rows
                ),
                "disabledCandidateCount": sum(
                    row["生命周期"] == "disabled" for row in candidate_rows
                ),
                "projectOutput": str(project_path),
                "candidateOutput": str(candidate_path),
            },
            ensure_ascii=False,
            indent=2,
        )
    )


if __name__ == "__main__":
    main()
