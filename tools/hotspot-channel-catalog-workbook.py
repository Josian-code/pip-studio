#!/usr/bin/env python3
"""Build the platform hotlist/RSS reference workbook from the local source audit."""

from __future__ import annotations

import csv
import json
import os
import re
from collections import Counter, defaultdict
from datetime import datetime
from pathlib import Path
from urllib.parse import parse_qsl, urlencode, urlsplit, urlunsplit

from openpyxl import Workbook, load_workbook
from openpyxl.formatting.rule import FormulaRule
from openpyxl.styles import Alignment, Border, Font, PatternFill, Side
from openpyxl.utils import get_column_letter
from openpyxl.worksheet.table import Table, TableStyleInfo

from hotspot_platform_normalization import (
    CORE_PLATFORM_NAMES,
    canonicalize_known_platform_key,
    canonical_platform_name,
    clean_platform_name,
    host_platform,
    infer_platform_identity,
    is_dirty_platform_name,
    is_generic_syndication_host,
    is_rsshub_host,
    is_static_site_host,
    normalize_host,
    normalize_platform_key as normalize_platform_key_common,
    platform_key_from_host,
    registrable_host,
)


REPO_ROOT = Path(__file__).resolve().parents[1]
REFERENCE_ROOT = Path("/Users/burningice/Desktop/热点")
DATA_DIR = Path(
    os.environ.get(
        "HOTSPOT_REFERENCE_DATA_DIR",
        REPO_ROOT / "tools/.cache/hotspot-reference-coverage",
    )
)
OUTPUT_PATH = (
    REPO_ROOT
    / "docs/product-planning/data/hotspot-reference-coverage"
    / "V1.2.1平台热榜与RSS渠道梳理.xlsx"
)
GITHUB_RSS_PROJECTS_PATH = DATA_DIR / "github-rss-candidate-projects.csv"
GITHUB_RSS_CANDIDATES_PATH = DATA_DIR / "github-rss-new-channel-candidates.csv"

RSS_REFERENCE_TYPES = {
    "route-template",
    "fixed-route",
    "bridge-template",
    "feed",
    "template-instance",
    "feed-directory",
}
RSS_PROJECT_PREFIXES = ("RSSHub", "RSS-Bridge", "Folo")
DISPLAY_ONLY_PROJECTS = {"DailyHot", "HotList-Web"}
PROJECT_ORDER = [
    "DailyHot",
    "DailyHotApi",
    "Folo",
    "HotList-Web",
    "RSSHub",
    "TrendRadar",
    "HotPush",
    "NewsNow",
    "Next Daily Hot",
    "RSS-Bridge",
    "What-Happen",
]

PLATFORM_ALIASES = {
    "36氪": "36kr",
    "36kr-quick": "36kr",
    "36kr-renqi": "36kr",
    "36kr-com": "36kr",
    "anthropic-com": "anthropic",
    "appinn-com": "appinn",
    "bbc-com": "bbc",
    "b-hot-search": "bilibili",
    "b-hot-video": "bilibili",
    "b-rank": "bilibili",
    "bilibili-hot-search": "bilibili",
    "bilibili-hot-video": "bilibili",
    "bilibili-ranking": "bilibili",
    "bd-tv": "baidu",
    "autohome-hot": "autohome",
    "autohome-video": "autohome",
    "dcd-hot": "dongchedi",
    "dcd-news": "dongchedi",
    "cls-depth": "cls",
    "cls-hot": "cls",
    "cls-telegraph": "cls",
    "chongbuluo-latest": "chongbuluo",
    "chongbuluo-hot": "chongbuluo",
    "douban-group": "douban",
    "douban-movic": "douban",
    "douban-movie": "douban",
    "earthquake": "cea",
    "ehentai": "e-hentai",
    "feeds-crabpi-com": "cls",
    "fourchan": "4chan",
    "genshin": "mihoyo",
    "github-trending": "github",
    "github-trending-today": "github",
    "hello-github": "hellogithub",
    "hacker-news": "hackernews",
    "honkai": "mihoyo",
    "hotstock": "xueqiu",
    "iqiyi-hot-ranklist": "iqiyi",
    "ithome-xijiayi": "ithome",
    "ikwyd": "iknowwhatyoudownload",
    "itchio": "itch",
    "linux-do": "linuxdo",
    "nationalgeographic": "natgeo",
    "nytimes-com": "nytimes",
    "people-com-cn": "people",
    "picnob-info": "picnob",
    "playpcesor": "playpc",
    "qqvideo-tv-hotsearch": "qqvideo",
    "reactnewsletter": "uidev",
    "ruanyifeng-com": "ruanyifeng",
    "bytes": "uidev",
    "hinatazaka46": "sakamichi-series",
    "nogizaka46": "sakamichi-series",
    "sakurazaka46": "sakamichi-series",
    "solidot-org": "solidot",
    "sspai-com": "sspai",
    "starrail": "mihoyo",
    "tencent-hot": "qq-news",
    "theverge-com": "theverge",
    "v2ex-com": "v2ex",
    "v2ex-share": "v2ex",
    "yandere": "yande",
    "youtube-com": "youtube",
    "zhihu-com": "zhihu",
    "xueqiu-hotstock": "xueqiu",
    "stock-cyb": "xueqiu",
    "stock-hk": "xueqiu",
    "stock-sha": "xueqiu",
    "stock-shb": "xueqiu",
    "stock-sza": "xueqiu",
    "stock-szb": "xueqiu",
    "stock-us": "xueqiu",
    "wallstreetcn-hot": "wallstreetcn",
    "wallstreetcn-live": "wallstreetcn",
    "wallstreetcn-news": "wallstreetcn",
    "wallstreetcn-quick": "wallstreetcn",
    "weatheralarm": "nmc",
    "qq-music": "qqmusic",
    "qq_music": "qqmusic",
    "qq": "qq-news",
    "netease": "netease-news",
    "netease-music": "netease-music",
    "mktnews-flash": "mktnews",
    "pcbeta-windows11": "pcbeta",
    "fastbull-express": "fastbull",
    "fastbull-news": "fastbull",
    "baidutieba": "tieba",
    "百度热点": "baidu",
    "知乎热榜": "zhihu",
    "今日头条": "toutiao",
    "微博": "weibo",
    "抖音": "douyin",
    "澎湃新闻": "thepaper",
    "网易新闻": "netease-news",
    "腾讯新闻": "qq-news",
    "虎嗅": "huxiu",
    "虫部落": "chongbuluo",
    "it之家": "ithome",
}

PLATFORM_NAMES = {
    **CORE_PLATFORM_NAMES,
    "4chan": "4chan",
    "36kr": "36氪",
    "52pojie": "吾爱破解",
    "51cto": "51CTO",
    "163": "网易",
    "aihot": "AIHOT",
    "anthropic": "Anthropic",
    "appinn": "小众软件",
    "autohome": "汽车之家",
    "baidu": "百度",
    "bbc": "BBC",
    "bilibili": "哔哩哔哩",
    "bookfere": "书伴",
    "cea": "中国地震局",
    "cls": "财联社",
    "coolapk": "酷安",
    "csdn": "CSDN",
    "dongchedi": "懂车帝",
    "douban": "豆瓣",
    "douyin": "抖音",
    "github": "GitHub",
    "hackernews": "Hacker News",
    "hellogithub": "HelloGitHub",
    "hupu": "虎扑",
    "huxiu": "虎嗅",
    "ifeng": "凤凰网",
    "iqiyi": "爱奇艺",
    "ithome": "IT之家",
    "juejin": "稀土掘金",
    "kuaishou": "快手",
    "mihoyo": "米哈游",
    "mktnews": "MKTNews",
    "netease-music": "网易云音乐",
    "netease-news": "网易新闻",
    "nmc": "中央气象台",
    "nytimes": "纽约时报",
    "nowcoder": "牛客",
    "people": "人民日报",
    "playpc": "电脑玩物",
    "qqvideo": "腾讯视频",
    "qqmusic": "QQ音乐",
    "qq-news": "腾讯新闻",
    "qqvideo-tv-hotsearch": "腾讯视频",
    "smzdm": "什么值得买",
    "sspai": "少数派",
    "solidot": "Solidot",
    "sakamichi-series": "Sakamichi Series 坂道系列官网资讯",
    "thepaper": "澎湃新闻",
    "theverge": "The Verge",
    "tieba": "百度贴吧",
    "toutiao": "今日头条",
    "twitter": "X (Twitter)",
    "telegram": "Telegram",
    "v2ex": "V2EX",
    "wallstreetcn": "华尔街见闻",
    "wechat": "微信公众号",
    "weibo": "微博",
    "weread": "微信读书",
    "woshipm": "人人都是产品经理",
    "xiaoyuzhou": "小宇宙",
    "ximalaya": "喜马拉雅",
    "xiaohongshu": "小红书",
    "xueqiu": "雪球",
    "youtube": "YouTube",
    "uidev": "ui.dev",
    "zhihu": "知乎",
}

PLATFORM_TYPE_LABELS = {
    "social": "社交平台",
    "media": "内容媒体",
    "search": "搜索平台",
    "community": "社区论坛",
    "blog": "博客站点",
    "organization": "组织机构",
    "other": "其他",
}

PLATFORM_TYPE_OVERRIDES = {
    "bilibili": "media",
    "douyin": "media",
    "kuaishou": "media",
    "youtube": "media",
    "xiaoyuzhou": "media",
    "ximalaya": "media",
    "mihoyo": "community",
    "mktnews": "media",
    "nmc": "organization",
    "cea": "organization",
    "vimeo": "media",
    "qqmusic": "media",
    "netease-music": "media",
    "iqiyi": "media",
    "qqvideo": "media",
    "weread": "media",
    "twitter": "social",
    "wechat": "social",
    "weibo": "social",
    "xiaohongshu": "social",
    "facebook": "social",
    "instagram": "social",
    "mastodon": "social",
    "telegram": "social",
    "discord": "social",
    "reddit": "community",
    "douban": "community",
    "zhihu": "community",
    "github": "community",
    "juejin": "community",
    "csdn": "community",
    "v2ex": "community",
    "linuxdo": "community",
    "ruanyifeng": "blog",
    "airbnb-engineering": "blog",
    "sakamichi-series": "blog",
    "uidev": "media",
}

INSPIRATION_TYPE_LABELS = {
    "article": "文章",
    "social": "社交媒体",
    "image": "图片",
    "video": "视频",
    "audio": "音频",
}

RSS_TEMPLATE_DIRECTORY_TYPES = {"参数模板", "Bridge模板"}
RSS_IDENTITY_PARAMETER_KEYS = {
    "account",
    "accountid",
    "album",
    "author",
    "blog",
    "branch",
    "channel",
    "channelid",
    "feedid",
    "id",
    "mid",
    "name",
    "playlistid",
    "podcast",
    "owner",
    "repo",
    "rid",
    "roomid",
    "subreddit",
    "uid",
    "user",
    "userid",
    "username",
}

DISCOVERY_CATEGORY_LABELS = {
    "social-media": "社交媒体",
    "new-media": "新媒体",
    "traditional-media": "传统媒体",
    "bbs": "论坛",
    "forum": "论坛",
    "blog": "博客",
    "programming": "编程",
    "design": "设计",
    "live": "直播",
    "multimedia": "音视频",
    "picture": "图片",
    "image": "图片",
    "anime": "二次元",
    "program-update": "程序更新",
    "shopping": "购物",
    "game": "游戏",
    "reading": "阅读",
    "journal": "科学期刊",
    "finance": "金融",
    "university": "教育科研",
    "study": "教育科研",
    "government": "政府机构",
    "organization": "组织机构",
    "forecast": "生活服务",
    "travel": "旅行",
    "sport": "体育",
    "other": "其他",
    "技术": "编程",
    "科技资讯": "新媒体",
    "新闻": "新媒体",
    "视频": "音视频",
    "影视": "音视频",
    "阅读": "阅读",
    "热搜榜": "社交媒体",
}

PLATFORM_SUBSCRIPTION_TYPE_LABELS = {
    "social-media": "社交媒体",
    "new-media": "新媒体",
    "traditional-media": "传统媒体",
    "forum": "论坛",
    "blog": "博客",
    "programming": "编程",
    "design": "设计",
    "live": "直播",
    "multimedia": "音视频",
    "image": "图片",
    "anime": "二次元",
    "program-update": "程序更新",
    "shopping": "购物",
    "game": "游戏",
    "reading": "阅读",
    "journal": "科学期刊",
    "finance": "金融",
    "education": "教育科研",
    "government": "政府机构",
    "organization": "组织机构",
    "life": "生活服务",
    "travel": "旅行",
    "sport": "体育",
    "other": "其他",
    "none": "无RSS目录",
}

PLATFORM_SUBSCRIPTION_TYPE_KEYS = {
    label: key for key, label in PLATFORM_SUBSCRIPTION_TYPE_LABELS.items()
}

PLATFORM_SUBSCRIPTION_TYPE_PRIORITY = [
    "社交媒体",
    "论坛",
    "博客",
    "编程",
    "直播",
    "音视频",
    "图片",
    "二次元",
    "程序更新",
    "购物",
    "游戏",
    "阅读",
    "科学期刊",
    "金融",
    "设计",
    "新媒体",
    "传统媒体",
    "教育科研",
    "政府机构",
    "组织机构",
    "生活服务",
    "旅行",
    "体育",
    "其他",
]

PLATFORM_SUBSCRIPTION_TYPE_OVERRIDES = {
    "bilibili": "social-media",
    "twitter": "social-media",
    "wechat": "social-media",
    "weibo": "social-media",
    "xiaohongshu": "social-media",
    "facebook": "social-media",
    "instagram": "social-media",
    "mastodon": "social-media",
    "telegram": "social-media",
    "discord": "social-media",
    "reddit": "forum",
    "douban": "forum",
    "zhihu": "forum",
    "v2ex": "forum",
    "linuxdo": "forum",
    "hupu": "forum",
    "52pojie": "forum",
    "github": "programming",
    "github-pages": "programming",
    "gitlab": "programming",
    "juejin": "programming",
    "csdn": "programming",
    "devto": "programming",
    "youtube": "multimedia",
    "ximalaya": "multimedia",
    "xiaoyuzhou": "multimedia",
    "spotify": "multimedia",
    "soundcloud": "multimedia",
    "acast": "multimedia",
    "podbean": "multimedia",
    "pixiv": "image",
    "furaffinity": "image",
    "twitch": "live",
    "amazon": "shopping",
    "smzdm": "shopping",
    "weread": "reading",
    "arxiv": "journal",
    "xueqiu": "finance",
    "wallstreetcn": "finance",
    "mktnews": "finance",
    "blogger": "blog",
    "wordpress": "blog",
    "medium": "blog",
    "substack": "blog",
    "quail": "blog",
    "zhubai": "blog",
}

PLATFORM_REGION_ORDER = {
    "国内平台": 0,
    "国外平台": 1,
}

DOMESTIC_PLATFORM_KEYS = {
    "36kr",
    "51cto",
    "airchina",
    "autohome",
    "baidu",
    "bilibili",
    "cankaoxiaoxi",
    "cea",
    "chinadaily",
    "chinanews",
    "cls",
    "coolapk",
    "csdn",
    "dongchedi",
    "douban",
    "douyin",
    "hupu",
    "huxiu",
    "ifeng",
    "iqiyi",
    "ithome",
    "juejin",
    "kuaishou",
    "linuxdo",
    "mihoyo",
    "netease-music",
    "netease-news",
    "nmc",
    "nowcoder",
    "oschina",
    "people",
    "qq-news",
    "qqmusic",
    "qqvideo",
    "sina",
    "smzdm",
    "sspai",
    "thepaper",
    "tieba",
    "toutiao",
    "v2ex",
    "wallstreetcn",
    "wechat",
    "weibo",
    "weread",
    "woshipm",
    "xiaohongshu",
    "xiaoyuzhou",
    "ximalaya",
    "xueqiu",
    "zhihu",
    "zhubai",
}

FOREIGN_PLATFORM_KEYS = {
    "4chan",
    "abcnews",
    "amazon",
    "anthropic",
    "arxiv",
    "bbc",
    "blogger",
    "cnbc",
    "cnn",
    "discord",
    "economist",
    "facebook",
    "flickr",
    "github",
    "gitlab",
    "hackernews",
    "instagram",
    "medium",
    "mastodon",
    "natgeo",
    "nytimes",
    "pinterest",
    "pixiv",
    "reddit",
    "soundcloud",
    "spotify",
    "substack",
    "telegram",
    "theverge",
    "tiktok",
    "twitch",
    "twitter",
    "vimeo",
    "wordpress",
    "wsj",
    "youtube",
}

DOMESTIC_HOST_SUFFIXES = (
    ".cn",
    ".com.cn",
    ".net.cn",
    ".org.cn",
    ".gov.cn",
    ".edu.cn",
    ".中国",
    ".公司",
    ".网络",
    ".hk",
    ".com.hk",
    ".tw",
    ".com.tw",
    ".mo",
)

SYNDICATION_HOSTS = {
    "feeds.feedburner.com",
    "feeds2.feedburner.com",
    "feeds.crabpi.com",
    "feedx.net",
    "plink.anyfeeder.com",
    "rsshub.bestblogs.dev",
    "wechat2rss.xlab.app",
    "wechat2rss.bestblogs.dev",
    "werss.bestblogs.dev",
}

RSS_URL_PLATFORM_OVERRIDES = {
    "feeds.crabpi.com/cls-telegraph": ("cls", "财联社"),
    "feeds.feedburner.com/36kr/hot-list": ("36kr", "36氪"),
    "feeds.feedburner.com/bookfere": ("bookfere", "书伴"),
    "feeds.feedburner.com/kenengbarss": ("kenengba", "可能吧"),
    "feeds.feedburner.com/playpc": ("playpc", "电脑玩物"),
    "feeds.feedburner.com/ruanyifeng": ("ruanyifeng", "阮一峰"),
    "feeds.feedburner.com/sspai/paizaobao": ("sspai", "少数派"),
    "feeds2.feedburner.com/programthink": ("programthink", "编程随想"),
    "feedx.net/rss/doubanmvweek.xml": ("douban", "豆瓣"),
    "feedx.net/rss/wsj.xml": ("wsj", "华尔街日报"),
    "feedx.net/rss/zhihudaily.xml": ("zhihu", "知乎"),
    "plink.anyfeeder.com/people-daily": ("people", "人民日报"),
    "plink.anyfeeder.com/weixin/economist_fans": ("economist", "经济学人"),
    "plink.anyfeeder.com/weixin/lifeweek": ("lifeweek", "三联生活周刊"),
    "rsshub.bestblogs.dev/juejin/trending/all/weekly": ("juejin", "稀土掘金"),
}

MODE_OVERRIDES = {
    "36kr-quick": "html",
    "36kr-renqi": "html",
    "autohome": "html",
    "autohome_hot": "json",
    "autohome_video": "json",
    "bd_tv": "html",
    "b_hot_search": "json",
    "b_hot_video": "json",
    "b_rank": "json",
    "bilibili-hot-search": "json",
    "bilibili-hot-video": "json",
    "bilibili-ranking": "json",
    "chongbuluo-hot": "html",
    "cls-depth": "adapter",
    "cls-hot": "adapter",
    "cls-telegraph": "adapter",
    "cls_depth": "adapter",
    "cls_hot": "adapter",
    "cls_telegraph": "adapter",
    "dcd_hot": "html",
    "dcd_hot": "html",
    "dcd_news": "html",
    "dongchedi": "html",
    "douban-group": "html",
    "earthquake": "html",
    "fastbull-express": "html",
    "fastbull-news": "html",
    "fishpi": "adapter",
    "genshin": "json",
    "github-trending": "html",
    "github-trending-today": "html",
    "honkai": "json",
    "hupu_cba": "json",
    "hupu_csl": "json",
    "hupu_fifa": "json",
    "hupu_kog": "json",
    "hupu_lol": "json",
    "hupu_nba": "json",
    "hupu_sports": "json",
    "hupu_valorant": "json",
    "iqiyi-hot-ranklist": "json",
    "ithome-xijiayi": "html",
    "kugou": "adapter",
    "mktnews-flash": "json",
    "pcbeta-windows11": "adapter",
    "qq_music": "adapter",
    "qqvideo-tv-hotsearch": "json",
    "starrail": "json",
    "tencent-hot": "json",
    "v2ex-share": "json",
    "wallstreetcn_hot": "json",
    "wallstreetcn_live": "json",
    "wallstreetcn_news": "json",
    "wallstreetcn-hot": "json",
    "wallstreetcn-live": "json",
    "wallstreetcn-news": "json",
    "weatheralarm": "json",
    "xueqiu-hotstock": "adapter",
    "stock_cyb": "adapter",
    "stock_hk": "adapter",
    "stock_sha": "adapter",
    "stock_shb": "adapter",
    "stock_sza": "adapter",
    "stock_szb": "adapter",
    "stock_us": "adapter",
}

NON_HOTLIST_KEYS = {
    "36kr-quick",
    "_36kr",
    "aihot",
    "autohome",
    "chongbuluo-latest",
    "cls-depth",
    "cls-telegraph",
    "dcd_news",
    "dongchedi-news",
    "earthquake",
    "fastbull-express",
    "fastbull-news",
    "genshin",
    "honkai",
    "hupu_cba",
    "hupu_csl",
    "hupu_fifa",
    "hupu_kog",
    "hupu_lol",
    "hupu_nba",
    "hupu_sports",
    "hupu_valorant",
    "ithome-xijiayi",
    "huxiu",
    "mktnews-flash",
    "pcbeta-windows11",
    "starrail",
    "tencent-hot",
    "v2ex-share",
    "wallstreetcn-live",
    "wallstreetcn-news",
    "wallstreetcn-quick",
    "weatheralarm",
}

CHANNEL_NAME_OVERRIDES = {
    ("aihot", "aihot"): "全部 AI 资讯",
    ("36kr", "hot-ranking"): "24小时热榜 / 人气榜",
    ("36kr", "quick"): "快讯",
    ("51cto", "recommended"): "推荐榜",
    ("autohome", "article-ranking"): "文章榜",
    ("autohome", "video-ranking"): "视频榜",
    ("autohome", "hot-ranking"): "热度榜",
    ("autohome", "news"): "最新资讯",
    ("baidu", "hot-search"): "实时热榜",
    ("baidu", "tv-ranking"): "电视剧榜",
    ("bilibili", "hot-search"): "热搜",
    ("bilibili", "popular-video"): "热门视频",
    ("bilibili", "video-ranking"): "视频排行榜",
    ("cls", "hot-ranking"): "热门文章",
    ("cls", "depth"): "深度",
    ("cls", "telegraph"): "电报",
    ("chongbuluo", "chongbluo"): "最新热门（展示引用）",
    ("dongchedi", "hot-search"): "热搜榜",
    ("dongchedi", "news"): "最新新闻",
    ("douyin", "douyinhot"): "热点榜（展示引用）",
    ("cea", "earthquake"): "地震速报",
    ("douban", "popular-movies"): "电影榜 / 新片榜",
    ("douban", "group-curated"): "小组讨论精选",
    ("github", "trending-repositories"): "Trending 热门仓库",
    ("hellogithub", "repository-ranking"): "热门仓库 / 榜单报告",
    ("hupu", "hot-posts"): "热帖",
    ("hupu", "schedule-cba"): "CBA 赛事",
    ("hupu", "schedule-csl"): "中超赛事",
    ("hupu", "schedule-fifa"): "国际足球赛事",
    ("hupu", "schedule-kog"): "王者荣耀赛事",
    ("hupu", "schedule-lol"): "英雄联盟赛事",
    ("hupu", "schedule-nba"): "NBA 赛事",
    ("hupu", "schedule-sports"): "综合体育赛事",
    ("hupu", "schedule-valorant"): "无畏契约赛事",
    ("huxiu", "huxiu"): "最新资讯",
    ("ithome", "itnews"): "最新资讯（展示引用）",
    ("ithome", "ithome-xijiayi"): "喜加一游戏动态",
    ("mihoyo", "genshin"): "原神官方动态",
    ("mihoyo", "honkai"): "崩坏3官方动态",
    ("mihoyo", "starrail"): "崩坏：星穹铁道官方动态",
    ("mktnews", "mktnews-flash"): "财经快讯",
    ("nmc", "weatheralarm"): "全国气象预警",
    ("thepaper", "pengpai"): "时事（展示引用）",
    ("weibo", "news"): "要闻",
    ("youtube", "youtube"): "频道目录",
    ("netease-news", "hot-list"): "热点榜",
    ("qq-news", "hot-list"): "热点榜",
    ("qq-news", "weread-ranking"): "微信读书榜单",
    ("qq-news", "comic-ranking"): "动漫排行榜",
    ("qqmusic", "music-ranking"): "QQ音乐榜",
    ("wallstreetcn", "hot-ranking"): "最热文章",
    ("wallstreetcn", "live"): "快讯",
    ("wallstreetcn", "news"): "最新资讯",
    ("weibo", "hot-search"): "实时热搜",
    ("xueqiu", "hot-stock"): "热门股票",
    ("zhihu", "hot-list"): "知乎热榜",
}

SOURCE_TEXT_CACHE: dict[str, str] = {}

DIRECT_RSS_SOURCES = [
    {
        "platformKey": "solidot",
        "platformName": "Solidot",
        "channelName": "最新文章",
        "url": "https://www.solidot.org/index.rss",
        "sourceProject": "NewsNow",
        "sourceFile": "newsnow-0.0.41/server/sources/solidot.ts",
    },
    {
        "platformKey": "producthunt",
        "platformName": "Product Hunt",
        "channelName": "产品发布",
        "url": "https://www.producthunt.com/feed",
        "sourceProject": "NewsNow",
        "sourceFile": "newsnow-0.0.41/server/sources/producthunt.ts",
        "notes": "GraphQL 排名接口失败时的 RSS fallback；RSS 原始入口仍应进入订阅目录。",
    },
    {
        "platformKey": "pcbeta",
        "platformName": "远景论坛",
        "channelName": "Windows 11",
        "url": "https://bbs.pcbeta.com/forum.php?mod=rss&fid=563&auth=0",
        "sourceProject": "NewsNow|What-Happen",
        "sourceFile": "newsnow-0.0.41/server/sources/pcbeta.ts|what-happen-1.0.1/server/apis/pcbeta.ts",
    },
    {
        "platformKey": "pcbeta",
        "platformName": "远景论坛",
        "channelName": "Windows",
        "url": "https://bbs.pcbeta.com/forum.php?mod=rss&fid=521&auth=0",
        "sourceProject": "NewsNow|What-Happen",
        "sourceFile": "newsnow-0.0.41/server/sources/pcbeta.ts|what-happen-1.0.1/server/apis/pcbeta.ts",
    },
    {
        "platformKey": "aihot",
        "platformName": "AIHOT",
        "channelName": "全部 AI 资讯",
        "url": "https://aihot.virxact.com/feed/all.xml",
        "sourceProject": "NewsNow",
        "sourceFile": "newsnow-0.0.41/server/sources/aihot.ts",
        "notes": "JSON API 失败时的 RSS fallback；作为 RSS 订阅入口保留。",
    },
    {
        "platformKey": "chongbuluo",
        "platformName": "虫部落",
        "channelName": "最新主题",
        "url": "https://www.chongbuluo.com/forum.php?mod=rss&view=newthread",
        "sourceProject": "NewsNow",
        "sourceFile": "newsnow-0.0.41/server/sources/chongbuluo.ts",
    },
    {
        "platformKey": "freebuf",
        "platformName": "FreeBuf",
        "channelName": "安全资讯",
        "url": "https://www.freebuf.com/feed",
        "sourceProject": "NewsNow",
        "sourceFile": "newsnow-0.0.41/server/sources/freebuf.ts",
    },
    {
        "platformKey": "nytimes",
        "platformName": "纽约时报",
        "channelName": "中文网",
        "url": "https://cn.nytimes.com/rss/",
        "sourceProject": "DailyHotApi",
        "sourceFile": "DailyHotApi-2.0.8/src/routes/nytimes.ts",
    },
    {
        "platformKey": "nytimes",
        "platformName": "纽约时报",
        "channelName": "World",
        "url": "https://rss.nytimes.com/services/xml/rss/nyt/World.xml",
        "sourceProject": "DailyHotApi",
        "sourceFile": "DailyHotApi-2.0.8/src/routes/nytimes.ts",
    },
    {
        "platformKey": "nodeseek",
        "platformName": "NodeSeek",
        "channelName": "最新主题",
        "url": "https://rss.nodeseek.com/",
        "sourceProject": "DailyHotApi|HotPush",
        "sourceFile": "DailyHotApi-2.0.8/src/routes/nodeseek.ts|hotpush-main/backend/app/utils/sources.py",
    },
    {
        "platformKey": "52pojie",
        "platformName": "吾爱破解",
        "channelName": "论坛导读",
        "url": "https://www.52pojie.cn/forum.php?mod=guide&view=hot&rss=1",
        "sourceProject": "DailyHotApi",
        "sourceFile": "DailyHotApi-2.0.8/src/routes/52pojie.ts",
        "isHotlistRss": True,
    },
    {
        "platformKey": "hostloc",
        "platformName": "HostLoc",
        "channelName": "论坛导读",
        "url": "https://hostloc.com/forum.php?mod=guide&view=hot&rss=1",
        "sourceProject": "DailyHotApi",
        "sourceFile": "DailyHotApi-2.0.8/src/routes/hostloc.ts",
        "isHotlistRss": True,
    },
]


def read_json(path: Path):
    with path.open("r", encoding="utf-8") as handle:
        return json.load(handle)


def read_csv_rows(path: Path) -> list[dict]:
    if not path.is_file():
        return []
    with path.open("r", encoding="utf-8-sig", newline="") as handle:
        return list(csv.DictReader(handle))


def compact(value: object) -> str:
    if value is None:
        return ""
    if isinstance(value, bool):
        return "是" if value else "否"
    if isinstance(value, (list, tuple, set)):
        return "|".join(sorted({str(item) for item in value if str(item).strip()}))
    return str(value).strip()


def as_list(value: object) -> list[str]:
    if value is None:
        return []
    if isinstance(value, str):
        text = value.strip()
        return [text] if text else []
    if isinstance(value, (list, tuple, set)):
        return [str(item).strip() for item in value if str(item).strip()]
    text = str(value).strip()
    return [text] if text else []


def as_categories(value: object) -> list[str]:
    return [
        item
        for item in as_list(value)
        if len(item) > 1 or bool(re.search(r"[\u4e00-\u9fff]", item))
    ]


def load_current_platform_meta() -> dict[str, dict]:
    path = DATA_DIR / "current-platform-coverage.json"
    if not path.is_file():
        return {}
    return {
        row["platformKey"]: row
        for row in read_json(path)
        if row.get("platformKey")
    }


CURRENT_PLATFORM_META = load_current_platform_meta()


def normalize_project(project: str) -> str:
    if project.startswith("Folo"):
        return "Folo"
    if project == "Next-Daily-Hot":
        return "Next Daily Hot"
    return project


def normalize_platform_key(value: str) -> str:
    key = normalize_platform_key_common(value, PLATFORM_ALIASES)
    if key.startswith("stock-"):
        return "xueqiu"
    if key.startswith("hupu-"):
        return "hupu"
    key = PLATFORM_ALIASES.get(key, key)
    known_names = {
        **PLATFORM_NAMES,
        **{
            current_key: compact(meta.get("platformName"))
            for current_key, meta in globals().get(
                "CURRENT_PLATFORM_META",
                {},
            ).items()
            if meta.get("platformName")
        },
    }
    return canonicalize_known_platform_key(key, known_names)


def feed_identity_url(value: str) -> str:
    normalized = normalize_url(value)
    if not normalized.startswith(("http://", "https://")):
        return normalized.lower()
    parts = urlsplit(normalized)
    host = parts.netloc.lower()
    if host.startswith("www."):
        host = host[4:]
    path = re.sub(r"/+", "/", parts.path or "/").rstrip("/") or "/"
    query = [
        (key, val)
        for key, val in parse_qsl(parts.query, keep_blank_values=True)
        if key.lower() != "code" and not key.lower().startswith("utm_")
    ]
    suffix = f"?{urlencode(sorted(query))}" if query else ""
    return f"{host}{path}{suffix}".lower()


def match_known_platform_by_name(name: str) -> tuple[str, str] | None:
    normalized_name = re.sub(r"\s+", "", (name or "").lower())
    if not normalized_name:
        return None
    candidates = {
        key: compact(meta.get("platformName"))
        for key, meta in CURRENT_PLATFORM_META.items()
    }
    candidates.update(PLATFORM_NAMES)
    matches = []
    for key, platform_name in candidates.items():
        normalized_platform_name = re.sub(r"\s+", "", platform_name.lower())
        if len(normalized_platform_name) < 3:
            continue
        if normalized_platform_name in normalized_name:
            matches.append((len(normalized_platform_name), key, platform_name))
    if not matches:
        return None
    _, key, platform_name = max(matches)
    return normalize_platform_key(key), platform_name


def resolve_rss_platform(record: dict) -> tuple[str, str]:
    source_url = compact(record.get("sourceUrl"))
    identity_url = feed_identity_url(source_url)
    if source_url.startswith(("http://", "https://")):
        source_parts = urlsplit(source_url)
        if source_parts.netloc.lower() in {
            "wechat2rss.xlab.app",
            "wechat2rss.bestblogs.dev",
            "werss.bestblogs.dev",
        }:
            return "wechat", PLATFORM_NAMES["wechat"]
    override = RSS_URL_PLATFORM_OVERRIDES.get(identity_url)
    if override:
        return override

    platform_key = normalize_platform_key(record.get("platformKey", ""))
    platform_name = compact(record.get("platformName"))
    normalized_source_url = source_url
    if re.fullmatch(
        r"(?:www\.)?[a-z0-9.-]+\.[a-z]{2,}(?:/.*)?",
        normalized_source_url,
        re.IGNORECASE,
    ):
        normalized_source_url = f"https://{normalized_source_url}"
    source_parts = urlsplit(normalized_source_url)
    source_host = normalize_host(source_parts.netloc)
    if (
        source_host
        and is_static_site_host(source_host)
        and platform_key
        and platform_name
    ):
        return platform_key, choose_platform_name(
            platform_key,
            [platform_name],
        )
    source_platform = host_platform(source_host)
    if source_platform:
        return source_platform
    platform_name_host = normalize_host(platform_name)
    source_host_key = platform_key_from_host(source_host) if source_host else ""
    host_like_platform_name = platform_name_host in {
        source_host,
        registrable_host(source_host),
    }
    if (
        source_host
        and not is_generic_syndication_host(source_host)
        and not is_rsshub_host(source_host)
        and (
            host_like_platform_name
            or platform_key == source_host_key
        )
    ):
        channel_name = clean_platform_name(record.get("channelName", ""))
        resolved_name = (
            channel_name
            if channel_name and not is_dirty_platform_name(channel_name)
            else registrable_host(source_host)
        )
        return source_host_key, choose_platform_name(
            source_host_key,
            [resolved_name, platform_name],
        )
    if (
        platform_key
        and platform_name
        and not is_generic_syndication_host(source_host)
        and not is_rsshub_host(source_host)
    ):
        return platform_key, choose_platform_name(
            platform_key,
            [platform_name],
        )
    resolved_key, resolved_name = infer_platform_identity(
        source_url,
        compact(record.get("homepageUrl")),
        compact(record.get("channelName")),
        platform_key,
        platform_name,
        {**{
            key: compact(meta.get("platformName"))
            for key, meta in CURRENT_PLATFORM_META.items()
            if meta.get("platformName")
        }, **PLATFORM_NAMES},
    )
    resolved_key = normalize_platform_key(resolved_key)
    return resolved_key, choose_platform_name(
        resolved_key,
        [resolved_name, platform_name],
    )


def resolve_platform(record: dict) -> tuple[str, str]:
    if is_actual_rss_record(record):
        return resolve_rss_platform(record)
    platform_key = normalize_platform_key(record.get("platformKey", ""))
    return platform_key, compact(record.get("platformName"))


def choose_platform_name(platform_key: str, names: list[str]) -> str:
    known_names = {
        **{
            key: compact(meta.get("platformName"))
            for key, meta in CURRENT_PLATFORM_META.items()
            if meta.get("platformName")
        },
        **PLATFORM_NAMES,
    }
    return canonical_platform_name(platform_key, names, known_names)


def normalize_url(value: str) -> str:
    url = (value or "").strip()
    if not url:
        return ""
    if url.startswith("rsshub://"):
        return "/" + url.removeprefix("rsshub://").lstrip("/")
    if url.startswith("/") or re.fullmatch(r"[A-Za-z][A-Za-z0-9]+Bridge", url):
        return url.rstrip("/") or "/"
    try:
        parts = urlsplit(url)
    except ValueError:
        return url.rstrip("/")
    if not parts.scheme or not parts.netloc:
        return url.rstrip("/")
    return urlunsplit(
        (
            parts.scheme.lower(),
            parts.netloc.lower(),
            parts.path.rstrip("/") or "/",
            parts.query,
            "",
        )
    )


def is_actual_rss_record(record: dict) -> bool:
    project = record.get("referenceProject", "")
    reference_type = record.get("referenceType", "")
    if reference_type not in RSS_REFERENCE_TYPES:
        return False
    if reference_type == "feed-directory":
        return bool(record.get("sourceUrl"))
    if project.startswith(RSS_PROJECT_PREFIXES):
        return True
    if project == "TrendRadar" and reference_type == "feed":
        return True
    return False


def rss_identity(record: dict) -> str:
    route = normalize_url(record.get("route", ""))
    source_url = normalize_url(record.get("sourceUrl", ""))
    if route:
        if re.fullmatch(r"[A-Za-z][A-Za-z0-9]+Bridge", route):
            context_key = record.get("referenceKey", "") or route
            return f"bridge:{context_key}"
        return f"route:{route.lower()}"
    if source_url:
        return f"url:{feed_identity_url(source_url)}"
    return f"directory:{normalize_platform_key(record.get('platformKey', ''))}:{record.get('referenceKey', '')}"


def infer_rss_source_type(records: list[dict]) -> str:
    types = set()
    for record in records:
        project = record.get("referenceProject", "")
        route = compact(record.get("route"))
        source_url = compact(record.get("sourceUrl"))
        if project == "RSSHub" or route.startswith("rsshub://") or route.startswith("/"):
            types.add("RSSHub")
        elif project == "RSS-Bridge" or "Bridge" in route:
            types.add("RSS-Bridge")
        elif project.startswith("Folo"):
            types.add("Folo")
        elif project == "TrendRadar":
            types.add("原生 RSS")
        elif source_url:
            types.add("原生 RSS")
    return "|".join(sorted(types))


def infer_platform_type(
    platform_key: str,
    names: list[str],
    categories: list[str],
    institution_types: list[str],
) -> str:
    if platform_key in PLATFORM_TYPE_OVERRIDES:
        return PLATFORM_TYPE_OVERRIDES[platform_key]

    category_set = {category.lower() for category in categories}
    text = " ".join([platform_key, *names, *categories, *institution_types]).lower()
    if institution_types or category_set.intersection(
        {"university", "government", "organization", "journal", "study"}
    ):
        return "organization"
    if "social-media" in category_set or re.search(
        r"twitter|weibo|微博|mastodon|facebook|instagram|telegram|社交平台",
        text,
    ):
        return "social"
    if "blog" in category_set or re.search(r"\bblog\b|博客|网络日志|个人日志", text):
        return "blog"
    if category_set.intersection({"bbs", "forum", "programming", "game"}) or re.search(
        r"\bbbs\b|forum|community|论坛|社区|github|gitlab|gitea|gogs|codeberg|"
        r"stackoverflow|dev\.?to|v2ex|linux\.?do",
        text,
    ):
        return "community"
    if re.search(r"google|baidu|bing|搜索引擎", text):
        return "search"
    if category_set.intersection(
        {
            "new-media",
            "traditional-media",
            "finance",
            "multimedia",
            "picture",
            "anime",
            "reading",
            "design",
            "live",
            "sport",
        }
    ) or re.search(
        r"news|media|journal|photo|image|video|music|podcast|radio|flickr|"
        r"dailymotion|rutube|bandcamp|discogs|日报|周刊|新闻|资讯|电视|视频|"
        r"音乐|播客|杂志|报社|摄影|图片|漫画",
        text,
    ):
        return "media"
    current = CURRENT_PLATFORM_META.get(platform_key)
    if current and current.get("platformType") in PLATFORM_TYPE_LABELS:
        return current["platformType"]
    return "other"


def normalize_discovery_categories(
    categories: list[str],
    platform_type: str,
    text: str,
) -> list[str]:
    labels = {
        DISCOVERY_CATEGORY_LABELS[category]
        for category in categories
        if category in DISCOVERY_CATEGORY_LABELS
    }
    haystack = f"{text} {' '.join(categories)}".lower()
    if re.search(r"podcast|audio|music|播客|音频|音乐|电台|歌曲|歌单", haystack):
        labels.add("音视频")
    if re.search(r"live|直播", haystack):
        labels.add("直播")
    if re.search(r"pixiv|dribbble|photo|image|摄影|图片|插画|图文", haystack):
        labels.add("图片")
    if re.search(
        r"video|youtube|bilibili|视频|影视|电影|动画|每周必看",
        haystack,
    ):
        labels.add("音视频")
    if re.search(r"finance|stock|证券|股票|基金|财经|金融", haystack):
        labels.add("金融")
    if re.search(
        r"git|codeberg|gitea|gogs|docker|developer|dev\.?to|"
        r"stackoverflow|npm|pypi|rust|linux|software|程序|开发|代码",
        haystack,
    ):
        labels.add("编程")
    if re.search(
        r"release|update|driver|app.?store|fdroid|firefox|extension|"
        r"version|changelog|更新|版本|驱动|软件",
        haystack,
    ):
        labels.add("程序更新")
    if re.search(r"anime|manga|doujin|booru|danbooru|kitsu|漫画|二次元", haystack):
        labels.add("二次元")
    if re.search(
        r"amazon|ikea|deal|shop|mercari|price|discount|store|"
        r"购物|折扣|优惠|商品|商城",
        haystack,
    ):
        labels.add("购物")
    if re.search(r"journal|elsevier|research|academic|science|论文|期刊|科研", haystack):
        labels.add("科学期刊")
    if re.search(r"game|steam|游戏", haystack):
        labels.add("游戏")
    if not labels:
        if re.search(r"news|日报|周刊|新闻|资讯|媒体", haystack):
            labels.add("新媒体")
        elif platform_type == "social":
            labels.add("社交媒体")
        elif platform_type == "blog":
            labels.add("博客")
        elif platform_type == "community":
            labels.add("论坛")
        elif platform_type == "organization":
            labels.add("组织机构")
        elif platform_type == "media":
            labels.add("新媒体")
        else:
            labels.add("其他")
    return sorted(labels)


def choose_platform_subscription_type(
    platform_key: str,
    platform_type: str,
    rows: list[dict],
) -> tuple[str, str]:
    override_key = PLATFORM_SUBSCRIPTION_TYPE_OVERRIDES.get(platform_key)
    if override_key:
        return override_key, PLATFORM_SUBSCRIPTION_TYPE_LABELS[override_key]

    category_counts = Counter(
        category
        for row in rows
        for category in row.get("平台订阅类型线索", "").split("|")
        if category
        and category in PLATFORM_SUBSCRIPTION_TYPE_KEYS
        and category != "其他"
    )
    if category_counts:
        priority = {
            label: index
            for index, label in enumerate(PLATFORM_SUBSCRIPTION_TYPE_PRIORITY)
        }
        category = max(
            category_counts,
            key=lambda label: (
                category_counts[label],
                -priority.get(label, len(priority)),
            ),
        )
        return PLATFORM_SUBSCRIPTION_TYPE_KEYS[category], category

    fallback_labels = {
        "social": "社交媒体",
        "media": "新媒体",
        "search": "新媒体",
        "community": "论坛",
        "blog": "博客",
        "organization": "组织机构",
        "other": "其他",
    }
    category = fallback_labels.get(platform_type, "其他")
    return PLATFORM_SUBSCRIPTION_TYPE_KEYS[category], category


def assign_platform_subscription_types(rows: list[dict]):
    grouped: dict[str, list[dict]] = defaultdict(list)
    for row in rows:
        grouped[row["平台Key"]].append(row)
    for platform_key, platform_rows in grouped.items():
        subscription_type_key, subscription_type_name = (
            choose_platform_subscription_type(
                platform_key,
                platform_rows[0]["平台类型"],
                platform_rows,
            )
        )
        for row in platform_rows:
            row["平台订阅类型Key"] = subscription_type_key
            row["平台订阅类型"] = subscription_type_name


def row_platform_hosts(row: dict) -> set[str]:
    hosts = set()
    for field in (
        "原始Route或URL",
        "Route或Feed URL",
        "Feed或Route URL",
        "主页URL",
    ):
        value = str(row.get(field, "") or "")
        for candidate in re.split(r"[|；;,\s]+", value):
            candidate = candidate.strip()
            if not candidate.startswith(("http://", "https://")):
                continue
            host = normalize_host(urlsplit(candidate).hostname or "")
            if host and host not in SYNDICATION_HOSTS and not is_rsshub_host(host):
                hosts.add(host)
    return hosts


def infer_platform_region(
    platform_key: str,
    platform_name: str,
    rows: list[dict],
) -> str:
    if platform_key in DOMESTIC_PLATFORM_KEYS:
        return "国内平台"
    if platform_key in FOREIGN_PLATFORM_KEYS:
        return "国外平台"

    hosts = {
        host
        for row in rows
        for host in row_platform_hosts(row)
    }
    if any(
        host.endswith(DOMESTIC_HOST_SUFFIXES)
        or host in {"cn", "中国", "公司", "网络"}
        for host in hosts
    ):
        return "国内平台"

    if platform_key.startswith(("cn-", "china-")):
        return "国内平台"
    if re.search(r"[\u4e00-\u9fff]", platform_name):
        return "国内平台"
    return "国外平台"


def assign_platform_regions(*row_groups: list[dict]):
    grouped: dict[str, list[dict]] = defaultdict(list)
    for rows in row_groups:
        for row in rows:
            grouped[row["平台Key"]].append(row)
    for platform_key, rows in grouped.items():
        platform_name = choose_platform_name(
            platform_key,
            [row["平台名称"] for row in rows],
        )
        region = infer_platform_region(platform_key, platform_name, rows)
        for row in rows:
            row["平台区域"] = region


def platform_region_sort_key(row: dict) -> tuple:
    return (
        PLATFORM_REGION_ORDER[row["平台区域"]],
        row["平台名称"].lower(),
    )


def prepare_full_rss_output_rows(rows: list[dict]):
    for row in rows:
        platform_type_key = row.pop("平台类型")
        platform_type_name = row.pop("平台类型名称")
        row.pop("平台订阅类型线索", None)
        ordered = {
            "平台区域": row.pop("平台区域"),
            "平台Key": row.pop("平台Key"),
            "平台名称": row.pop("平台名称"),
            "平台主体类型Key": platform_type_key,
            "平台主体类型": platform_type_name,
            "平台订阅类型Key": row.pop("平台订阅类型Key"),
            "平台订阅类型": row.pop("平台订阅类型"),
        }
        ordered.update(row)
        row.clear()
        row.update(ordered)


def hot_mode(record: dict) -> str:
    reference_key = record.get("referenceKey", "")
    channel_key = record.get("channelKey", "")
    if is_actual_rss_record(record) or record.get("targetCollectMode") == "rss":
        return "adapter"
    for key in (reference_key, channel_key):
        if key in MODE_OVERRIDES:
            return MODE_OVERRIDES[key]
    mode = record.get("targetCollectMode", "")
    if mode in {"json", "html", "adapter"}:
        return mode
    return "adapter"


def hot_semantic_key(record: dict) -> str:
    platform, _ = resolve_platform(record)
    key = (record.get("referenceKey") or record.get("channelKey") or "").lower()
    name = compact(record.get("channelName")).lower()
    route = normalize_url(record.get("route", "")).lower()
    text = f"{key} {name} {route}"

    if platform == "36kr":
        return "quick" if re.search(r"quick|newsflash|快讯", text) else "hot-ranking"
    if platform == "51cto":
        return "recommended"
    if platform == "autohome":
        if "video" in text:
            return "video-ranking"
        if re.search(r"rank.*article|article.*rank|autohome_hot", text):
            return "article-ranking"
        if re.search(r"hot|rank", text):
            return "hot-ranking"
        return "news"
    if platform == "baidu":
        return "tv-ranking" if re.search(r"bd_tv|teleplay|电视剧", text) else "hot-search"
    if platform == "bilibili":
        if re.search(r"hot.?search|热搜", text):
            return "hot-search"
        if re.search(r"popular|hot.?video|热门视频", text):
            return "popular-video"
        return "video-ranking"
    if platform == "cls":
        if re.search(r"depth|深度", text):
            return "depth"
        if re.search(r"telegraph|电报", text):
            return "telegraph"
        return "hot-ranking"
    if platform == "dongchedi":
        return "news" if re.search(r"dcd_news|news", text) else "hot-search"
    if platform == "douban":
        if re.search(r"douban[_-]movic|douban[_-]movie|热门电影|新片榜", text):
            return "popular-movies"
        if re.search(r"douban[_-]group|group", text):
            return "group-curated"
    if platform == "github":
        return "trending-repositories"
    if platform == "hupu":
        if re.search(r"hupu_(cba|csl|fifa|kog|lol|nba|sports|valorant)", text):
            return key.replace("hupu_", "schedule-")
        return "hot-posts"
    if platform == "hellogithub":
        return "repository-ranking"
    if platform == "netease-news":
        return "hot-list"
    if platform == "qq-news":
        if re.search(r"weread|微信读书", text):
            return "weread-ranking"
        if re.search(r"/qq/ac/rank|动漫|漫画", text):
            return "comic-ranking"
        return "hot-list"
    if platform == "qqmusic":
        return "music-ranking"
    if platform == "kugou":
        return "music-ranking"
    if platform == "wallstreetcn":
        if re.search(r"live|quick|快讯", text):
            return "live"
        if re.search(r"news|最新", text):
            return "news"
        return "hot-ranking"
    if platform == "weibo":
        return "news" if re.search(r"wbnews|要闻", text) else "hot-search"
    if platform == "xueqiu":
        if re.search(r"stock_(sha|shb|sza|szb|cyb|hk|us)", text):
            return key.replace("stock_", "market-")
        if re.search(r"hotstock|hot-stock|热门股票", text):
            return "hot-stock"
        return "hot-posts"
    if platform == "zhihu":
        return "hot-list"

    if is_actual_rss_record(record):
        if re.fullmatch(r"[A-Za-z][A-Za-z0-9]+Bridge", route):
            bridge_key = record.get("referenceKey", "") or route
            return re.sub(r"[^a-z0-9\u4e00-\u9fff]+", "-", bridge_key.lower()).strip("-")
        route_key = re.sub(r"[^a-z0-9\u4e00-\u9fff]+", "-", route).strip("-")
        return route_key[:120] or re.sub(r"\W+", "-", name).strip("-") or key
    semantic = re.sub(r"[^a-z0-9\u4e00-\u9fff]+", "-", key).strip("-")
    return semantic or re.sub(r"\W+", "-", name).strip("-") or "default"


def source_evidence(record: dict) -> str:
    source_file = record.get("sourceFile", "")
    if not source_file:
        return ""
    if source_file not in SOURCE_TEXT_CACHE:
        path = Path(source_file)
        if path.is_file() and path.suffix.lower() in {".ts", ".tsx", ".js", ".py", ".vue"}:
            try:
                SOURCE_TEXT_CACHE[source_file] = path.read_text(
                    encoding="utf-8", errors="ignore"
                )[:20000]
            except OSError:
                SOURCE_TEXT_CACHE[source_file] = ""
        else:
            SOURCE_TEXT_CACHE[source_file] = ""
    return SOURCE_TEXT_CACHE[source_file]


def classify_hot_reference(record: dict) -> tuple[str, str]:
    project = normalize_project(record.get("referenceProject", ""))
    reference_key = record.get("referenceKey", "")
    channel_key = record.get("channelKey", "")
    text = " ".join(
        [
            reference_key,
            channel_key,
            compact(record.get("channelName")),
            compact(record.get("route")),
            compact(record.get("notes")),
            source_evidence(record),
        ]
    ).lower()
    if project in DISPLAY_ONLY_PROJECTS:
        return "展示引用", "前端展示配置，不构成独立采集实现；仅用于交叉验证渠道名称。"
    if record.get("referenceType") in {"platform-directory", "feed-directory"} and not record.get("route"):
        return "目录引用", "只有平台或 Feed 目录信息，没有可执行采集入口。"
    if reference_key in NON_HOTLIST_KEYS or channel_key in NON_HOTLIST_KEYS:
        return "非热榜时间流", "来源按发布时间、赛事、预警或普通资讯排序，不具备公共热榜语义。"
    if re.search(r"最新分享|综合早报|快讯|最新资讯|最新动态|气象预警|地震速报", text):
        return "非热榜时间流", "内容是时间流或事件流，不能作为公共热榜排名。"
    if re.search(
        r"rank|ranking|top|hot|popular|trending|leaderboard|热榜|热搜|热门|排行|最热|热帖|热映|热播|热议|点击榜|推荐榜|飙升榜|新片榜|榜单",
        text,
    ):
        return "公共热榜", "存在明确热门、排名、趋势或公共推荐语义。"
    return "公共精选", "参考实现提供公共有序列表，但热度值或官方排名证据不完整。"


def mode_priority(modes: set[str]) -> str:
    for mode in ("json", "html", "adapter"):
        if mode in modes:
            return mode
    return "adapter"


def choose_channel_name(platform_key: str, semantic_key: str, names: list[str]) -> str:
    override = CHANNEL_NAME_OVERRIDES.get((platform_key, semantic_key))
    if override:
        return override
    candidates = [
        name.strip()
        for name in names
        if name and name.strip() and name.strip().lower() not in {"unknown", platform_key}
    ]
    if not candidates:
        return semantic_key
    candidates.sort(
        key=lambda item: (
            not bool(re.search(r"[\u4e00-\u9fff]", item)),
            item.lower() == platform_key,
            len(item),
        )
    )
    return candidates[0]


def collect_hotlist_rows(catalog: list[dict]) -> tuple[list[dict], list[dict]]:
    candidates = [record for record in catalog if record.get("targetSurface") == "hotlist"]
    grouped: dict[tuple[str, str], list[dict]] = defaultdict(list)
    for record in candidates:
        platform_key, _ = resolve_platform(record)
        grouped[(platform_key, hot_semantic_key(record))].append(record)

    hotlist_rows = []
    review_rows = []
    for (platform_key, semantic_key), records in grouped.items():
        classifications = [classify_hot_reference(record) for record in records]
        class_counter = Counter(item[0] for item in classifications)
        if class_counter["公共热榜"]:
            business_class = "公共热榜"
        elif class_counter["公共精选"]:
            business_class = "公共精选"
        elif class_counter["非热榜时间流"]:
            business_class = "非热榜时间流"
        elif class_counter["展示引用"]:
            business_class = "展示引用"
        else:
            business_class = "目录引用"

        actual_records = [
            record
            for record in records
            if classify_hot_reference(record)[0] not in {"展示引用", "目录引用"}
        ]
        source_records = actual_records or records
        modes = {hot_mode(record) for record in source_records}
        rss_records = [record for record in source_records if is_actual_rss_record(record)]
        names = [record.get("channelName", "") for record in source_records]
        platform_names = [resolve_platform(record)[1] for record in source_records]
        categories = sorted(
            {
                category
                for record in records
                for category in as_categories(record.get("categories"))
                if category
            }
        )
        institution_types = sorted(
            {
                value
                for record in records
                for value in as_list(record.get("institutionTypes"))
                if value
            }
        )
        platform_type = infer_platform_type(
            platform_key,
            platform_names + names,
            categories,
            institution_types,
        )
        projects = sorted(
            {normalize_project(record.get("referenceProject", "")) for record in records}
        )
        source_files = sorted({record.get("sourceFile", "") for record in records if record.get("sourceFile")})
        routes = sorted(
            {
                normalize_url(value)
                for record in source_records
                for value in (record.get("route", ""), record.get("sourceUrl", ""))
                if normalize_url(value)
            }
        )
        matched_channels = sorted(
            {
                channel
                for record in records
                for channel in as_list(record.get("matchedCurrentChannels"))
            }
        )
        coverage = "已覆盖" if matched_channels or any(
            str(record.get("coverageStatus", "")).startswith("covered") for record in records
        ) else "未覆盖"
        lifecycle_values = {record.get("targetLifecycle", "") for record in records}
        lifecycle = (
            "disabled"
            if lifecycle_values == {"disabled"}
            else "active"
            if "active" in lifecycle_values
            else "candidate"
        )
        channel_name = choose_channel_name(platform_key, semantic_key, names)
        reason = next(
            (reason for cls, reason in classifications if cls == business_class),
            classifications[0][1],
        )
        recommendation = (
            "保留现有热榜渠道，合并多项目实现为主采集与 fallback。"
            if business_class in {"公共热榜", "公共精选"} and coverage == "已覆盖"
            else "新增热榜渠道；优先采用 JSON，其次 HTML，复杂协议或热榜型 RSS 使用 adapter。"
            if business_class in {"公共热榜", "公共精选"}
            else "移出公共热榜；若存在 RSS 则进入订阅目录，否则只作为普通资讯/事件来源候选。"
            if business_class == "非热榜时间流"
            else "不作为独立采集能力，只保留交叉引用。"
        )
        row = {
            "平台Key": platform_key,
            "平台名称": choose_platform_name(platform_key, platform_names),
            "平台类型": platform_type,
            "平台类型名称": PLATFORM_TYPE_LABELS[platform_type],
            "热榜渠道Key": semantic_key,
            "热榜渠道名称": channel_name,
            "业务结论": business_class,
            "建议主采集模式": mode_priority(modes),
            "可用采集模式": "|".join(sorted(modes)),
            "是否热榜型RSS": "是" if rss_records else "否",
            "RSS作为热榜方式": "adapter" if rss_records else "",
            "原始Route或URL": "|".join(routes),
            "入口类型": "|".join(sorted({record.get("referenceType", "") for record in source_records})),
            "参数": "|".join(
                sorted(
                    {
                        parameter
                        for record in source_records
                        for parameter in as_list(record.get("parameters"))
                    }
                )
            ),
            "排名或业务证据": reason,
            "来源项目": "|".join(projects),
            "来源文件": "|".join(source_files),
            "当前覆盖状态": coverage,
            "当前匹配渠道": "|".join(matched_channels),
            "生命周期": lifecycle,
            "机构类型": "|".join(institution_types),
            "NSFW": "是" if any(record.get("nsfw") for record in records) else "否",
            "建议动作": recommendation,
            "备注": "同一业务渠道按平台+榜单语义归并；来源项目不等于独立渠道。",
        }
        if business_class in {"公共热榜", "公共精选"}:
            hotlist_rows.append(row)
        else:
            review_rows.append(row)

    sort_key = lambda row: (row["平台名称"].lower(), row["热榜渠道名称"].lower())
    return sorted(hotlist_rows, key=sort_key), sorted(review_rows, key=sort_key)


def collect_hotpush_rss_records() -> list[dict]:
    source_path = REFERENCE_ROOT / "hotpush-main/backend/app/utils/sources.py"
    text = source_path.read_text(encoding="utf-8")
    records = []
    block_match = re.search(r"HOT_SOURCES\s*=\s*\{(?P<body>.*?)\n\}", text, re.S)
    if not block_match:
        return records
    entry_pattern = re.compile(
        r'"(?P<key>[^"]+)"\s*:\s*\{(?P<body>.*?)\n\s*\}',
        re.S,
    )
    for match in entry_pattern.finditer(block_match.group("body")):
        body = match.group("body")
        name_match = re.search(r'"name"\s*:\s*"([^"]+)"', body)
        route_match = re.search(r'"route"\s*:\s*"([^"]+)"', body)
        category_match = re.search(r'"category"\s*:\s*"([^"]+)"', body)
        if not route_match:
            continue
        route = route_match.group(1)
        key = match.group("key")
        records.append(
            {
                "referenceProject": "HotPush",
                "referenceType": "fixed-route" if route.startswith("/") else "feed",
                "referenceKey": key,
                "platformKey": key,
                "platformName": name_match.group(1) if name_match else key,
                "channelKey": key,
                "channelName": name_match.group(1) if name_match else key,
                "route": route if route.startswith("/") else "",
                "sourceUrl": route if route.startswith("http") else "",
                "parameters": [],
                "categories": [category_match.group(1)] if category_match else [],
                "nsfw": False,
                "targetSurface": (
                    "hotlist"
                    if re.search(r"热搜|热门|热榜|hot|best|trending|ranking", f"{key} {route} {body}", re.I)
                    else "subscription"
                ),
                "targetLifecycle": "candidate",
                "coverageStatus": "uncovered",
                "matchedCurrentChannels": [],
                "sourceFile": str(source_path),
                "notes": "HotPush 通过 RSSHub/直接 RSS 采集。",
            }
        )
    return records


def collect_rss_rows(catalog: list[dict]) -> list[dict]:
    rss_records = [record for record in catalog if is_actual_rss_record(record)]
    rss_records.extend(collect_hotpush_rss_records())
    for item in DIRECT_RSS_SOURCES:
        rss_records.append(
            {
                "referenceProject": item["sourceProject"],
                "referenceType": "feed",
                "referenceKey": item["platformKey"],
                "platformKey": item["platformKey"],
                "platformName": item["platformName"],
                "channelKey": item["platformKey"],
                "channelName": item["channelName"],
                "route": "",
                "sourceUrl": item["url"],
                "parameters": [],
                "categories": [],
                "nsfw": False,
                "targetSurface": "hotlist" if item.get("isHotlistRss") else "subscription",
                "targetLifecycle": "candidate",
                "coverageStatus": "uncovered",
                "matchedCurrentChannels": [],
                "sourceFile": str(REFERENCE_ROOT / item["sourceFile"].split("|")[0]),
                "notes": item.get("notes", ""),
            }
        )

    grouped: dict[str, list[dict]] = defaultdict(list)
    for record in rss_records:
        grouped[rss_identity(record)].append(record)

    rows = []
    for identity, records in grouped.items():
        resolved_platforms = [resolve_rss_platform(record) for record in records]
        platform_counts = Counter(item[0] for item in resolved_platforms)
        platform_key = max(
            platform_counts,
            key=lambda key: (
                platform_counts[key],
                key in CURRENT_PLATFORM_META,
                key in PLATFORM_NAMES,
            ),
        )
        platform_names = [
            name for key, name in resolved_platforms if key == platform_key and name
        ]
        channel_names = [record.get("channelName", "") for record in records]
        routes = sorted(
            {
                normalize_url(value)
                for record in records
                for value in (record.get("route", ""), record.get("sourceUrl", ""))
                if normalize_url(value)
            }
        )
        projects = sorted(
            {
                normalize_project(project)
                for record in records
                for project in compact(record.get("referenceProject")).split("|")
                if project
            }
        )
        categories = sorted(
            {
                category
                for record in records
                for category in as_categories(record.get("categories"))
                if category
            }
        )
        parameters = sorted(
            {
                parameter
                for record in records
                for parameter in as_list(record.get("parameters"))
                if parameter
            }
        )
        institution_types = sorted(
            {
                value
                for record in records
                for value in as_list(record.get("institutionTypes"))
                if value
            }
        )
        entry_types = {record.get("referenceType", "") for record in records}
        if "bridge-template" in entry_types:
            catalog_type = "Bridge模板"
        elif "route-template" in entry_types or "template-instance" in entry_types:
            catalog_type = "参数模板"
        elif "feed-directory" in entry_types:
            catalog_type = "Feed目录"
        else:
            catalog_type = "固定频道"
        is_hotlist_rss = any(record.get("targetSurface") == "hotlist" for record in records)
        lifecycle_values = {record.get("targetLifecycle", "") for record in records}
        nsfw = any(record.get("nsfw") for record in records)
        if nsfw:
            status = "disabled"
        elif catalog_type in {"参数模板", "Bridge模板", "Feed目录"}:
            status = "template"
        elif lifecycle_values == {"disabled"}:
            status = "disabled"
        elif "active" in lifecycle_values:
            status = "active"
        else:
            status = "candidate"
        matched_channels = sorted(
            {
                channel
                for record in records
                for channel in as_list(record.get("matchedCurrentChannels"))
            }
        )
        coverage = "已进入目录" if matched_channels or any(
            str(record.get("coverageStatus", "")).startswith("covered") for record in records
        ) else "尚未进入目录"
        channel_name = choose_channel_name(platform_key, identity, channel_names)
        platform_type = infer_platform_type(
            platform_key,
            platform_names + channel_names,
            categories,
            institution_types,
        )
        classification_text = " ".join([channel_name, *routes])
        discovery_categories = normalize_discovery_categories(
            categories,
            platform_type,
            classification_text,
        )
        if status == "disabled":
            recommendation = "禁用保留：保留平台、频道、来源和禁用原因，不进入用户订阅推荐。"
        elif catalog_type in {"参数模板", "Bridge模板"}:
            recommendation = "加入 RSS 模板目录；用户提供参数后生成可采集频道实例。"
        elif is_hotlist_rss:
            recommendation = "RSS 订阅目录完整保留；如系统转为公共热榜，另由 adapter 组织排名，不改变 RSS 原始入口。"
        else:
            recommendation = "加入系统 RSS 目录；仅在有用户订阅时调度采集。"
        rows.append(
            {
                "平台Key": platform_key,
                "平台名称": choose_platform_name(platform_key, platform_names),
                "平台类型": platform_type,
                "平台类型名称": PLATFORM_TYPE_LABELS[platform_type],
                "RSS渠道Key": identity.removeprefix("route:").removeprefix("url:")[:180],
                "RSS渠道名称": channel_name,
                "RSS来源类型": infer_rss_source_type(records),
                "Route或Feed URL": "|".join(routes),
                "目录类型": catalog_type,
                "参数": "|".join(parameters),
                "平台订阅类型线索": "|".join(discovery_categories),
                "原始分类": "|".join(categories),
                "是否热榜型RSS": "是" if is_hotlist_rss else "否",
                "公共热榜转换方式": "adapter" if is_hotlist_rss else "",
                "来源项目": "|".join(projects),
                "来源文件": "|".join(
                    sorted({record.get("sourceFile", "") for record in records if record.get("sourceFile")})
                ),
                "当前RSS目录状态": coverage,
                "当前匹配渠道": "|".join(matched_channels),
                "生命周期": status,
                "NSFW": "是" if nsfw else "否",
                "机构类型": "|".join(institution_types),
                "建议动作": recommendation,
                "备注": "|".join(
                    sorted({record.get("notes", "") for record in records if record.get("notes")})
                ),
            }
        )
    return sorted(rows, key=lambda row: (row["平台名称"].lower(), row["RSS渠道名称"].lower()))


REVIEW_DISPOSITION_ORDER = {
    "归并到RSS订阅目录": 0,
    "待补RSS订阅入口": 1,
    "待补真实采集入口": 2,
    "仅保留审计证据": 3,
    "不纳入灵感正式目录": 4,
}


def organize_review_rows(
    review_rows: list[dict],
    rss_rows: list[dict],
    hotlist_rows: list[dict],
):
    rss_targets = {
        ("36kr", "quick"): ("36kr", "资讯/快讯 RSS 模板", "快讯存在可参数化 RSS 入口，不再建立非热榜 JSON/HTML 渠道。"),
        ("aihot", "aihot"): ("aihot", "全部 AI 资讯", "已有固定 RSS Feed，可直接作为文章订阅频道。"),
        ("mihoyo", "genshin"): ("mihoyo", "米游社官方公告（原神，gids=2）", "原神是米哈游内容频道，不应作为独立平台。"),
        ("mihoyo", "honkai"): ("mihoyo", "米游社官方公告（崩坏3，gids=1）", "崩坏3是米哈游内容频道，不应作为独立平台。"),
        ("mihoyo", "starrail"): ("mihoyo", "米游社官方公告（星穹铁道，gids=6）", "星穹铁道是米哈游内容频道，不应作为独立平台。"),
        ("ithome", "ithome-xijiayi"): ("ithome", "专题 RSS 模板（喜加一）", "喜加一是 IT之家专题频道，不应作为独立平台。"),
        ("ithome", "itnews"): ("ithome", "分类资讯/最新资讯 RSS", "展示项目只提供页面引用，正式订阅入口由 IT之家 RSS 目录承载。"),
        ("v2ex", "v2ex-share"): ("v2ex", "首页/最新主题 RSS", "最新分享属于时间流，已有原生 Feed 和 RSSHub 模板。"),
        ("nmc", "weatheralarm"): ("nmc", "全国气象预警", "气象预警已有 RSSHub 参数模板，按地区实例化订阅。"),
        ("youtube", "youtube"): ("youtube", "频道/播放列表 RSS 模板", "目录引用合并到 YouTube 频道和播放列表订阅能力，不创建空渠道。"),
        ("wallstreetcn", "live"): ("wallstreetcn", "实时快讯", "快讯已有 RSSHub 模板，作为订阅时间流处理。"),
        ("wallstreetcn", "news"): ("wallstreetcn", "资讯", "最新资讯已有 RSSHub 模板，作为订阅时间流处理。"),
        ("cea", "earthquake"): ("cea", "中国地震台/中国地震局", "地震速报已有 RSSHub 模板，不进入公共热榜。"),
        ("fastbull", "fastbull-news"): ("fastbull", "News", "头条资讯已有 RSSHub 频道，作为文章订阅处理。"),
        ("fastbull", "fastbull-express"): ("fastbull", "实时财经快讯", "财经快讯已有 RSSHub 模板，作为文章订阅处理。"),
        ("thepaper", "pengpai"): ("thepaper", "频道/栏目 RSS 模板", "展示引用合并到澎湃新闻频道和栏目订阅能力。"),
        ("huxiu", "huxiu"): ("huxiu", "资讯", "普通资讯时间流已有 RSSHub 频道和栏目模板。"),
        ("chongbuluo", "chongbuluo-latest"): ("chongbuluo", "最新主题/最新发表", "最新主题已有原生 RSS 和 RSSHub 路由。"),
        ("cls", "depth"): ("cls", "深度", "深度文章已有 RSSHub 参数模板。"),
        ("cls", "telegraph"): ("cls", "电报/财联社快讯", "电报已有 RSSHub 模板和固定 Feed 候选。"),
        ("pcbeta", "pcbeta-windows11"): ("pcbeta", "Windows 11", "远景论坛 Windows 11 板块已有固定 RSS。"),
    }
    rss_pending_targets = {
        ("mktnews", "mktnews-flash"): "财经快讯当前没有真实 RSS；找到官方 Feed、RSSHub 路由或稳定转换 Feed 后才能进入订阅目录。",
        ("dongchedi", "news"): "汽车资讯当前只有普通 HTML 时间流；找到真实 RSS 后才能作为用户订阅频道。",
        ("autohome", "news"): "汽车资讯当前只有普通 HTML 时间流；找到真实 RSS 后才能作为用户订阅频道。",
    }
    audit_targets = {
        ("douyin", "douyinhot"): (
            "公共热榜",
            "douyin",
            "抖音热榜",
            "该记录只是前端展示引用；真实抖音热榜渠道已经存在，不重复建渠道。",
        ),
        ("chongbuluo", "chongbluo"): (
            "公共热榜/RSS订阅",
            "chongbuluo",
            "最热/最新主题",
            "该记录只是展示引用；虫部落热榜和 RSS 最新主题均已有真实入口。",
        ),
    }
    implemented_targets = {
        ("weibo", "news"): (
            "公共热榜/RSS订阅",
            "weibo",
            "weibo-news",
            "已通过自建 RSSHub /weibo/search/news 接入微博要闻，复用微博访客 Cookie 能力，并保留 Feed 顺序和原始热度。",
        ),
    }
    excluded_keys = {
        ("hupu", "schedule-cba"),
        ("hupu", "schedule-csl"),
        ("hupu", "schedule-fifa"),
        ("hupu", "schedule-kog"),
        ("hupu", "schedule-lol"),
        ("hupu", "schedule-nba"),
        ("hupu", "schedule-sports"),
        ("hupu", "schedule-valorant"),
    }

    rss_platforms = {row["平台Key"] for row in rss_rows}
    hotlist_platforms = {row["平台Key"] for row in hotlist_rows}
    for row in review_rows:
        key = (row["平台Key"], row["热榜渠道Key"])
        target_platform_key = row["平台Key"]
        target_platform_name = row["平台名称"]
        linked_channel = ""

        if key in rss_targets:
            target_platform_key, linked_channel, explanation = rss_targets[key]
            if target_platform_key not in rss_platforms:
                raise ValueError(f"非热榜条目的 RSS 目标平台不存在: {key} -> {target_platform_key}")
            disposition = "归并到RSS订阅目录"
            target_business = "RSS订阅"
            target_platform_name = PLATFORM_NAMES.get(target_platform_key, target_platform_name)
            formal_status = "是（关联已有 RSS 目录记录）"
            action = "不新增非热榜渠道；将来源证据归并到关联 RSS 渠道。"
        elif key in rss_pending_targets:
            disposition = "待补RSS订阅入口"
            target_business = "RSS订阅"
            linked_channel = "待找到真实 RSS"
            formal_status = "否"
            explanation = rss_pending_targets[key]
            action = "保留来源线索；找到并验证真实 RSS 后再进入订阅目录，当前不采集。"
        elif key in implemented_targets:
            (
                target_business,
                target_platform_key,
                linked_channel,
                explanation,
            ) = implemented_targets[key]
            disposition = "已补正式渠道"
            target_platform_name = PLATFORM_NAMES.get(
                target_platform_key,
                target_platform_name,
            )
            formal_status = "是"
            action = "保留正式渠道，按热榜节奏持续采集并纳入运行时验证。"
        elif key in audit_targets:
            target_business, target_platform_key, linked_channel, explanation = audit_targets[key]
            if (
                target_platform_key not in rss_platforms
                and target_platform_key not in hotlist_platforms
            ):
                raise ValueError(f"非热榜条目的审计目标平台不存在: {key} -> {target_platform_key}")
            disposition = "仅保留审计证据"
            target_platform_name = PLATFORM_NAMES.get(target_platform_key, target_platform_name)
            formal_status = "不新增（关联已有正式渠道）"
            action = "不创建新渠道；仅作为现有正式渠道的交叉验证证据。"
        elif key in excluded_keys:
            disposition = "不纳入灵感正式目录"
            target_business = "不进入灵感模块"
            linked_channel = "无"
            formal_status = "否"
            explanation = "赛事赛程和比赛结果属于事件服务，不是热榜、RSS订阅或系统推荐内容。"
            action = "不进入正式渠道；仅保留源码审计记录，未来有体育事件模块时再单独评估。"
        else:
            raise ValueError(f"非热榜条目缺少明确处置规则: {key}")

        organized = {}
        for field, value in row.items():
            organized[field] = value
            if field == "业务结论":
                organized["最终处置"] = disposition
                organized["目标业务"] = target_business
                organized["目标平台Key"] = target_platform_key
                organized["目标平台名称"] = target_platform_name
                organized["关联正式渠道"] = linked_channel
                organized["正式目录状态"] = formal_status
                organized["处置说明"] = explanation
            elif field == "建议动作":
                organized[field] = action
        row.clear()
        row.update(organized)


def harmonize_platform_types(*row_groups: list[dict]):
    grouped: dict[str, list[dict]] = defaultdict(list)
    for rows in row_groups:
        for row in rows:
            grouped[row["平台Key"]].append(row)

    for platform_key, rows in grouped.items():
        platform_name = choose_platform_name(
            platform_key,
            [row.get("平台名称", "") for row in rows],
        )
        if platform_key in PLATFORM_TYPE_OVERRIDES:
            platform_type = PLATFORM_TYPE_OVERRIDES[platform_key]
        else:
            inferred = [
                row["平台类型"]
                for row in rows
                if row.get("平台类型") in PLATFORM_TYPE_LABELS
                and row["平台类型"] != "other"
            ]
            if inferred:
                counts = Counter(inferred)
                current_type = CURRENT_PLATFORM_META.get(platform_key, {}).get(
                    "platformType"
                )
                platform_type = max(
                    counts,
                    key=lambda item: (
                        counts[item],
                        item == current_type,
                        item == "organization",
                        item == "blog",
                        item == "social",
                        item == "community",
                        item == "media",
                    ),
                )
            else:
                current_type = CURRENT_PLATFORM_META.get(platform_key, {}).get(
                    "platformType"
                )
                platform_type = (
                    current_type
                    if current_type in PLATFORM_TYPE_LABELS
                    else "other"
                )
        for row in rows:
            row["平台名称"] = platform_name
            row["平台类型"] = platform_type
            row["平台类型名称"] = PLATFORM_TYPE_LABELS[platform_type]


def consolidate_platform_identities(*row_groups: list[dict]):
    grouped: dict[str, list[dict]] = defaultdict(list)
    for rows in row_groups:
        for row in rows:
            platform_name = compact(row.get("平台名称"))
            normalized_name = re.sub(
                r"[^a-z0-9\u4e00-\u9fff]+",
                "",
                platform_name.lower(),
            )
            if (
                normalized_name
                and not is_dirty_platform_name(platform_name)
            ):
                grouped[normalized_name].append(row)

    for normalized_name, rows in grouped.items():
        platform_keys = {row["平台Key"] for row in rows}
        if len(platform_keys) <= 1:
            continue

        known_keys = {
            key
            for key in platform_keys
            if key in CURRENT_PLATFORM_META or key in PLATFORM_NAMES
        }

        def key_score(platform_key: str) -> tuple[int, int, int, int]:
            normalized_key = re.sub(
                r"[^a-z0-9\u4e00-\u9fff]+",
                "",
                platform_key.lower(),
            )
            exact_name_match = int(
                normalized_key == normalized_name
                or normalized_key.removesuffix("com") == normalized_name.removesuffix("com")
            )
            return (
                exact_name_match,
                int(platform_key in CURRENT_PLATFORM_META),
                int(platform_key in PLATFORM_NAMES),
                -len(platform_key),
            )

        canonical_key = max(platform_keys, key=key_score)
        canonical_name = choose_platform_name(
            canonical_key,
            [row.get("平台名称", "") for row in rows],
        )
        for row in rows:
            row["平台Key"] = canonical_key
            row["平台名称"] = canonical_name


def refresh_rss_classifications(rss_rows: list[dict]):
    for row in rss_rows:
        categories = [
            category
            for category in row.get("原始分类", "").split("|")
            if category
        ]
        classification_text = " ".join(
            [
                row.get("平台名称", ""),
                row.get("RSS渠道名称", ""),
                row.get("Route或Feed URL", ""),
            ]
        )
        if row.get("平台订阅类型线索") in {"", "其他"}:
            row["平台订阅类型线索"] = "|".join(
                normalize_discovery_categories(
                    categories,
                    row["平台类型"],
                    classification_text,
                )
            )


def infer_candidate_platform_type(row: dict) -> str:
    text = " ".join(
        [
            row.get("建议平台Key", ""),
            row.get("建议平台名称", ""),
            row.get("RSS渠道名称", ""),
            row.get("建议平台订阅类型", ""),
            row.get("原始分类", ""),
        ]
    ).lower()
    if re.search(r"政府|大学|学校|组织|机构|科学期刊|研究|学术", text):
        return "organization"
    if re.search(r"社交|微博|twitter|mastodon|facebook|instagram|telegram", text):
        return "social"
    if re.search(r"博客|blog", text):
        return "blog"
    if re.search(r"论坛|社区|编程|开发|代码|游戏|github|gitlab|v2ex", text):
        return "community"
    if re.search(r"媒体|新闻|资讯|音频|视频|图片|设计|阅读|金融|购物|直播|播客", text):
        return "media"
    return infer_platform_type(
        row.get("建议平台Key", ""),
        [row.get("建议平台名称", ""), row.get("RSS渠道名称", "")],
        [row.get("建议平台订阅类型", ""), row.get("原始分类", "")],
        [],
    )


def build_full_rss_rows(
    rss_rows: list[dict],
    github_candidate_rows: list[dict],
) -> list[dict]:
    rows = []
    for row in rss_rows:
        lifecycle = row["生命周期"]
        rows.append(
            {
                "平台Key": row["平台Key"],
                "平台名称": row["平台名称"],
                "平台类型": row["平台类型"],
                "平台类型名称": row["平台类型名称"],
                "平台订阅类型线索": row["平台订阅类型线索"],
                "RSS渠道Key": row["RSS渠道Key"],
                "RSS渠道名称": row["RSS渠道名称"],
                "Feed或Route URL": row["Route或Feed URL"],
                "主页URL": "未记录",
                "Feed身份": row["RSS渠道Key"],
                "RSS来源类型": row["RSS来源类型"],
                "目录类型": row["目录类型"],
                "参数": row["参数"] or "无",
                "是否热榜型RSS": row["是否热榜型RSS"],
                "公共热榜转换方式": row["公共热榜转换方式"] or "无",
                "数据层级": "参考项目RSS目录",
                "与现有目录关系": "已在梳理目录",
                "跨项目重复数": max(1, len(row["来源项目"].split("|"))),
                "来源项目": row["来源项目"],
                "来源标题别名": row["RSS渠道名称"],
                "上游健康状态": "未记录",
                "验证状态": (
                    "已接入"
                    if row["当前RSS目录状态"] == "已进入目录" or lifecycle == "active"
                    else "待验证"
                ),
                "当前RSS目录状态": row["当前RSS目录状态"],
                "当前匹配渠道": row["当前匹配渠道"] or "无",
                "生命周期": lifecycle,
                "优先级": (
                    "高"
                    if lifecycle == "active"
                    else "低"
                    if lifecycle == "disabled"
                    else "中"
                ),
                "NSFW": row["NSFW"],
                "机构类型": row["机构类型"] or "无",
                "原始分类": row["原始分类"] or "未分类",
                "来源文件或仓库": row["来源文件"] or "未记录",
                "建议动作": row["建议动作"],
                "备注": row["备注"] or "无",
            }
        )

    for row in github_candidate_rows:
        platform_key, platform_name = infer_platform_identity(
            row["Feed URL"],
            row["主页URL"],
            row["RSS渠道名称"],
            row["建议平台Key"],
            row["建议平台名称"],
            {
                **{
                    key: compact(meta.get("platformName"))
                    for key, meta in CURRENT_PLATFORM_META.items()
                    if meta.get("platformName")
                },
                **PLATFORM_NAMES,
            },
        )
        platform_key = normalize_platform_key(platform_key)
        platform_name = choose_platform_name(
            platform_key,
            [platform_name, row["建议平台名称"]],
        )
        platform_type = infer_candidate_platform_type(row)
        rows.append(
            {
                "平台Key": platform_key,
                "平台名称": platform_name,
                "平台类型": platform_type,
                "平台类型名称": PLATFORM_TYPE_LABELS[platform_type],
                "平台订阅类型线索": row["建议平台订阅类型"] or "其他",
                "RSS渠道Key": row["Feed身份"],
                "RSS渠道名称": row["RSS渠道名称"],
                "Feed或Route URL": row["Feed URL"],
                "主页URL": row["主页URL"] or "未记录",
                "Feed身份": row["Feed身份"],
                "RSS来源类型": row["来源类型"],
                "目录类型": "固定频道候选",
                "参数": "无",
                "是否热榜型RSS": "待判断",
                "公共热榜转换方式": "待判断",
                "数据层级": "GitHub新增候选",
                "与现有目录关系": row["与现有目录关系"],
                "跨项目重复数": row["跨GitHub项目重复数"] or "1",
                "来源项目": row["来源项目"],
                "来源标题别名": row["来源标题别名"] or row["RSS渠道名称"],
                "上游健康状态": row["上游健康状态"] or "未记录",
                "验证状态": row["验证状态"] or "待验证",
                "当前RSS目录状态": "新增候选，未进入初始化目录",
                "当前匹配渠道": "无",
                "生命周期": row["生命周期"],
                "优先级": row["优先级"] or "中",
                "NSFW": "未标记",
                "机构类型": "未标记",
                "原始分类": row["原始分类"] or "未分类",
                "来源文件或仓库": row["来源文件或仓库"],
                "建议动作": row["推荐动作"],
                "备注": row["备注"] or "无",
            }
        )
    return rows


def build_platform_summary(hotlist_rows: list[dict], rss_rows: list[dict]) -> list[dict]:
    grouped = defaultdict(lambda: {"names": [], "hot": [], "rss": []})
    for row in hotlist_rows:
        grouped[row["平台Key"]]["names"].append(row["平台名称"])
        grouped[row["平台Key"]]["hot"].append(row)
    for row in rss_rows:
        grouped[row["平台Key"]]["names"].append(row["平台名称"])
        grouped[row["平台Key"]]["rss"].append(row)

    result = []
    for platform_key, values in grouped.items():
        hot_rows = values["hot"]
        rss_platform_rows = values["rss"]
        all_rows = hot_rows + rss_platform_rows
        platform_types = [
            row["平台类型"]
            for row in all_rows
            if row.get("平台类型") in PLATFORM_TYPE_LABELS
        ]
        platform_type = (
            PLATFORM_TYPE_OVERRIDES[platform_key]
            if platform_key in PLATFORM_TYPE_OVERRIDES
            else Counter(platform_types).most_common(1)[0][0]
            if platform_types
            else "other"
        )
        subscription_type_key = (
            rss_platform_rows[0]["平台订阅类型Key"]
            if rss_platform_rows
            else "none"
        )
        subscription_type_name = (
            rss_platform_rows[0]["平台订阅类型"]
            if rss_platform_rows
            else PLATFORM_SUBSCRIPTION_TYPE_LABELS["none"]
        )
        projects = sorted(
            {
                project
                for row in hot_rows + rss_platform_rows
                for project in row["来源项目"].split("|")
                if project
            }
        )
        result.append(
            {
                "平台区域": all_rows[0]["平台区域"],
                "平台Key": platform_key,
                "平台名称": choose_platform_name(platform_key, values["names"]),
                "平台主体类型Key": platform_type,
                "平台主体类型": PLATFORM_TYPE_LABELS[platform_type],
                "平台订阅类型Key": subscription_type_key,
                "平台订阅类型": subscription_type_name,
                "正式热榜渠道数": len(hot_rows),
                "公共热榜数": sum(row["业务结论"] == "公共热榜" for row in hot_rows),
                "公共精选数": sum(row["业务结论"] == "公共精选" for row in hot_rows),
                "RSS全量渠道数": len(rss_platform_rows),
                "参考项目RSS数": sum(
                    row["数据层级"] == "参考项目RSS目录" for row in rss_platform_rows
                ),
                "GitHub新增候选数": sum(
                    row["数据层级"] == "GitHub新增候选" for row in rss_platform_rows
                ),
                "热榜型RSS数": sum(row["是否热榜型RSS"] == "是" for row in rss_platform_rows),
                "RSS固定频道数": sum(row["目录类型"] == "固定频道" for row in rss_platform_rows),
                "RSS模板数": sum(row["目录类型"] in {"参数模板", "Bridge模板"} for row in rss_platform_rows),
                "来源项目": "|".join(projects),
                "当前接入概况": (
                    "热榜与RSS"
                    if hot_rows and rss_platform_rows
                    else "仅热榜"
                    if hot_rows
                    else "仅RSS"
                ),
                "备注": "订阅发现类型属于平台；RSS 渠道无固定类型，用户灵感类型保存在关注关系。",
            }
        )
    return sorted(result, key=platform_region_sort_key)


def build_platform_hotlist_relations(hotlist_rows: list[dict]) -> list[dict]:
    return [
        {
            "平台区域": row["平台区域"],
            "平台Key": row["平台Key"],
            "平台名称": row["平台名称"],
            "热榜渠道Key": row["热榜渠道Key"],
            "热榜渠道名称": row["热榜渠道名称"],
            "榜单类型": row["业务结论"],
            "采集模式": row["建议主采集模式"],
            "是否热榜型RSS": row["是否热榜型RSS"],
            "原始Route或URL": row["原始Route或URL"],
            "来源项目": row["来源项目"],
            "当前覆盖状态": row["当前覆盖状态"],
            "生命周期": row["生命周期"],
            "建议动作": row["建议动作"],
        }
        for row in hotlist_rows
    ]


def extract_rss_route_path(value: str) -> str:
    route = (value or "").split("|", 1)[0].strip()
    if route.startswith("rsshub://"):
        parts = urlsplit(route)
        return f"/{parts.netloc}{parts.path}"
    if route.startswith(("http://", "https://")):
        return urlsplit(route).path
    if route.startswith("/"):
        return route
    return ""


def parse_rss_template_segments(value: str) -> list[str] | None:
    path = extract_rss_route_path(value)
    if not path or "*" in path:
        return None
    segments = [segment for segment in path.strip("/").split("/") if segment]
    parameter_keys = {
        re.sub(r"[^a-z0-9].*$", "", segment[1:].rstrip("?").lower())
        for segment in segments
        if segment.startswith(":")
    }
    if not parameter_keys.intersection(RSS_IDENTITY_PARAMETER_KEYS):
        return None
    return segments


def rss_route_matches_template(template_segments: list[str], route_value: str) -> bool:
    route_path = extract_rss_route_path(route_value)
    if not route_path:
        return False
    route_segments = [
        segment for segment in route_path.strip("/").split("/") if segment
    ]
    route_index = 0
    for template_segment in template_segments:
        is_parameter = template_segment.startswith(":")
        is_optional = is_parameter and template_segment.endswith("?")
        if is_parameter:
            if route_index < len(route_segments):
                route_index += 1
            elif not is_optional:
                return False
            continue
        if (
            route_index >= len(route_segments)
            or template_segment.lower() != route_segments[route_index].lower()
        ):
            return False
        route_index += 1
    return route_index == len(route_segments)


def build_rss_template_index(
    rss_rows: list[dict],
) -> tuple[dict[str, dict], dict[str, list[tuple[dict, list[str]]]]]:
    templates_by_key = {}
    templates_by_platform = defaultdict(list)
    for row in rss_rows:
        if row["目录类型"] not in RSS_TEMPLATE_DIRECTORY_TYPES:
            continue
        templates_by_key[row["RSS渠道Key"]] = row
        segments = parse_rss_template_segments(row["Feed或Route URL"])
        if not segments:
            continue
        templates_by_platform[row["平台Key"]].append((row, segments))
    return templates_by_key, templates_by_platform


def build_synthetic_rss_templates(rss_rows: list[dict]) -> list[dict]:
    specs = [
        {
            "channel_key": "template:github:releases",
            "platform_key": "github",
            "platform_name": "GitHub",
            "platform_type": "community",
            "channel_name": "仓库 Releases",
            "route": "https://github.com/:owner/:repo/releases.atom",
            "parameters": "owner|repo",
            "category": "程序更新|编程",
            "source_type": "原生 Atom 模板",
            "pattern": r"^https?://github\.com/[^/]+/[^/]+/releases\.atom(?:[?#].*)?$",
        },
        {
            "channel_key": "template:github:commits",
            "platform_key": "github",
            "platform_name": "GitHub",
            "platform_type": "community",
            "channel_name": "仓库 Commits",
            "route": "https://github.com/:owner/:repo/commits/:branch.atom",
            "parameters": "owner|repo|branch",
            "category": "程序更新|编程",
            "source_type": "原生 Atom 模板",
            "pattern": r"^https?://github\.com/[^/]+/[^/]+/commits/[^/]+\.atom(?:[?#].*)?$",
        },
        {
            "channel_key": "template:reddit:subreddit",
            "platform_key": "reddit",
            "platform_name": "Reddit",
            "platform_type": "community",
            "channel_name": "Subreddit",
            "route": "https://www.reddit.com/r/:subreddit/.rss",
            "parameters": "subreddit",
            "category": "论坛|社交媒体",
            "source_type": "原生 RSS 模板",
            "pattern": r"^https?://(?:www\.)?reddit\.com/r/[^/?#]+(?:/)?(?:\.rss)?(?:[?#].*)?$",
        },
        {
            "channel_key": "template:wechat:wechat2rss",
            "platform_key": "wechat",
            "platform_name": "微信公众号",
            "platform_type": "social",
            "channel_name": "公众号 RSS",
            "route": "https://wechat2rss.xlab.app/feed/:feedId.xml",
            "parameters": "providerHost|feedId 或完整 RSS URL",
            "category": "新媒体|社交媒体",
            "source_type": "Wechat2RSS 模板",
            "pattern": (
                r"^https?://(?:wechat2rss\.(?:xlab\.app|bestblogs\.dev)/feed/"
                r"[0-9a-f]+\.xml|werss\.bestblogs\.dev/feeds/[^/?#]+\.atom)"
                r"(?:[?#].*)?$"
            ),
        },
        {
            "channel_key": "template:wechat:anyfeeder",
            "platform_key": "wechat",
            "platform_name": "微信公众号",
            "platform_type": "social",
            "channel_name": "公众号 RSS（AnyFeeder）",
            "route": "https://plink.anyfeeder.com/weixin/:accountId",
            "parameters": "accountId 或完整 RSS URL",
            "category": "新媒体|社交媒体",
            "source_type": "AnyFeeder 模板",
            "pattern": (
                r"^https?://plink\.anyfeeder\.com/weixin/[^/?#]+"
                r"(?:[?#].*)?$"
            ),
        },
        {
            "channel_key": "template:cnblogs:user-id",
            "platform_key": "cnblogs",
            "platform_name": "博客园",
            "platform_type": "blog",
            "channel_name": "用户博客（数字 ID）",
            "route": "https://feed.cnblogs.com/blog/u/:userId/rss",
            "parameters": "userId",
            "category": "博客|编程",
            "source_type": "原生 RSS 模板",
            "pattern": r"^https?://feed\.cnblogs\.com/blog/u/\d+/rss/?(?:[?#].*)?$",
        },
        {
            "channel_key": "template:cnblogs:username",
            "platform_key": "cnblogs",
            "platform_name": "博客园",
            "platform_type": "blog",
            "channel_name": "用户博客（用户名）",
            "route": "https://www.cnblogs.com/:username/rss",
            "parameters": "username",
            "category": "博客|编程",
            "source_type": "原生 RSS 模板",
            "pattern": r"^https?://(?:www\.)?cnblogs\.com/[^/?#]+/rss/?(?:[?#].*)?$",
        },
        {
            "channel_key": "template:substack:publication",
            "platform_key": "substack",
            "platform_name": "Substack",
            "platform_type": "blog",
            "channel_name": "Publication",
            "route": "https://:publication.substack.com/feed",
            "parameters": "publication",
            "category": "Newsletter|博客",
            "source_type": "原生 RSS 模板",
            "pattern": (
                r"^https?://(?!api\.)[^./]+\.substack\.com/feed/?"
                r"(?:[?#].*)?$"
            ),
        },
        {
            "channel_key": "template:blogger:blog",
            "platform_key": "blogger",
            "platform_name": "Blogger",
            "platform_type": "blog",
            "channel_name": "博客账号",
            "route": "https://:blog.blogspot.com/feeds/posts/default",
            "parameters": "blog",
            "category": "博客",
            "source_type": "原生 Atom 模板",
            "pattern": r"^https?://[^./]+\.blogspot\.com/(?:feeds/posts/default|atom\.xml|rss\.xml)(?:[?#].*)?$",
        },
        {
            "channel_key": "template:wordpress:site",
            "platform_key": "wordpress",
            "platform_name": "WordPress.com",
            "platform_type": "blog",
            "channel_name": "站点 Feed",
            "route": "https://:site.wordpress.com/feed",
            "parameters": "site",
            "category": "博客",
            "source_type": "原生 RSS 模板",
            "pattern": r"^https?://[^./]+\.wordpress\.com/(?:feed/?)?(?:[?#].*)?$",
        },
    ]
    templates = []
    for spec in specs:
        matching_rows = [
            row
            for row in rss_rows
            if re.match(spec["pattern"], row["Feed或Route URL"], re.IGNORECASE)
        ]
        if not matching_rows:
            continue
        source_projects = sorted(
            {
                project
                for row in matching_rows
                for project in row["来源项目"].split("|")
                if project
            }
        )
        subscription_type_key = PLATFORM_SUBSCRIPTION_TYPE_OVERRIDES.get(
            spec["platform_key"],
            matching_rows[0]["平台订阅类型Key"],
        )
        templates.append(
            {
                "平台Key": spec["platform_key"],
                "平台名称": spec["platform_name"],
                "平台区域": matching_rows[0]["平台区域"],
                "平台类型": spec["platform_type"],
                "平台类型名称": PLATFORM_TYPE_LABELS[spec["platform_type"]],
                "平台订阅类型Key": subscription_type_key,
                "平台订阅类型": PLATFORM_SUBSCRIPTION_TYPE_LABELS[
                    subscription_type_key
                ],
                "RSS渠道Key": spec["channel_key"],
                "RSS渠道名称": spec["channel_name"],
                "Feed或Route URL": spec["route"],
                "主页URL": "未记录",
                "Feed身份": spec["channel_key"],
                "RSS来源类型": spec["source_type"],
                "目录类型": "参数模板",
                "参数": spec["parameters"],
                "是否热榜型RSS": "否",
                "公共热榜转换方式": "无",
                "数据层级": "归一化业务模板",
                "与现有目录关系": "由全量实例归一化生成",
                "跨项目重复数": str(len(source_projects)),
                "来源项目": "|".join(source_projects),
                "来源标题别名": spec["channel_name"],
                "上游健康状态": "未记录",
                "验证状态": "待验证",
                "当前RSS目录状态": "模板待接入",
                "当前匹配渠道": "无",
                "生命周期": "template",
                "优先级": "高",
                "NSFW": "未标记",
                "机构类型": "无",
                "原始分类": spec["category"],
                "来源文件或仓库": "由 RSS 全量实例归一化生成",
                "建议动作": "保留参数模板；用户填写参数后创建或复用实际频道。",
                "备注": "原始具体实例保留在 RSS 全量渠道审计表。",
            }
        )
    return templates


def find_rss_parameter_template(
    row: dict,
    templates_by_key: dict[str, dict],
    templates_by_platform: dict[str, list[tuple[dict, list[str]]]],
) -> dict | None:
    if parse_rss_template_segments(row["Feed或Route URL"]):
        return None

    if row["平台Key"] == "twitter":
        if "api.xgo.ing/rss/user/" in row["Feed或Route URL"].lower():
            return templates_by_key.get("/twitter/user/:id/:routeparams?")
        if (
            row["RSS渠道Key"]
            in {
                "bridge:TwitterBridge:By username",
                "bridge:TwitterV2Bridge:By username",
            }
        ):
            return templates_by_key.get("/twitter/user/:id/:routeparams?")

    route = row["Feed或Route URL"].lower()
    special_template_keys = [
        (
            route.startswith("https://medium.com/feed/"),
            "/medium/feed/:user",
        ),
        (
            bool(
                re.match(
                    r"^https?://(?:www\.)?youtube\.com/feeds/videos\.xml"
                    r"\?channel_id=",
                    route,
                )
            ),
            "/youtube/channel/:id/:routeparams?",
        ),
        (
            bool(
                re.match(
                    r"^https?://(?:www\.)?ximalaya\.com/album/\d+\.xml",
                    route,
                )
            ),
            "/ximalaya/:type/:id/:all/:shownote?",
        ),
        (
            bool(
                re.match(
                    r"^https?://[^/]+/ximalaya/album/[^/?#]+",
                    route,
                )
            )
            or bool(
                re.match(
                    r"^/ximalaya/album/[^/?#]+",
                    extract_rss_route_path(row["Feed或Route URL"]).lower(),
                )
            ),
            "/ximalaya/:type/:id/:all/:shownote?",
        ),
        (
            bool(
                re.match(
                    r"^https?://blog\.csdn\.net/[^/]+/rss/list",
                    route,
                )
            ),
            "/csdn/blog/:user",
        ),
        (
            bool(
                re.match(
                    r"^https?://github\.com/[^/]+/[^/]+/releases\.atom",
                    route,
                )
            ),
            "template:github:releases",
        ),
        (
            bool(
                re.match(
                    r"^https?://github\.com/[^/]+/[^/]+/commits/[^/]+\.atom",
                    route,
                )
            ),
            "template:github:commits",
        ),
        (
            bool(
                re.match(
                    r"^https?://(?:www\.)?reddit\.com/r/[^/?#]+",
                    route,
                )
            ),
            "template:reddit:subreddit",
        ),
        (
            route.startswith(
                (
                    "https://wechat2rss.xlab.app/feed/",
                    "https://wechat2rss.bestblogs.dev/feed/",
                    "https://werss.bestblogs.dev/feeds/",
                )
            ),
            "template:wechat:wechat2rss",
        ),
        (
            route.startswith("https://plink.anyfeeder.com/weixin/"),
            "template:wechat:anyfeeder",
        ),
        (
            bool(
                re.match(
                    r"^https?://feed\.cnblogs\.com/blog/u/\d+/rss",
                    route,
                )
            ),
            "template:cnblogs:user-id",
        ),
        (
            bool(
                re.match(
                    r"^https?://(?:www\.)?cnblogs\.com/[^/?#]+/rss",
                    route,
                )
            ),
            "template:cnblogs:username",
        ),
        (
            bool(
                re.match(
                    r"^https?://(?!api\.)[^./]+\.substack\.com/feed/?"
                    r"(?:[?#].*)?$",
                    route,
                )
            ),
            "template:substack:publication",
        ),
        (
            bool(
                re.match(
                    r"^https?://[^./]+\.blogspot\.com/"
                    r"(?:feeds/posts/default|atom\.xml|rss\.xml)",
                    route,
                )
            ),
            "template:blogger:blog",
        ),
        (
            bool(
                re.match(
                    r"^https?://[^./]+\.wordpress\.com/(?:feed/?)?(?:[?#].*)?$",
                    route,
                )
            ),
            "template:wordpress:site",
        ),
    ]
    for matches, template_key in special_template_keys:
        if matches:
            return templates_by_key.get(template_key)

    matches = []
    for template_row, template_segments in templates_by_platform.get(
        row["平台Key"], []
    ):
        if rss_route_matches_template(
            template_segments,
            row["Feed或Route URL"],
        ):
            static_segment_count = sum(
                not segment.startswith(":") for segment in template_segments
            )
            matches.append(
                (
                    static_segment_count,
                    -len(template_segments),
                    template_row,
                )
            )
    if not matches:
        return None
    matches.sort(key=lambda match: (match[0], match[1]), reverse=True)
    return matches[0][2]


def build_platform_rss_relations(rss_rows: list[dict]) -> list[dict]:
    synthetic_templates = build_synthetic_rss_templates(rss_rows)
    catalog_rows = [*rss_rows, *synthetic_templates]
    templates_by_key, templates_by_platform = build_rss_template_index(catalog_rows)
    folded_instances = defaultdict(list)
    folded_row_keys = set()
    for row in rss_rows:
        template = find_rss_parameter_template(
            row,
            templates_by_key,
            templates_by_platform,
        )
        if not template or template["RSS渠道Key"] == row["RSS渠道Key"]:
            continue
        folded_instances[template["RSS渠道Key"]].append(row)
        folded_row_keys.add(row["RSS渠道Key"])

    relations = []
    for row in catalog_rows:
        if row["RSS渠道Key"] in folded_row_keys:
            continue
        instances = folded_instances.get(row["RSS渠道Key"], [])
        source_projects = sorted(
            {
                project
                for source_row in [row, *instances]
                for project in source_row["来源项目"].split("|")
                if project
            }
        )
        data_layers = {source_row["数据层级"] for source_row in [row, *instances]}
        instance_examples = "；".join(
            dict.fromkeys(
                source_row["RSS渠道名称"]
                for source_row in instances
                if source_row["RSS渠道名称"] != row["RSS渠道名称"]
            )
        )
        if len(instance_examples) > 180:
            instance_examples = f"{instance_examples[:177]}..."
        relations.append(
            {
            "平台区域": row["平台区域"],
            "平台Key": row["平台Key"],
            "平台名称": row["平台名称"],
            "平台订阅类型": row["平台订阅类型"],
            "RSS渠道Key": row["RSS渠道Key"],
            "RSS渠道名称": row["RSS渠道名称"],
            "Feed或Route URL": row["Feed或Route URL"],
            "目录类型": row["目录类型"],
            "参数": row["参数"],
            "是否热榜型RSS": row["是否热榜型RSS"],
            "折叠实例数": len(instances),
            "实例示例": instance_examples or "无",
            "数据层级": (
                "参考模板 + 候选实例"
                if len(data_layers) > 1
                else row["数据层级"]
            ),
            "来源项目": "|".join(source_projects),
            "当前RSS目录状态": row["当前RSS目录状态"],
            "验证状态": row["验证状态"],
            "生命周期": row["生命周期"],
            "建议动作": (
                f"保留参数模板；用户填写参数后创建或复用实际频道。"
                f"已折叠 {len(instances)} 个参考实例。"
                if instances
                else row["建议动作"]
            ),
        }
        )
    return relations


def build_project_stats(catalog: list[dict], hotlist_rows: list[dict], rss_rows: list[dict], review_rows: list[dict]) -> list[dict]:
    stats = {
        project: {
            "项目": project,
            "原始参考记录": 0,
            "原始热榜候选": 0,
            "原始RSS记录": 0,
            "归并后正式热榜": 0,
            "归并后RSS渠道": 0,
            "非热榜或展示引用": 0,
            "说明": "",
        }
        for project in PROJECT_ORDER
    }
    for record in catalog:
        project = normalize_project(record.get("referenceProject", ""))
        if project not in stats:
            continue
        stats[project]["原始参考记录"] += 1
        if record.get("targetSurface") == "hotlist":
            stats[project]["原始热榜候选"] += 1
        if is_actual_rss_record(record):
            stats[project]["原始RSS记录"] += 1
    for row in hotlist_rows:
        for project in row["来源项目"].split("|"):
            if project in stats:
                stats[project]["归并后正式热榜"] += 1
    for row in rss_rows:
        for project in row["来源项目"].split("|"):
            if project in stats:
                stats[project]["归并后RSS渠道"] += 1
    for row in review_rows:
        for project in row["来源项目"].split("|"):
            if project in stats:
                stats[project]["非热榜或展示引用"] += 1

    notes = {
        "DailyHot": "前端展示项目，复用 DailyHotApi，不重复计算独立采集渠道。",
        "DailyHotApi": "热榜实现为主，另有少量直接 RSS/时间流。",
        "Folo": "RSS 发现、入门推荐和趋势目录；目录引用不能等同于采集实现。",
        "HotList-Web": "前端展示配置，只用于名称和交互交叉验证。",
        "RSSHub": "RSS 路由主目录，包含固定路由、参数模板和热榜型 RSS。",
        "TrendRadar": "热榜通过 NewsNow API，RSS 与热榜分开配置。",
        "HotPush": "核心采集实际基于 RSSHub/直接 RSS，原审计已补正。",
        "NewsNow": "热榜实现为主，同时存在原生 RSS、RSS fallback 和 JSON Feed。",
        "Next Daily Hot": "独立热榜 API 实现。",
        "RSS-Bridge": "Bridge 模板目录，参数化能力为主。",
        "What-Happen": "热榜与普通资讯混合，已拆出时间流和赛事类非热榜。",
    }
    for project in PROJECT_ORDER:
        stats[project]["说明"] = notes[project]
    return [stats[project] for project in PROJECT_ORDER]


def build_reference_project_stats(
    local_project_rows: list[dict],
    github_project_rows: list[dict],
) -> list[dict]:
    rows = []
    for row in local_project_rows:
        rows.append(
            {
                "项目名称": row["项目"],
                "项目来源": "本地参考项目",
                "项目类型": "热榜/RSS综合参考",
                "主要能力": row["说明"],
                "原始记录数": row["原始参考记录"],
                "原始热榜候选数": row["原始热榜候选"],
                "原始RSS记录数": row["原始RSS记录"],
                "归并后热榜渠道数": row["归并后正式热榜"],
                "归并后RSS渠道数": row["归并后RSS渠道"],
                "新增RSS候选数": 0,
                "与现有目录重合数": 0,
                "解析状态": "已完成源码审计",
                "建议优先级": "基线项目",
                "最后推送时间": "本地快照",
                "Stars": "未统计",
                "是否归档": "未统计",
                "项目地址": "本地参考目录",
                "推荐动作": row["说明"],
                "备注": f"非热榜或展示引用：{row['非热榜或展示引用']}",
            }
        )
    for row in github_project_rows:
        rows.append(
            {
                "项目名称": row["GitHub项目"],
                "项目来源": "GitHub RSS补充项目",
                "项目类型": row["项目类型"],
                "主要能力": row["主要能力"],
                "原始记录数": row["项目内唯一Feed"],
                "原始热榜候选数": 0,
                "原始RSS记录数": row["项目内唯一Feed"],
                "归并后热榜渠道数": 0,
                "归并后RSS渠道数": 0,
                "新增RSS候选数": row["项目内初步新增"],
                "与现有目录重合数": row["与现有目录重合"],
                "解析状态": row["解析状态"],
                "建议优先级": row["建议优先级"],
                "最后推送时间": row["最后推送时间"],
                "Stars": row["Stars"],
                "是否归档": row["是否归档"],
                "项目地址": row["项目地址"],
                "推荐动作": row["推荐动作"],
                "备注": row["备注"],
            }
        )
    return rows


HEADER_FILL = PatternFill("solid", fgColor="1F4E78")
SUBHEADER_FILL = PatternFill("solid", fgColor="D9EAF7")
LIGHT_BLUE_FILL = PatternFill("solid", fgColor="EAF3F8")
LIGHT_YELLOW_FILL = PatternFill("solid", fgColor="FFF2CC")
LIGHT_RED_FILL = PatternFill("solid", fgColor="FCE4D6")
LIGHT_GREEN_FILL = PatternFill("solid", fgColor="E2F0D9")
WHITE_FONT = Font(name="Arial", color="FFFFFF", bold=True)
HEADER_FONT = Font(name="Arial", bold=True, color="FFFFFF")
BODY_FONT = Font(name="Arial", size=10)
THIN_GRAY = Side(style="thin", color="D9E2F3")


def set_sheet_style(ws, widths: dict[str, float] | None = None):
    ws.freeze_panes = "A2"
    ws.auto_filter.ref = ws.dimensions
    ws.sheet_view.showGridLines = False
    ws.row_dimensions[1].height = 30
    for cell in ws[1]:
        cell.fill = HEADER_FILL
        cell.font = HEADER_FONT
        cell.alignment = Alignment(horizontal="center", vertical="center", wrap_text=True)
        cell.border = Border(bottom=Side(style="medium", color="17365D"))
    for row in ws.iter_rows(min_row=2):
        for cell in row:
            cell.font = BODY_FONT
            cell.alignment = Alignment(vertical="top", wrap_text=True)
            cell.border = Border(bottom=THIN_GRAY)
    for index, cell in enumerate(ws[1], 1):
        column = get_column_letter(index)
        if widths and cell.value in widths:
            ws.column_dimensions[column].width = widths[cell.value]
        else:
            ws.column_dimensions[column].width = 18
    ws.auto_filter.ref = f"A1:{get_column_letter(ws.max_column)}{ws.max_row}"


def add_table(ws, name: str):
    if ws.max_row < 2 or ws.max_column < 1:
        return
    table = Table(displayName=name, ref=f"A1:{get_column_letter(ws.max_column)}{ws.max_row}")
    table.tableStyleInfo = TableStyleInfo(
        name="TableStyleMedium2",
        showFirstColumn=False,
        showLastColumn=False,
        showRowStripes=True,
        showColumnStripes=False,
    )
    ws.add_table(table)


def write_rows(
    ws,
    rows: list[dict],
    widths: dict[str, float],
    table_name: str | None,
):
    if not rows:
        return
    headers = list(rows[0].keys())
    ws.append(headers)
    for row in rows:
        ws.append([row.get(header, "") for header in headers])
    set_sheet_style(ws, widths)
    if table_name:
        add_table(ws, table_name)


def merge_platform_columns(ws):
    if ws.max_row < 2:
        return
    header_columns = {
        cell.value: cell.column
        for cell in ws[1]
        if cell.value
        in {
            "平台区域",
            "平台Key",
            "平台名称",
            "平台类型",
            "平台类型名称",
            "平台主体类型Key",
            "平台主体类型",
            "平台订阅类型Key",
            "平台订阅类型",
        }
    }
    platform_columns = list(header_columns.values())
    platform_key_column = header_columns["平台Key"]
    start_row = 2
    current_platform = ws.cell(start_row, platform_key_column).value
    for row_index in range(3, ws.max_row + 2):
        platform = (
            ws.cell(row_index, platform_key_column).value
            if row_index <= ws.max_row
            else None
        )
        if platform == current_platform:
            continue
        end_row = row_index - 1
        for column_index in platform_columns:
            if end_row > start_row:
                ws.merge_cells(
                    start_row=start_row,
                    start_column=column_index,
                    end_row=end_row,
                    end_column=column_index,
                )
            cell = ws.cell(start_row, column_index)
            cell.alignment = Alignment(
                horizontal="center",
                vertical="center",
                wrap_text=True,
            )
            cell.font = Font(name="Arial", size=10, bold=True)
            cell.fill = (
                LIGHT_GREEN_FILL
                if ws.cell(start_row, header_columns["平台区域"]).value == "国内平台"
                else LIGHT_BLUE_FILL
            )
        start_row = row_index
        current_platform = platform


def add_overview_sheet(
    wb: Workbook,
    platform_rows: list[dict],
    hotlist_rows: list[dict],
    platform_rss_rows: list[dict],
    reference_project_rows: list[dict],
):
    ws = wb.active
    ws.title = "总览"
    ws.sheet_view.showGridLines = False
    ws.merge_cells("A1:F1")
    ws["A1"] = "V1.2.1 平台热榜与 RSS 渠道源码梳理"
    ws["A1"].font = Font(name="Arial", size=18, bold=True, color="FFFFFF")
    ws["A1"].fill = HEADER_FILL
    ws["A1"].alignment = Alignment(horizontal="left", vertical="center")
    ws.row_dimensions[1].height = 36

    ws["A3"] = "审计目录"
    ws["B3"] = str(REFERENCE_ROOT)
    ws["A4"] = "生成时间"
    ws["B4"] = datetime.now().astimezone().strftime("%Y-%m-%d %H:%M:%S %Z")
    ws["A5"] = "核心口径"
    ws["B5"] = (
        "订阅发现采用“平台订阅类型 -> 平台 -> 平台下 RSS 渠道”；"
        "RSS 渠道本身不保存发现类型或用户灵感类型。"
    )
    ws.merge_cells("B5:F5")

    metrics = [
        ("热点平台总数", len(platform_rows), "热榜平台和 RSS 平台的归一化并集"),
        (
            "国内平台数",
            sum(row["平台区域"] == "国内平台" for row in platform_rows),
            "中国大陆及港澳台平台",
        ),
        (
            "国外平台数",
            sum(row["平台区域"] == "国外平台" for row in platform_rows),
            "其他国家和国际平台",
        ),
        (
            "热榜平台数",
            sum(row["正式热榜渠道数"] > 0 for row in platform_rows),
            "至少拥有一个正式热榜渠道的平台",
        ),
        (
            "RSS 平台数",
            sum(row["RSS全量渠道数"] > 0 for row in platform_rows),
            "至少拥有一个 RSS 频道、模板或新增候选的平台",
        ),
        (
            "平台订阅类型数",
            len(
                {
                    row["平台订阅类型Key"]
                    for row in platform_rows
                    if row["RSS全量渠道数"] > 0
                }
            ),
            "点击类型后先展示平台，再展开平台下 RSS 渠道",
        ),
        ("正式热榜渠道", len(hotlist_rows), "公共热榜 + 公共精选"),
        ("公共热榜", sum(row["业务结论"] == "公共热榜" for row in hotlist_rows), "有明确排名/热门/趋势证据"),
        ("公共精选", sum(row["业务结论"] == "公共精选" for row in hotlist_rows), "公共有序列表但热度证据不完整"),
        (
            "平台-RSS 业务渠道",
            len(platform_rss_rows),
            "可参数化账号、栏目和内容实例已折叠为一个模板",
        ),
        (
            "热榜型 RSS",
            sum(row["是否热榜型RSS"] == "是" for row in platform_rss_rows),
            "订阅目录保留；转公共热榜时使用 adapter",
        ),
        (
            "已折叠 RSS 实例",
            sum(row["折叠实例数"] for row in platform_rss_rows),
            "账号实例已折叠为可填写参数的业务模板",
        ),
        (
            "参考项目",
            len(reference_project_rows),
            "本地热点参考项目和 GitHub RSS 补充项目合计",
        ),
    ]
    start = 8
    for index, (label, value, note) in enumerate(metrics, start):
        ws.cell(index, 1, label)
        ws.cell(index, 2, value)
        ws.cell(index, 3, note)
    for cell in ws[f"A{start}:C{start + len(metrics) - 1}"][0]:
        cell.fill = SUBHEADER_FILL

    guide_row = start + len(metrics) + 2
    ws.cell(guide_row, 1, "工作表")
    ws.cell(guide_row, 2, "用途")
    ws.cell(guide_row, 3, "关键判断")
    guides = [
        ("总览", "总体数量和五个 Sheet 导航", "只展示最终梳理结果"),
        ("平台-热榜渠道", "按国内/国外平台归类展示全部热榜渠道", "平台列合并居中，一个平台允许多个热榜"),
        (
            "平台-RSS渠道",
            "按国内/国外、平台订阅类型和平台展示 RSS 业务渠道",
            "类型属于平台；参数实例只保留一个模板",
        ),
        ("参考项目统计", "本地参考项目和 GitHub RSS 项目统计", "转换器只登记能力，不伪造成固定 Feed"),
        ("口径说明", "字段、区域、去重和业务边界说明", "全量证据保留在同目录 CSV 快照"),
    ]
    for item in guides:
        ws.append(item)

    for row in ws.iter_rows():
        for cell in row:
            cell.font = BODY_FONT
            cell.alignment = Alignment(vertical="top", wrap_text=True)
    for cell in ws[guide_row]:
        cell.fill = HEADER_FILL
        cell.font = HEADER_FONT
    for row in range(start, start + len(metrics)):
        ws.cell(row, 1).fill = LIGHT_BLUE_FILL
        ws.cell(row, 1).font = Font(name="Arial", bold=True)
        ws.cell(row, 2).font = Font(name="Arial", bold=True, size=12, color="1F4E78")
    for row in range(guide_row + 1, guide_row + 1 + len(guides)):
        sheet_name = ws.cell(row, 1).value
        ws.cell(row, 1).hyperlink = f"#'{sheet_name}'!A1"
        ws.cell(row, 1).font = Font(
            name="Arial",
            color="0563C1",
            underline="single",
        )
    ws.column_dimensions["A"].width = 24
    ws.column_dimensions["B"].width = 42
    ws.column_dimensions["C"].width = 62
    ws.column_dimensions["D"].width = 18
    ws.column_dimensions["E"].width = 18
    ws.column_dimensions["F"].width = 18


def add_notes_sheet(wb: Workbook):
    ws = wb.create_sheet("口径说明")
    rows = [
        ("主题", "说明"),
        ("平台", "网站、App、社区或内容服务主体。平台不是采集方式，也不等同于单一热榜。"),
        ("平台区域", "平台按国内平台、国外平台分组。国内平台包含中国大陆及港澳台平台；其余国家和国际平台归为国外平台。明确平台覆盖优先于域名和名称启发式判断。"),
        ("平台订阅类型", "对应平台级订阅发现分类。用户点击社交媒体、博客、编程、音视频等类型后，先看到平台，再查看该平台下的固定 RSS、Route 和参数模板。"),
        ("热榜渠道", "平台下可独立展示、配置和调度的公共榜单。一个平台可以有热搜、视频榜、评论榜、股票榜等多个热榜渠道。"),
        ("RSS 渠道", "原生 RSS/Atom、RSSHub route、RSS-Bridge context 或 Folo 收录 Feed。RSS 只保存频道、路由、参数、采集和状态属性，不保存订阅发现类型。"),
        ("用户灵感类型", "RSS 渠道不保存文章、社交媒体、图片、视频或音频类型。用户订阅时自行选择，最终类型只保存在用户关注关系中。"),
        ("托管 Feed 归属", "FeedBurner、FeedX、AnyFeeder、Wechat2RSS 等只是 Feed 托管或转换服务，不能作为内容平台；平台归属按真实内容品牌、频道名称和规范 URL 解析。"),
        ("热榜型 RSS", "在 RSS 目录中作为普通订阅入口完整保留；如果系统把它组织为公共热榜，热榜侧采集模式记 adapter，而不是 rss。"),
        ("四种底层采集方式", "统一采集器仍支持 rss/json/html/adapter；公共热榜表只出现 json/html/adapter，RSS 目录使用 rss。"),
        ("模式优先级", "同一业务热榜存在多实现时，优先 JSON，其次 HTML；动态签名、多步会话、浏览器逻辑和热榜型 RSS 转换使用 adapter。"),
        ("渠道去重", "按平台 + 业务榜单语义归并，不按参考项目数量计算。采集方式是同一渠道的主实现或 fallback，不应复制成多个渠道。"),
        ("RSS 去重", "优先按标准化 route/feed URL/Bridge 名称去重；HTTP/HTTPS、常见跟踪参数和同一 URL 的跨项目引用只保留一条渠道并汇总来源。"),
        ("模板", "含用户 ID、栏目、关键词、地区、Cookie 等参数的 RSS route/Bridge 只登记为模板；参考项目中的具体账号实例保留在 rss-all-channels-reviewed.csv，平台-RSS 业务渠道表折叠到模板；用户填写参数后才生成实际频道并进入调度。"),
        ("生命周期", "active/candidate/template/disabled 分开表达。大学、政府和国际组织不删除；NSFW、停运和失效来源保留为 disabled。"),
        ("系统采集策略", "公共热榜由系统持续采集；RSS 系统目录本身不持续全量采集，只有存在用户订阅的实际频道才进入调度。"),
        ("来源证据", "来源文件列保存本地参考项目源码路径；DailyHot、HotList-Web 等展示项目不能单独证明采集能力。"),
        ("RSS 全量证据", "工作簿不再重复设置 RSS 全量明细 Sheet；参考项目目录、GitHub 候选和未折叠实例完整保留在 rss-all-channels-reviewed.csv。"),
        ("GitHub 候选层", "GitHub 新增 Feed 已和参考目录及 GitHub 项目间去重，但未通过我方生产网络验证前不得写入正式 RSS 渠道初始化数据。"),
        ("系统推荐", "系统推荐是人工或批量导入数据库的精选数据，不来自热点或 RSS 采集器，也不出现在本渠道梳理表中。"),
        ("动态转换器", "微信公众号、网页、视频转播客、聚合站和榜单生成器只登记可吸收能力。需要用户参数或运行实例的动态 Feed 不预生成为固定渠道。"),
        ("上游健康状态", "上游项目提供的健康检查仅用于候选优先级，不代表我方生产环境可访问；仍需验证状态码、Content-Type、XML 结构、更新时间、重定向和连续稳定性。"),
    ]
    for row in rows:
        ws.append(row)
    set_sheet_style(ws, {"主题": 24, "说明": 110})
    add_table(ws, "CatalogNotesTable")


def add_conditional_formatting(wb: Workbook):
    hot_ws = wb["平台-热榜渠道"]
    header_map = {cell.value: cell.column for cell in hot_ws[1]}
    business_col = get_column_letter(header_map["榜单类型"])
    mode_col = get_column_letter(header_map["采集模式"])
    coverage_col = get_column_letter(header_map["当前覆盖状态"])
    hot_ws.conditional_formatting.add(
        f"{business_col}2:{business_col}{hot_ws.max_row}",
        FormulaRule(formula=[f'${business_col}2="公共热榜"'], fill=LIGHT_GREEN_FILL),
    )
    hot_ws.conditional_formatting.add(
        f"{business_col}2:{business_col}{hot_ws.max_row}",
        FormulaRule(formula=[f'${business_col}2="公共精选"'], fill=LIGHT_YELLOW_FILL),
    )
    hot_ws.conditional_formatting.add(
        f"{mode_col}2:{mode_col}{hot_ws.max_row}",
        FormulaRule(formula=[f'${mode_col}2="adapter"'], fill=LIGHT_YELLOW_FILL),
    )
    hot_ws.conditional_formatting.add(
        f"{coverage_col}2:{coverage_col}{hot_ws.max_row}",
        FormulaRule(formula=[f'${coverage_col}2="未覆盖"'], fill=LIGHT_RED_FILL),
    )

    rss_ws = wb["平台-RSS渠道"]
    rss_header = {cell.value: cell.column for cell in rss_ws[1]}
    hot_rss_col = get_column_letter(rss_header["是否热榜型RSS"])
    lifecycle_col = get_column_letter(rss_header["生命周期"])
    data_level_col = get_column_letter(rss_header["数据层级"])
    validation_col = get_column_letter(rss_header["验证状态"])
    rss_ws.conditional_formatting.add(
        f"{hot_rss_col}2:{hot_rss_col}{rss_ws.max_row}",
        FormulaRule(formula=[f'${hot_rss_col}2="是"'], fill=LIGHT_YELLOW_FILL),
    )
    rss_ws.conditional_formatting.add(
        f"{lifecycle_col}2:{lifecycle_col}{rss_ws.max_row}",
        FormulaRule(formula=[f'${lifecycle_col}2="disabled"'], fill=LIGHT_RED_FILL),
    )
    rss_ws.conditional_formatting.add(
        f"{data_level_col}2:{data_level_col}{rss_ws.max_row}",
        FormulaRule(
            formula=[f'${data_level_col}2="GitHub新增候选"'],
            fill=LIGHT_YELLOW_FILL,
        ),
    )
    rss_ws.conditional_formatting.add(
        f"{validation_col}2:{validation_col}{rss_ws.max_row}",
        FormulaRule(
            formula=[f'ISNUMBER(SEARCH("待",${validation_col}2))'],
            fill=LIGHT_RED_FILL,
        ),
    )


def write_csv_snapshot(filename: str, rows: list[dict]):
    if not rows:
        return
    path = DATA_DIR / filename
    with path.open("w", encoding="utf-8-sig", newline="") as handle:
        writer = csv.DictWriter(handle, fieldnames=list(rows[0].keys()))
        writer.writeheader()
        writer.writerows(rows)


def validate(
    hotlist_rows: list[dict],
    rss_rows: list[dict],
    review_rows: list[dict],
    project_rows: list[dict],
):
    invalid_modes = [
        row for row in hotlist_rows if row["建议主采集模式"] not in {"json", "html", "adapter"}
    ]
    if invalid_modes:
        raise ValueError(f"热榜存在非法采集模式: {invalid_modes[:3]}")
    invalid_review_dispositions = [
        row
        for row in review_rows
        if row.get("最终处置") not in REVIEW_DISPOSITION_ORDER
        or not row.get("目标业务")
        or not row.get("处置说明")
    ]
    if invalid_review_dispositions:
        raise ValueError(f"非热榜条目处置不完整: {invalid_review_dispositions[:3]}")
    duplicate_hot = [
        key
        for key, count in Counter(
            (row["平台Key"], row["热榜渠道Key"]) for row in hotlist_rows
        ).items()
        if count > 1
    ]
    if duplicate_hot:
        raise ValueError(f"热榜业务渠道重复: {duplicate_hot[:5]}")
    duplicate_rss = [
        key
        for key, count in Counter(row["RSS渠道Key"] for row in rss_rows).items()
        if count > 1
    ]
    if duplicate_rss:
        raise ValueError(f"RSS 渠道身份重复: {duplicate_rss[:5]}")
    if any(not row["平台Key"] for row in hotlist_rows + rss_rows + review_rows):
        raise ValueError("存在空平台 Key")
    platform_metadata = defaultdict(lambda: {"names": set(), "types": set()})
    for row in hotlist_rows + rss_rows + review_rows:
        platform_metadata[row["平台Key"]]["names"].add(row["平台名称"])
        platform_metadata[row["平台Key"]]["types"].add(row["平台类型"])
    inconsistent_platforms = {
        key: values
        for key, values in platform_metadata.items()
        if len(values["names"]) != 1 or len(values["types"]) != 1
    }
    if inconsistent_platforms:
        raise ValueError(
            f"同一平台名称或类型不一致: {list(inconsistent_platforms.items())[:3]}"
        )
    invalid_platform_types = [
        row
        for row in hotlist_rows + rss_rows + review_rows
        if row.get("平台类型") not in PLATFORM_TYPE_LABELS
    ]
    if invalid_platform_types:
        raise ValueError(f"存在非法平台类型: {invalid_platform_types[:3]}")
    missing_platform_type_hints = [
        row for row in rss_rows if not row.get("平台订阅类型线索")
    ]
    if missing_platform_type_hints:
        raise ValueError(
            f"存在空平台订阅类型线索: {missing_platform_type_hints[:3]}"
        )
    dirty_raw_categories = [
        row
        for row in rss_rows
        if any(
            len(category) == 1
            and not re.search(r"[\u4e00-\u9fff]", category)
            for category in row.get("原始分类", "").split("|")
            if category
        )
    ]
    if dirty_raw_categories:
        raise ValueError(f"RSS 原始分类仍有逐字符脏数据: {dirty_raw_categories[:3]}")
    generic_platform_keys = {
        "feeds-feedburner-com",
        "feeds2-feedburner-com",
        "feedx-net",
        "plink-anyfeeder-com",
        "rsshub-bestblogs-dev",
        "wechat2rss-xlab-app",
        "wechat2rss-bestblogs-dev",
        "werss-bestblogs-dev",
    }
    unresolved_syndication_platforms = [
        row for row in rss_rows if row["平台Key"] in generic_platform_keys
    ]
    if unresolved_syndication_platforms:
        raise ValueError(
            f"Feed 托管服务仍被误当平台: {unresolved_syndication_platforms[:3]}"
        )
    polluted_36kr_rows = [
        row
        for row in rss_rows
        if row["平台Key"] == "36kr"
        and "36kr" not in row["Route或Feed URL"].lower()
    ]
    if polluted_36kr_rows:
        raise ValueError(f"36氪仍混入其他平台 RSS: {polluted_36kr_rows[:3]}")
    projects = {row["项目"] for row in project_rows}
    if projects != set(PROJECT_ORDER):
        raise ValueError(f"参考项目不完整: {set(PROJECT_ORDER) - projects}")


def validate_full_rss_rows(
    full_rss_rows: list[dict],
    rss_rows: list[dict],
    github_candidate_rows: list[dict],
):
    expected_count = len(rss_rows) + len(github_candidate_rows)
    if len(full_rss_rows) != expected_count:
        raise ValueError(
            f"RSS 全量渠道数量不正确: actual={len(full_rss_rows)}, expected={expected_count}"
        )
    duplicate_identities = [
        identity
        for identity, count in Counter(row["Feed身份"] for row in full_rss_rows).items()
        if count > 1
    ]
    if duplicate_identities:
        raise ValueError(f"RSS 全量渠道 Feed 身份重复: {duplicate_identities[:5]}")
    invalid_rows = [
        row
        for row in full_rss_rows
        if not row["平台Key"]
        or not row["平台名称"]
        or row["平台主体类型Key"] not in PLATFORM_TYPE_LABELS
        or row["平台订阅类型Key"] not in PLATFORM_SUBSCRIPTION_TYPE_LABELS
        or not row["平台订阅类型"]
        or row["数据层级"] not in {"参考项目RSS目录", "GitHub新增候选"}
    ]
    if invalid_rows:
        raise ValueError(f"RSS 全量渠道存在字段缺失: {invalid_rows[:3]}")
    dirty_platform_names = [
        row
        for row in full_rss_rows
        if is_dirty_platform_name(row["平台名称"])
    ]
    if dirty_platform_names:
        raise ValueError(
            f"RSS 全量渠道存在污染平台名称: {dirty_platform_names[:3]}"
        )
    canonical_name_keys = defaultdict(set)
    canonical_names = {
        **{
            key: compact(meta.get("platformName"))
            for key, meta in CURRENT_PLATFORM_META.items()
            if meta.get("platformName")
        },
        **PLATFORM_NAMES,
    }
    for row in full_rss_rows:
        if row["平台名称"] in canonical_names.values():
            canonical_name_keys[row["平台名称"]].add(row["平台Key"])
    duplicated_canonical_names = {
        name: sorted(keys)
        for name, keys in canonical_name_keys.items()
        if len(keys) > 1
    }
    if duplicated_canonical_names:
        raise ValueError(
            f"正规平台名称仍对应多个 Key: {list(duplicated_canonical_names.items())[:5]}"
        )


def validate_platform_rss_relations(
    platform_rss_rows: list[dict],
    full_rss_rows: list[dict],
):
    if len(platform_rss_rows) >= len(full_rss_rows):
        raise ValueError("平台-RSS 业务渠道未折叠参数实例")
    duplicate_channel_keys = [
        channel_key
        for channel_key, count in Counter(
            row["RSS渠道Key"] for row in platform_rss_rows
        ).items()
        if count > 1
    ]
    if duplicate_channel_keys:
        raise ValueError(
            f"平台-RSS 业务渠道 Key 重复: {duplicate_channel_keys[:5]}"
        )
    invalid_rows = [
        row
        for row in platform_rss_rows
        if not row["平台Key"]
        or not row["平台名称"]
        or not row["RSS渠道Key"]
        or not row["RSS渠道名称"]
        or not row["参数"]
    ]
    if invalid_rows:
        raise ValueError(f"平台-RSS 业务渠道字段缺失: {invalid_rows[:3]}")
    if any(
        "api.xgo.ing/rss/user/" in row["Feed或Route URL"].lower()
        for row in platform_rss_rows
    ):
        raise ValueError("X 用户 Feed 实例仍出现在平台-RSS 业务渠道表")
    if any(
        any(
            host_path in row["Feed或Route URL"].lower()
            for host_path in (
                "wechat2rss.xlab.app/feed/",
                "wechat2rss.bestblogs.dev/feed/",
                "werss.bestblogs.dev/feeds/",
            )
        )
        and row["RSS渠道Key"] != "template:wechat:wechat2rss"
        for row in platform_rss_rows
    ):
        raise ValueError("Wechat2RSS 账号实例仍出现在平台-RSS 业务渠道表")
    twitter_user_template = next(
        (
            row
            for row in platform_rss_rows
            if row["RSS渠道Key"] == "/twitter/user/:id/:routeparams?"
        ),
        None,
    )
    if not twitter_user_template or twitter_user_template["折叠实例数"] < 178:
        raise ValueError(
            "X 用户动态实例未完整折叠到 /twitter/user/:id/:routeParams? 模板"
        )
    folded_instance_rules = (
        (
            re.compile(
                r"^https?://(?!api\.)[^./]+\.substack\.com/feed/?"
                r"(?:[?#].*)?$",
                re.IGNORECASE,
            ),
            "template:substack:publication",
            "Substack publication",
        ),
        (
            re.compile(
                r"^https?://[^./]+\.blogspot\.com/"
                r"(?:feeds/posts/default|atom\.xml|rss\.xml)"
                r"(?:[?#].*)?$",
                re.IGNORECASE,
            ),
            "template:blogger:blog",
            "Blogger 账号",
        ),
        (
            re.compile(
                r"^https?://[^./]+\.wordpress\.com/(?:feed/?)?"
                r"(?:[?#].*)?$",
                re.IGNORECASE,
            ),
            "template:wordpress:site",
            "WordPress.com 站点",
        ),
    )
    for pattern, template_key, label in folded_instance_rules:
        residual_instances = [
            row
            for row in platform_rss_rows
            if pattern.match(row["Feed或Route URL"])
            and row["RSS渠道Key"] != template_key
        ]
        if residual_instances:
            raise ValueError(
                f"{label}实例仍出现在平台-RSS 业务渠道表: "
                f"{residual_instances[:3]}"
            )
        if not any(
            row["RSS渠道Key"] == template_key for row in platform_rss_rows
        ):
            raise ValueError(f"{label}模板缺失: {template_key}")


def verify_workbook(path: Path, expected_counts: dict[str, int]):
    workbook = load_workbook(path, read_only=False, data_only=False)
    expected = [
        "总览",
        "平台-热榜渠道",
        "平台-RSS渠道",
        "参考项目统计",
        "口径说明",
    ]
    if workbook.sheetnames != expected:
        raise ValueError(
            f"工作簿 Sheet 不符合最终结构: actual={workbook.sheetnames}, expected={expected}"
        )
    actual_counts = {
        sheet_name: max(0, workbook[sheet_name].max_row - 1)
        for sheet_name in expected
        if sheet_name not in {"总览", "口径说明"}
    }
    for sheet_name, expected_count in expected_counts.items():
        if actual_counts.get(sheet_name) != expected_count:
            raise ValueError(
                f"{sheet_name} 行数不一致: "
                f"actual={actual_counts.get(sheet_name)}, expected={expected_count}"
            )
    platform_sheet_names = {
        "平台-热榜渠道",
        "平台-RSS渠道",
    }
    for sheet in workbook.worksheets:
        headers = {
            cell.value: index
            for index, cell in enumerate(
                next(sheet.iter_rows(min_row=1, max_row=1)),
                start=1,
            )
            if cell.value
        }
        if sheet.title in platform_sheet_names:
            platform_key_col = headers["平台Key"]
            platform_name_col = headers["平台名称"]
            platform_region_col = headers["平台区域"]
            platform_names = defaultdict(set)
            platform_regions = defaultdict(set)
            last_platform_key = ""
            last_platform_name = ""
            last_platform_region = ""
            for row in sheet.iter_rows(min_row=2, values_only=True):
                platform_key = compact(row[platform_key_col - 1])
                platform_name = compact(row[platform_name_col - 1])
                platform_region = compact(row[platform_region_col - 1])
                if sheet.title in {"平台-热榜渠道", "平台-RSS渠道"}:
                    platform_key = platform_key or last_platform_key
                    platform_name = platform_name or last_platform_name
                    platform_region = platform_region or last_platform_region
                if (
                    not platform_key
                    or not platform_name
                    or platform_region not in PLATFORM_REGION_ORDER
                ):
                    raise ValueError(
                        f"{sheet.title} 存在空平台身份: row={row}"
                    )
                last_platform_key = platform_key
                last_platform_name = platform_name
                last_platform_region = platform_region
                if is_dirty_platform_name(platform_name):
                    raise ValueError(
                        f"{sheet.title} 存在污染平台名称: "
                        f"{platform_key}={platform_name}"
                    )
                platform_names[platform_key].add(platform_name)
                platform_regions[platform_key].add(platform_region)
            inconsistent = {
                key: names
                for key, names in platform_names.items()
                if len(names) > 1
            }
            if inconsistent:
                raise ValueError(
                    f"{sheet.title} 同一平台名称不一致: "
                    f"{list(inconsistent.items())[:3]}"
                )
            inconsistent_regions = {
                key: regions
                for key, regions in platform_regions.items()
                if len(regions) > 1
            }
            if inconsistent_regions:
                raise ValueError(
                    f"{sheet.title} 同一平台区域不一致: "
                    f"{list(inconsistent_regions.items())[:3]}"
                )
        for row in sheet.iter_rows():
            for cell in row:
                if isinstance(cell.value, str) and cell.value.startswith(("#REF!", "#DIV/0!", "#VALUE!", "#N/A", "#NAME?")):
                    raise ValueError(f"Excel 错误: {sheet.title}!{cell.coordinate}={cell.value}")


def main():
    catalog = read_json(DATA_DIR / "catalog.json")
    github_project_rows = read_csv_rows(GITHUB_RSS_PROJECTS_PATH)
    github_candidate_rows = read_csv_rows(GITHUB_RSS_CANDIDATES_PATH)
    hotlist_rows, review_rows = collect_hotlist_rows(catalog)
    rss_rows = collect_rss_rows(catalog)
    organize_review_rows(review_rows, rss_rows, hotlist_rows)
    harmonize_platform_types(hotlist_rows, rss_rows, review_rows)
    refresh_rss_classifications(rss_rows)

    full_rss_rows = build_full_rss_rows(rss_rows, github_candidate_rows)
    harmonize_platform_types(hotlist_rows, rss_rows, full_rss_rows, review_rows)
    consolidate_platform_identities(
        hotlist_rows,
        rss_rows,
        full_rss_rows,
        review_rows,
    )
    harmonize_platform_types(hotlist_rows, rss_rows, full_rss_rows, review_rows)
    assign_platform_subscription_types(full_rss_rows)
    assign_platform_regions(hotlist_rows, full_rss_rows)
    hotlist_rows.sort(
        key=lambda row: (
            *platform_region_sort_key(row),
            row["热榜渠道名称"].lower(),
        )
    )
    rss_rows.sort(key=lambda row: (row["平台名称"].lower(), row["RSS渠道名称"].lower()))
    full_rss_rows.sort(
        key=lambda row: (
            *platform_region_sort_key(row),
            row["平台类型名称"],
            row["RSS渠道名称"].lower(),
            row["Feed身份"],
        )
    )
    review_rows.sort(
        key=lambda row: (
            REVIEW_DISPOSITION_ORDER[row["最终处置"]],
            row["平台名称"].lower(),
            row["热榜渠道名称"].lower(),
        )
    )

    platform_rows = build_platform_summary(hotlist_rows, full_rss_rows)
    platform_hotlist_rows = build_platform_hotlist_relations(hotlist_rows)
    platform_rss_rows = build_platform_rss_relations(full_rss_rows)
    platform_hotlist_rows.sort(
        key=lambda row: (
            *platform_region_sort_key(row),
            row["热榜渠道名称"].lower(),
        )
    )
    platform_rss_rows.sort(
        key=lambda row: (
            *platform_region_sort_key(row),
            row["RSS渠道名称"].lower(),
        )
    )
    prepare_full_rss_output_rows(full_rss_rows)
    local_project_rows = build_project_stats(catalog, hotlist_rows, rss_rows, review_rows)
    reference_project_rows = build_reference_project_stats(
        local_project_rows,
        github_project_rows,
    )
    validate(hotlist_rows, rss_rows, review_rows, local_project_rows)
    validate_full_rss_rows(full_rss_rows, rss_rows, github_candidate_rows)
    validate_platform_rss_relations(platform_rss_rows, full_rss_rows)

    workbook = Workbook()
    add_overview_sheet(
        workbook,
        platform_rows,
        hotlist_rows,
        platform_rss_rows,
        reference_project_rows,
    )

    platform_hotlist_ws = workbook.create_sheet("平台-热榜渠道")
    write_rows(
        platform_hotlist_ws,
        platform_hotlist_rows,
        {
            "平台区域": 14,
            "平台Key": 24,
            "平台名称": 24,
            "热榜渠道Key": 36,
            "热榜渠道名称": 32,
            "榜单类型": 14,
            "采集模式": 12,
            "是否热榜型RSS": 14,
            "原始Route或URL": 62,
            "来源项目": 40,
            "当前覆盖状态": 15,
            "生命周期": 14,
            "建议动作": 64,
        },
        None,
    )
    merge_platform_columns(platform_hotlist_ws)

    platform_rss_ws = workbook.create_sheet("平台-RSS渠道")
    write_rows(
        platform_rss_ws,
        platform_rss_rows,
        {
            "平台区域": 14,
            "平台Key": 24,
            "平台名称": 24,
            "平台订阅类型": 16,
            "RSS渠道Key": 62,
            "RSS渠道名称": 34,
            "Feed或Route URL": 72,
            "目录类型": 18,
            "参数": 30,
            "是否热榜型RSS": 14,
            "折叠实例数": 14,
            "实例示例": 68,
            "数据层级": 20,
            "来源项目": 48,
            "当前RSS目录状态": 26,
            "验证状态": 18,
            "生命周期": 14,
            "建议动作": 66,
        },
        None,
    )
    merge_platform_columns(platform_rss_ws)

    project_ws = workbook.create_sheet("参考项目统计")
    write_rows(
        project_ws,
        reference_project_rows,
        {
            "项目名称": 38,
            "项目来源": 20,
            "项目类型": 24,
            "主要能力": 58,
            "原始记录数": 14,
            "原始热榜候选数": 18,
            "原始RSS记录数": 16,
            "归并后热榜渠道数": 18,
            "归并后RSS渠道数": 18,
            "新增RSS候选数": 16,
            "与现有目录重合数": 18,
            "解析状态": 24,
            "建议优先级": 14,
            "最后推送时间": 24,
            "Stars": 12,
            "是否归档": 12,
            "项目地址": 54,
            "推荐动作": 66,
            "备注": 62,
        },
        "ReferenceProjectSummaryTable",
    )

    add_notes_sheet(workbook)
    add_conditional_formatting(workbook)

    workbook.calculation.fullCalcOnLoad = True
    workbook.calculation.forceFullCalc = True
    workbook.calculation.calcMode = "auto"
    workbook.save(OUTPUT_PATH)
    verify_workbook(
        OUTPUT_PATH,
        {
            "平台-热榜渠道": len(platform_hotlist_rows),
            "平台-RSS渠道": len(platform_rss_rows),
            "参考项目统计": len(reference_project_rows),
        },
    )

    write_csv_snapshot("platform-hotlist-rss-summary.csv", platform_rows)
    write_csv_snapshot("hotlist-channels-reviewed.csv", hotlist_rows)
    write_csv_snapshot("rss-channels-reviewed.csv", rss_rows)
    write_csv_snapshot("rss-all-channels-reviewed.csv", full_rss_rows)
    write_csv_snapshot("platform-rss-channels-normalized.csv", platform_rss_rows)
    write_csv_snapshot("reference-projects-reviewed.csv", reference_project_rows)
    write_csv_snapshot("non-hotlist-references-reviewed.csv", review_rows)

    print(
        json.dumps(
            {
                "output": str(OUTPUT_PATH),
                "sheetCount": len(workbook.sheetnames),
                "platformCount": len(platform_rows),
                "hotlistChannelCount": len(hotlist_rows),
                "rssReferenceChannelCount": len(rss_rows),
                "githubRssCandidateCount": len(github_candidate_rows),
                "rssAllChannelCount": len(full_rss_rows),
                "platformRssBusinessChannelCount": len(platform_rss_rows),
                "foldedRssInstanceCount": sum(
                    row["折叠实例数"] for row in platform_rss_rows
                ),
                "referenceProjectCount": len(reference_project_rows),
            },
            ensure_ascii=False,
            indent=2,
        )
    )


if __name__ == "__main__":
    main()
