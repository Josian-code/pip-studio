#!/usr/bin/env python3

import argparse
import json
import os
import re
import subprocess
from collections import Counter
from datetime import datetime
from pathlib import Path
from urllib.parse import parse_qsl, unquote, urlsplit, urlunsplit

from openpyxl import Workbook, load_workbook
from openpyxl.styles import Alignment, Border, Font, PatternFill, Side
from openpyxl.utils import get_column_letter
from openpyxl.worksheet.table import Table, TableStyleInfo


DATA_DIR = Path(
    os.getenv("HOTSPOT_REFERENCE_DATA_DIR")
    or Path(__file__).resolve().parent / ".cache/hotspot-reference-coverage"
)
FOLO_ROOT = Path(os.getenv("FOLO_REFERENCE_ROOT", "/Users/burningice/Desktop/热点/Folo-desktop-v1.10.0"))
FOLO_CATALOG = DATA_DIR / "folo-channel-catalog.snapshot.json"
RSSHUB_CATALOG = DATA_DIR / "rsshub-routes.snapshot.json"
FOLO_COVERAGE = DATA_DIR / "folo-channel-coverage.generated.json"
DISCOVER_SOURCES = FOLO_ROOT / "apps/landing/public/discover-sources.json"
DEFAULT_OUTPUT = DATA_DIR / "Folo全量渠道与参数梳理.xlsx"
DEFAULT_DATABASE = os.getenv("PIP_STUDIO_WORKBOOK_DB", "pip_studio")

HEADER_FILL = PatternFill("solid", fgColor="B42318")
SUBHEADER_FILL = PatternFill("solid", fgColor="FEE4E2")
ACCENT_FILL = PatternFill("solid", fgColor="FFF1F0")
NOTE_FILL = PatternFill("solid", fgColor="F8F9FA")
HEADER_FONT = Font(name="Arial", size=10, bold=True, color="FFFFFF")
BODY_FONT = Font(name="Arial", size=10, color="202124")
TITLE_FONT = Font(name="Arial", size=16, bold=True, color="B42318")
SECTION_FONT = Font(name="Arial", size=11, bold=True, color="7A271A")
LINK_FONT = Font(name="Arial", size=10, color="0563C1", underline="single")
THIN_BORDER = Border(bottom=Side(style="thin", color="E5E7EB"))

PARAMETER_LABELS = {
    "account": "账号",
    "aid": "内容 ID",
    "author": "作者",
    "biz": "公众号 Biz",
    "board": "榜单",
    "communityurl": "社区地址",
    "cost": "租金上限",
    "district": "区域",
    "flaeche": "面积范围",
    "genossenschaft": "建房合作社",
    "hasproperty": "包含产权房",
    "hasrent": "包含租赁房",
    "hasrentoption": "包含先租后买",
    "industry": "分类",
    "intention": "交易意向",
    "merkmale": "房源特征",
    "ownfunds": "自有资金上限",
    "preis": "价格范围",
    "private": "私有列表",
    "product": "产品",
    "room": "最少房间数",
    "safesearch": "安全搜索",
    "size": "最小面积",
    "sorttype": "排序方式",
    "specialid": "板块 ID",
    "unterregionen": "子区域",
    "zimmer": "最少房间数",
    "branch": "分支",
    "category": "分类",
    "categoryid": "分类 ID",
    "channel": "频道",
    "channelid": "频道 ID",
    "city": "城市",
    "country": "国家或地区",
    "date": "日期",
    "domain": "域名",
    "embed": "正文嵌入方式",
    "fid": "栏目 ID",
    "filter": "筛选条件",
    "fulltext": "是否获取全文",
    "id": "内容 ID",
    "keyword": "关键词",
    "keywords": "关键词",
    "lang": "语言",
    "language": "语言",
    "limit": "返回数量",
    "mode": "模式",
    "name": "名称",
    "order": "排序方式",
    "owner": "仓库所有者",
    "page": "页码",
    "path": "页面路径",
    "period": "时间范围",
    "query": "搜索条件",
    "region": "地区",
    "repo": "仓库名",
    "routeparams": "附加路由参数",
    "section": "栏目",
    "slug": "页面标识",
    "sort": "排序方式",
    "state": "状态",
    "status": "状态",
    "tag": "标签",
    "tagid": "标签 ID",
    "topic": "话题",
    "type": "类型",
    "uid": "用户 ID",
    "url": "页面地址",
    "user": "用户名",
    "userid": "用户 ID",
    "username": "用户名",
    "woeid": "地区 WOEID",
}


def read_json(path):
    return json.loads(path.read_text(encoding="utf-8"))


def text(value):
    if value is None:
        return ""
    return str(value).strip()


def compact_text(value, limit=32000):
    value = text(value).replace("\x00", "")
    return value if len(value) <= limit else f"{value[:limit - 16]}...(已截断)"


def canonical_source_url(value):
    value = text(value)
    if not re.match(r"^https?://", value, flags=re.I):
        return value.rstrip("/")
    try:
        parsed = urlsplit(value)
        query_items = parse_qsl(parsed.query, keep_blank_values=True)
        query = "" if query_items and all(key == "code" for key, _ in query_items) else parsed.query
        path = parsed.path.rstrip("/") or "/"
        rendered = urlunsplit(
            (
                parsed.scheme.lower(),
                parsed.netloc.lower(),
                path,
                query,
                "",
            )
        )
        return rendered.rstrip("/") if path != "/" else rendered.rstrip("/")
    except ValueError:
        return value.rstrip("/")


def plain_markdown(value):
    value = text(value)
    value = re.sub(r"\[([^\]]+)\]\((https?://[^)\s]+)\)", r"\1", value)
    value = re.sub(r"`([^`]+)`", r"\1", value)
    value = re.sub(r"<[^>]+>", " ", value)
    value = re.sub(r":::[\s\S]*?:::", " ", value)
    return re.sub(r"\s+", " ", value).strip()


def normalize_param_key(value):
    return re.sub(r"[^a-z0-9]", "", text(value).lower())


def normalize_rsshub_route(value):
    wildcard_index = 0
    pattern_depth = 0
    output = []
    for character in text(value):
        if character == "{":
            pattern_depth += 1
            output.append(character)
            continue
        if character == "}":
            pattern_depth = max(0, pattern_depth - 1)
            output.append(character)
            continue
        if character != "*" or pattern_depth > 0:
            output.append(character)
            continue
        wildcard_index += 1
        suffix = "" if wildcard_index == 1 else str(wildcard_index)
        if output and output[-1] != "/":
            output.append("/")
        output.append(f":wildcard{suffix}{{.+}}?")
    normalized = re.sub(r"/{2,}", "/", "".join(output))
    return normalized.rstrip("/") if len(normalized) > 1 else normalized


def parameter_label(key, description):
    normalized = normalize_param_key(key)
    source = plain_markdown(description)
    if normalized == "product":
        if re.search(r"repository path|mcr\.microsoft\.com|仓库路径", source, flags=re.I):
            return "产品路径"
        if re.search(r"公告分类|分类", source, flags=re.I):
            return "公告分类"
    if normalized in {"id", "aid"}:
        for keyword, label in [
            ("公众号", "公众号 ID"),
            ("用户", "用户 ID"),
            ("账号", "账号 ID"),
            ("频道", "频道 ID"),
            ("栏目", "栏目 ID"),
            ("分类", "分类 ID"),
            ("话题", "话题 ID"),
            ("视频", "视频 ID"),
            ("文章", "文章 ID"),
            ("列表", "列表 ID"),
            ("番号", "番号前缀"),
        ]:
            if keyword in source:
                return label
    return PARAMETER_LABELS.get(normalized, key)


def parameter_metadata(value):
    if isinstance(value, str):
        return {"description": value, "default": "", "options": []}
    if not isinstance(value, dict):
        return {"description": "", "default": "", "options": []}
    options = []
    for option in value.get("options") or []:
        if isinstance(option, str):
            options.append({"label": option, "value": option})
        elif isinstance(option, dict):
            options.append(
                {
                    "label": text(option.get("label") or option.get("value")),
                    "value": text(option.get("value")),
                }
            )
    return {
        "description": text(value.get("description")),
        "default": text(value.get("default")),
        "options": [item for item in options if item["value"]],
    }


def route_parameters(route):
    pattern = re.compile(r":([A-Za-z0-9_]+)(?:\{([^}]*)\})?(\?)?")
    return [
        {
            "key": match.group(1),
            "catch_all": bool(match.group(2)),
            "optional": bool(match.group(3)),
        }
        for match in pattern.finditer(route)
    ]


def example_parameters(route, example):
    route_segments = [item for item in text(route).split("/") if item]
    example_segments = [item for item in text(example).split("/") if item]
    values = {}
    example_index = 0
    parameter_segment = re.compile(r"^:([A-Za-z0-9_]+)(?:\{([^}]*)\})?(\?)?$")
    for segment in route_segments:
        match = parameter_segment.match(segment)
        if not match:
            if example_index < len(example_segments) and example_segments[example_index] == segment:
                example_index += 1
            continue
        key, catch_all = match.group(1), match.group(2)
        if catch_all:
            values[key] = unquote("/".join(example_segments[example_index:]))
            break
        if example_index < len(example_segments):
            values[key] = unquote(example_segments[example_index])
            example_index += 1
    return values


def runtime_requirements(features):
    features = features if isinstance(features, dict) else {}
    config = features.get("requireConfig")
    required = []
    descriptions = []
    if isinstance(config, list):
        for item in config:
            if isinstance(item, dict):
                name = text(item.get("name"))
                if name:
                    required.append(name)
                    descriptions.append(f"{name}: {text(item.get('description'))}")
            elif text(item):
                required.append(text(item))
    elif isinstance(config, str):
        required.append(config)
    elif config is True:
        required.append("需要平台专用配置，详见路由说明")
    return {
        "required": sorted(set(required)),
        "description": "\n".join(descriptions),
        "require_puppeteer": bool(features.get("requirePuppeteer")),
        "anti_crawler": bool(features.get("antiCrawler")),
    }


def extract_links(value):
    links = []
    seen = set()
    for match in re.finditer(r"\[([^\]]+)\]\((https?://[^)\s]+)\)", text(value)):
        if match.group(2) not in seen:
            seen.add(match.group(2))
            links.append((match.group(1), match.group(2)))
    for match in re.finditer(r"https?://[^\s)`\]]+", text(value)):
        url = match.group(0)
        if url not in seen:
            seen.add(url)
            links.append(("参考地址", url))
    return links


def parameter_location_hint(key, description, namespace_url):
    normalized = normalize_param_key(key)
    source = plain_markdown(description)
    explicit_hints = {
        "communityurl": "复制目标社区主页的完整地址。",
        "cost": "填写可接受的最高月租金额，单位为欧元，只填数字。",
        "district": "填写目标区域名称；需要多个区域时按路由说明分隔。",
        "flaeche": "填写面积范围，例如 40- 表示至少 40 平方米，40-60 表示 40 至 60 平方米。",
        "genossenschaft": "填写目标建房合作社名称；需要多个时按路由说明分隔。",
        "hasproperty": "填写 on 表示包含产权房，填写 off 表示不包含。",
        "hasrent": "填写 on 表示包含租赁房，填写 off 表示不包含。",
        "hasrentoption": "填写 on 表示包含先租后买房源，填写 off 表示不包含。",
        "industry": "从该路由说明的分类表中选择分类代码。",
        "intention": "填写 kauf 表示购买，填写 miete 表示租赁。",
        "merkmale": "填写房源特征代码；多个值使用 -- 连接，例如 balkon--garten。",
        "ownfunds": "填写可投入的自有资金上限，只填数字。",
        "preis": "填写价格范围，例如 -1000 表示最高 1000，500-1000 表示 500 至 1000。",
        "private": "访问私有列表时填写任意非空值；公开列表留空。",
        "room": "填写最少房间数，只填数字。",
        "safesearch": "使用非 R18 站点时填写 true，否则填写 false。",
        "size": "填写最小面积，单位为平方米，只填数字。",
        "sorttype": "填写排序代码；该路由默认 2，表示按时间排序。",
        "specialid": "打开目标板块页面，从地址栏中提取板块 ID。",
        "unterregionen": "填写子区域代码；多个值按路由说明连接。",
        "zimmer": "填写最少房间数，例如 2。",
    }
    if normalized in explicit_hints:
        return explicit_hints[normalized]
    if normalized == "product" and re.search(
        r"repository path|mcr\.microsoft\.com|仓库路径",
        source,
        flags=re.I,
    ):
        return "填写 mcr.microsoft.com 域名后的产品仓库路径，例如 dotnet/framework/runtime。"
    if normalized == "product" and re.search(r"公告分类|分类", source, flags=re.I):
        return "按路由说明填写公告分类代码，例如 live、vc 或 wh。"
    if normalized.startswith("wildcard"):
        return "打开目标页面并设置所需筛选条件，复制平台域名后的完整路径或筛选参数片段。"
    if normalized == "configid":
        return "该值对应 RSSHub 服务端预先配置的 Discourse 配置 ID，由部署管理员提供。"
    if normalized == "fulltext":
        return "填写 1 表示获取通知指向帖子的全文，留空表示关闭全文获取。"
    if normalized == "favcat":
        return "打开 E-Hentai 收藏页面，从地址栏的 favcat 参数中复制收藏夹编号。"
    if normalized == "params" and "e-hentai" in source.lower():
        return "打开 E-Hentai 搜索结果页，复制地址栏问号后面的完整搜索参数。"
    if normalized == "email":
        return "填写已在 RSSHub 服务端 IMAP 配置中授权的邮箱地址。"
    if normalized == "folder":
        return "填写邮箱文件夹名称，例如 INBOX；不确定时使用默认收件箱。"
    if any(token in source.lower() for token in ["get from url", "found in url", "url 中", "网址中", "地址中"]):
        return "打开目标页面，从浏览器地址栏按说明截取对应路径、ID 或用户名。"
    if normalized in {"user", "username", "account", "author"}:
        return "打开目标账号主页，填写地址栏中账号标识，通常是 @ 后或最后一段。"
    if normalized in {"uid", "userid"}:
        return "打开目标用户主页，从地址栏或页面分享链接中找到用户 ID。"
    if normalized in {"id", "aid", "fid", "channelid", "categoryid", "tagid", "status"}:
        return "打开目标内容、栏目或列表页面，从地址栏最后几段提取对应 ID。"
    if normalized in {"category", "section", "channel", "board", "tag", "topic"}:
        return "进入目标分类、栏目、频道或话题页，从地址栏路径或页面筛选项中取得参数。"
    if normalized in {"keyword", "keywords", "query"}:
        return "直接填写希望订阅的搜索关键词；包含空格或特殊字符时由系统编码。"
    if normalized in {"url"}:
        return "复制目标页面完整网址，不要填写 RSSHub 地址。"
    if normalized in {"domain"}:
        return "复制目标网站域名，例如 example.com，不包含页面路径。"
    if normalized in {"path"}:
        return "打开目标页面，填写域名之后的页面路径。"
    if normalized in {"lang", "language", "country", "region", "city"}:
        return "按路由选项选择语言或地区；无特殊要求时使用默认值。"
    if normalized in {"sort", "order", "mode", "type", "filter", "period", "limit", "page"}:
        return "按说明选择筛选或排序值；可选参数不确定时留空使用默认值。"
    if normalized == "routeparams":
        return "这是高级可选项，按路由说明填写 key=value，多项使用 & 连接；普通用户可留空。"
    if namespace_url:
        return f"优先查看目标平台 {namespace_url} 的页面地址和 RSSHub 路由说明。"
    return "按参数说明从目标页面地址、账号主页或分类页面中查找；可选参数不确定时留空。"


def parameter_hint(key, required, description, default_value, options, example, namespace_url):
    label = parameter_label(key, description)
    parts = [parameter_location_hint(key, description, namespace_url)]
    if example:
        parts.append(f"示例：{example}。")
    if options:
        rendered = "、".join(
            f"{item['label']}={item['value']}" if item["label"] != item["value"] else item["value"]
            for item in options[:20]
        )
        parts.append(f"可选值：{rendered}。")
    if default_value:
        parts.append(f"默认值：{default_value}。")
    if not required:
        parts.append("该参数可选，可留空。")
    return f"{label}：{''.join(parts)}"


def parameter_placeholder(key, description, example, default_value, options):
    label = parameter_label(key, description)
    if example:
        return f"例如：{example}"
    if default_value:
        return f"默认：{default_value}"
    if options:
        return f"请选择{label}"
    return f"请输入{label}"


def explicit_query_parameter(value):
    return bool(
        re.search(
            r"\bquery\s+param(?:eter)?\b",
            plain_markdown(parameter_metadata(value)["description"]),
            flags=re.I,
        )
    )


def parameter_bindings(parsed_params, parameter_map):
    bindings = {}
    used = set()
    for item in parsed_params:
        key = item["key"]
        if key in parameter_map:
            bindings[key] = key
            used.add(key)
    for item in parsed_params:
        key = item["key"]
        if key in bindings:
            continue
        normalized = normalize_param_key(key)
        matches = [
            candidate
            for candidate in parameter_map
            if candidate not in used and normalize_param_key(candidate) == normalized
        ]
        if len(matches) == 1:
            bindings[key] = matches[0]
            used.add(matches[0])
    unresolved = [item["key"] for item in parsed_params if item["key"] not in bindings]
    unused = [key for key in parameter_map if key not in used]
    if (
        len(unresolved) == 1
        and len(unused) == 1
        and not explicit_query_parameter(parameter_map[unused[0]])
    ):
        bindings[unresolved[0]] = unused[0]
        used.add(unused[0])
    return bindings, [key for key in parameter_map if key not in used]


def parse_markdown_tables(value):
    lines = text(value).splitlines()
    tables = []
    index = 0
    while index + 1 < len(lines):
        header = lines[index].strip()
        separator = lines[index + 1].strip()
        if (
            header.startswith("|")
            and separator.startswith("|")
            and re.search(r"\|\s*:?-{3,}", separator)
        ):
            headers = [cell.strip() for cell in header.strip("|").split("|")]
            rows = []
            index += 2
            while index < len(lines) and lines[index].strip().startswith("|"):
                cells = [cell.strip() for cell in lines[index].strip().strip("|").split("|")]
                if len(cells) >= len(headers):
                    rows.append(cells[: len(headers)])
                index += 1
            tables.append((headers, rows))
            continue
        index += 1
    return tables


def db_channels():
    query = """
select json_build_object(
  'channelKey', f_channel_key,
  'channelName', f_channel_name,
  'entryType', f_entry_type,
  'sourceUrl', coalesce(f_source_url, ''),
  'lifecycleStatus', f_lifecycle_status,
  'configStatus', f_config_status,
  'templateSchema', f_template_schema_json,
  'config', f_config_json,
  'meta', f_meta_json
)::text
from tb_inspiration_channel
where f_deleted = 0
order by f_id
""".strip()
    try:
        result = subprocess.run(
            [
                "docker",
                "exec",
                "pip-studio-postgres",
                "psql",
                "-U",
                "pip_studio",
                "-d",
                DEFAULT_DATABASE,
                "-At",
                "-c",
                query,
            ],
            check=True,
            capture_output=True,
            text=True,
            timeout=90,
        )
    except (OSError, subprocess.SubprocessError):
        return []
    rows = []
    for line in result.stdout.splitlines():
        line = line.strip()
        if line:
            rows.append(json.loads(line))
    return rows


def current_coverage(rows):
    route_templates = set()
    rsshub_routes = set()
    concrete_urls = set()
    channel_keys = set()
    duplicate_route_counts = Counter()
    template_schemas = {}
    for row in rows:
        channel_keys.add(text(row.get("channelKey")))
        config = row.get("config") if isinstance(row.get("config"), dict) else {}
        meta = row.get("meta") if isinstance(row.get("meta"), dict) else {}
        template_schema = (
            row.get("templateSchema")
            if isinstance(row.get("templateSchema"), dict)
            else {}
        )
        source_url = text(row.get("sourceUrl"))
        folo_catalog = config.get("foloCatalog") if isinstance(config.get("foloCatalog"), dict) else {}
        rsshub_catalog = (
            config.get("rsshubCatalog")
            if isinstance(config.get("rsshubCatalog"), dict)
            else {}
        )
        candidates = [
            source_url,
            meta.get("foloUrl"),
            meta.get("rsshubUrl"),
            folo_catalog.get("sourceUrl"),
            rsshub_catalog.get("sourceUrl"),
            config.get("feedUrl"),
            meta.get("canonicalSourceUrl"),
        ]
        candidates.extend(meta.get("aliasUrls") or [])
        candidates.extend(folo_catalog.get("aliasUrls") or [])
        candidates.extend(config.get("sourceCandidates") or [])
        for candidate in candidates:
            candidate = text(candidate)
            if candidate:
                concrete_urls.add(candidate)
                concrete_urls.add(canonical_source_url(candidate))
        route = normalize_rsshub_route(
            config.get("routeTemplate") or meta.get("fullRoute") or config.get("route")
        )
        if config.get("providerType") == "rsshub" and route.startswith("/"):
            rsshub_routes.add(route)
            if template_schema:
                template_schemas.setdefault(route, template_schema)
            is_route_definition = (
                row.get("entryType") == "route_template"
                or (
                    row.get("entryType") == "executable_channel"
                    and not isinstance(config.get("foloCatalog"), dict)
                    and text(meta.get("catalogType")) != "rsshub_top_feed"
                )
            )
            if is_route_definition:
                duplicate_route_counts[route] += 1
        if row.get("entryType") == "route_template" and route:
            if route.startswith("/"):
                route_templates.add(route)
    return {
        "route_templates": route_templates,
        "rsshub_routes": rsshub_routes,
        "concrete_urls": concrete_urls,
        "channel_keys": channel_keys,
        "duplicate_route_counts": duplicate_route_counts,
        "template_schemas": template_schemas,
        "row_count": len(rows),
    }


def workbook_rows():
    folo = read_json(FOLO_CATALOG)
    rsshub = read_json(RSSHUB_CATALOG)
    folo_coverage = read_json(FOLO_COVERAGE)
    discover_sources = read_json(DISCOVER_SOURCES) if DISCOVER_SOURCES.exists() else []
    discover_keys = {text(item.get("key")) for item in discover_sources}
    db_rows = db_channels()
    coverage = current_coverage(db_rows)

    replacements = {
        text(item.get("originalUrl")): text(item.get("replacementUrl"))
        for item in folo_coverage.get("replacements") or []
    }
    unsupported = {
        text(item.get("url")): text(item.get("reason"))
        for item in folo_coverage.get("unsupportedDirect") or []
    }

    namespaces = []
    routes = []
    parameters = []
    top_feeds = []
    extended_parameters = []
    route_by_key = {}

    for namespace_key, namespace in sorted(rsshub.items()):
        namespace_routes = namespace.get("routes") or {}
        namespace_runtime = Counter()
        namespace_top_feed_count = 0
        for full_route, route in sorted(namespace_routes.items()):
            features = runtime_requirements(route.get("features"))
            if features["required"]:
                namespace_runtime["需要服务端配置"] += 1
            if features["require_puppeteer"]:
                namespace_runtime["需要浏览器"] += 1
            if features["anti_crawler"]:
                namespace_runtime["有反爬"] += 1

            normalized_route = normalize_rsshub_route(full_route)
            parsed_params = route_parameters(normalized_route)
            examples = example_parameters(normalized_route, route.get("example"))
            parameter_map = route.get("parameters") or {}
            bindings, supplemental_parameter_names = parameter_bindings(
                parsed_params, parameter_map
            )
            required_names = [item["key"] for item in parsed_params if not item["optional"]]
            optional_names = [item["key"] for item in parsed_params if item["optional"]]
            all_param_names = [item["key"] for item in parsed_params]
            for extra_name in supplemental_parameter_names:
                if extra_name not in all_param_names:
                    all_param_names.append(extra_name)

            route_top_feeds = route.get("topFeeds") or []
            namespace_top_feed_count += len(route_top_feeds)
            test = route.get("test") if isinstance(route.get("test"), dict) else {}
            route_row = {
                "平台Key": namespace_key,
                "平台名称": text(namespace.get("name")),
                "平台域名": text(namespace.get("url")),
                "渠道名称": text(route.get("name")),
                "完整路由模板": full_route,
                "Folo输入格式": f"rsshub://{full_route.lstrip('/')}",
                "示例路由": text(route.get("example")),
                "分类": "、".join(route.get("categories") or namespace.get("categories") or []),
                "热度": route.get("heat") or 0,
                "必填参数": "、".join(required_names),
                "可选参数": "、".join(optional_names),
                "参数数量": len(all_param_names),
                "热门实例数": len(route_top_feeds),
                "需要服务端配置": "是" if features["required"] else "否",
                "服务端配置项": "、".join(features["required"]),
                "需要浏览器": "是" if features["require_puppeteer"] else "否",
                "存在反爬": "是" if features["anti_crawler"] else "否",
                "测试状态": test.get("code", ""),
                "维护者": "、".join(route.get("maintainers") or []),
                "填写提示摘要": "；".join(
                    parameter_hint(
                        item["key"],
                        not item["optional"],
                        parameter_metadata(parameter_map.get(item["key"]))["description"],
                        parameter_metadata(parameter_map.get(item["key"]))["default"],
                        parameter_metadata(parameter_map.get(item["key"]))["options"],
                        examples.get(item["key"], ""),
                        text(namespace.get("url")),
                    )
                    for item in parsed_params
                ),
                "路由说明": compact_text(route.get("description")),
                "平台说明": compact_text(namespace.get("description")),
                "源码位置": text(route.get("location")),
                "Pip数据库是否有模板": "是" if normalized_route in coverage["rsshub_routes"] else "否",
                "Pip数据库模板重复数": coverage["duplicate_route_counts"].get(normalized_route, 0),
            }
            routes.append(route_row)
            route_by_key[full_route] = route_row

            parsed_by_name = {item["key"]: item for item in parsed_params}
            for position, name in enumerate(all_param_names, start=1):
                parsed = parsed_by_name.get(name)
                source_name = bindings.get(name, name)
                meta = parameter_metadata(parameter_map.get(source_name))
                required = bool(parsed and not parsed["optional"])
                example = examples.get(name) or meta["default"]
                links = extract_links(meta["description"])
                schema = coverage["template_schemas"].get(normalized_route) or {}
                schema_properties = (
                    schema.get("properties")
                    if isinstance(schema.get("properties"), dict)
                    else {}
                )
                schema_property = (
                    schema_properties.get(name)
                    if isinstance(schema_properties.get(name), dict)
                    else {}
                )
                parameter_title = text(schema_property.get("title")) or parameter_label(
                    source_name, meta["description"]
                )
                schema_description = text(schema_property.get("description"))
                schema_example = text(schema_property.get("example"))
                schema_placeholder = text(schema_property.get("placeholder"))
                concise_hint = schema_description or parameter_hint(
                    source_name,
                    required,
                    meta["description"],
                    meta["default"],
                    meta["options"],
                    example,
                    text(namespace.get("url")),
                )
                if schema_example and f"示例：{schema_example}" not in concise_hint:
                    concise_hint = f"{concise_hint.rstrip('。')}。示例：{schema_example}。"
                parameters.append(
                    {
                        "平台Key": namespace_key,
                        "平台名称": text(namespace.get("name")),
                        "渠道名称": text(route.get("name")),
                        "完整路由模板": full_route,
                        "参数顺序": position,
                        "参数Key": name,
                        "上游参数Key": source_name,
                        "参数中文名": parameter_title,
                        "是否必填": "是" if required else "否",
                        "Folo表单是否展示": "是" if parsed else "否",
                        "Pip表单是否展示": "是" if schema_property else "否",
                        "是否吞并后续路径": "是" if parsed and parsed["catch_all"] else "否",
                        "默认值": meta["default"],
                        "示例值": schema_example or example,
                        "输入框占位提示": schema_placeholder
                        or parameter_placeholder(
                            source_name,
                            meta["description"],
                            example,
                            meta["default"],
                            meta["options"],
                        ),
                        "可选值": "；".join(
                            f"{item['label']}={item['value']}"
                            if item["label"] != item["value"]
                            else item["value"]
                            for item in meta["options"]
                        ),
                        "简明填写提示": concise_hint,
                        "参数去哪里找": parameter_location_hint(
                            source_name, meta["description"], text(namespace.get("url"))
                        ),
                        "原始参数说明": compact_text(meta["description"]),
                        "参数帮助链接": "\n".join(url for _, url in links),
                        "需要服务端配置项": "、".join(features["required"]),
                    }
                )

            for feed in route_top_feeds:
                feed_url = text(feed.get("url"))
                feed_in_database = (
                    feed_url in coverage["concrete_urls"]
                    or canonical_source_url(feed_url) in coverage["concrete_urls"]
                )
                if feed_in_database:
                    pip_coverage_status = "具体实例已入库"
                    not_imported_reason = ""
                elif feed.get("errorMessage"):
                    pip_coverage_status = "快照失效未入库"
                    not_imported_reason = text(feed.get("errorMessage"))
                elif not parsed_params:
                    pip_coverage_status = "固定路由已覆盖"
                    not_imported_reason = "所属路由无需参数，可直接订阅，不重复保存热门实例。"
                else:
                    pip_coverage_status = "未覆盖"
                    not_imported_reason = "可用热门实例未在数据库中找到。"
                top_feeds.append(
                    {
                        "平台Key": namespace_key,
                        "平台名称": text(namespace.get("name")),
                        "渠道名称": text(route.get("name")),
                        "所属路由模板": full_route,
                        "Feed标题": text(feed.get("title")),
                        "Feed地址": feed_url,
                        "站点地址": text(feed.get("siteUrl")),
                        "Feed ID": text(feed.get("id")),
                        "快照可用状态": "快照无错误" if not feed.get("errorMessage") else "快照有错误",
                        "错误时间": text(feed.get("errorAt")),
                        "错误信息": compact_text(feed.get("errorMessage")),
                        "Pip数据库是否已有实例": "是" if feed_in_database else "否",
                        "Pip覆盖状态": pip_coverage_status,
                        "未入库原因": compact_text(not_imported_reason),
                    }
                )

            descriptions = [
                ("平台级", namespace.get("description")),
                ("路由级", route.get("description")),
            ]
            for scope, description in descriptions:
                for table_index, (headers, table_rows) in enumerate(
                    parse_markdown_tables(description), start=1
                ):
                    normalized_headers = [normalize_param_key(item) for item in headers]
                    if not any(
                        key in {"key", "parameter", "parameters", "参数", "name"}
                        for key in normalized_headers
                    ):
                        continue
                    for cells in table_rows:
                        extended_parameters.append(
                            {
                                "平台Key": namespace_key,
                                "平台名称": text(namespace.get("name")),
                                "适用范围": scope,
                                "完整路由模板": full_route if scope == "路由级" else f"/{namespace_key}/*",
                                "表格序号": table_index,
                                "参数Key": plain_markdown(cells[0]),
                                "说明": compact_text(plain_markdown(cells[1]) if len(cells) > 1 else ""),
                                "接受值": compact_text(plain_markdown(cells[2]) if len(cells) > 2 else ""),
                                "默认值": compact_text(plain_markdown(cells[3]) if len(cells) > 3 else ""),
                                "原始表头": " | ".join(headers),
                            }
                        )

        namespaces.append(
            {
                "平台Key": namespace_key,
                "平台名称": text(namespace.get("name")),
                "平台域名": text(namespace.get("url")),
                "平台分类": "、".join(namespace.get("categories") or []),
                "平台热度": namespace.get("heat") or 0,
                "路由模板数": len(namespace_routes),
                "热门实例数": namespace_top_feed_count,
                "Folo发现页静态目录": "是" if namespace_key in discover_keys else "否",
                "需要服务端配置的路由数": namespace_runtime["需要服务端配置"],
                "需要浏览器的路由数": namespace_runtime["需要浏览器"],
                "存在反爬的路由数": namespace_runtime["有反爬"],
                "平台说明": compact_text(namespace.get("description")),
            }
        )

    fixed_feeds = []
    for entry in folo.get("entries") or []:
        url = text(entry.get("url"))
        if url.startswith("rsshub://"):
            source_type = "RSSHub固定实例"
        elif re.match(r"^https?://", url, flags=re.I):
            source_type = "直连Feed"
        else:
            source_type = "Folo内部源"
        replacement_url = replacements.get(url, "")
        if url in coverage["concrete_urls"] or canonical_source_url(url) in coverage["concrete_urls"]:
            pip_status = "原地址已入库"
        elif replacement_url and (
            replacement_url in coverage["concrete_urls"]
            or canonical_source_url(replacement_url) in coverage["concrete_urls"]
        ):
            pip_status = "替代地址已入库"
        elif url in unsupported:
            pip_status = "源已失效未入库"
        elif source_type == "Folo内部源":
            pip_status = "内部页面不需入库"
        else:
            pip_status = "未在当前数据库找到"
        fixed_feeds.append(
            {
                "标题": text(entry.get("title")),
                "来源类型": source_type,
                "Feed地址": url,
                "站点地址": text(entry.get("siteUrl")),
                "语言": text(entry.get("language")),
                "视图类型": entry.get("view", 0),
                "来源位置": "、".join(entry.get("sourceKeys") or []),
                "Folo Feed ID": "、".join(entry.get("foloFeedIds") or []),
                "周更新数": (entry.get("analytics") or {}).get("updatesPerWeek", ""),
                "订阅人数": (entry.get("analytics") or {}).get("subscriptionCount", ""),
                "活跃订阅人数": (entry.get("analytics") or {}).get(
                    "activeSubscriptionCount", ""
                ),
                "替代地址": replacement_url,
                "失效原因": unsupported.get(url, ""),
                "Pip当前覆盖状态": pip_status,
                "描述": compact_text(entry.get("description")),
            }
        )

    mechanisms = [
        {
            "能力层": "普通关键词搜索",
            "Folo实现": "客户端调用 followClient.api.discover.discover，由 api.folo.is 服务端搜索全局 Feed/列表索引。",
            "是否可静态穷举": "否",
            "渠道规模": "动态增长，无固定总数",
            "Twitter为何很多": "任意 Twitter 账号都可由 /twitter/user/:id 模板实例化；已被用户添加或服务端发现的实例会进入全局搜索结果。",
            "对Pip的含义": "不能靠导入固定频道实现全面覆盖，需要支持 URL/关键词发现、模板实例化和全局 Feed 索引。",
            "代码证据": "Folo apps/desktop/.../DiscoverForm.tsx；默认 API https://api.folo.is",
        },
        {
            "能力层": "Folo内置推荐",
            "Folo实现": "移动端中英文 onboarding 列表加 trending 快照。",
            "是否可静态穷举": "是",
            "渠道规模": f"{len(fixed_feeds)} 条去重固定 Feed",
            "Twitter为何很多": "这里只包含少量精选 Twitter 账号，不代表全部搜索结果。",
            "对Pip的含义": "适合作为系统推荐种子，不应作为 Folo 全能力覆盖口径。",
            "代码证据": "Folo apps/mobile/src/modules/onboarding/feeds*.json；项目 folo-channel-catalog.snapshot.json",
        },
        {
            "能力层": "RSSHub平台与路由发现",
            "Folo实现": "客户端调用 discover.rsshub / discover.rsshubRoute 获取平台、路由、参数和热门实例。",
            "是否可静态穷举": "可按快照枚举",
            "渠道规模": f"{len(namespaces)} 个平台，{len(routes)} 条路由模板",
            "Twitter为何很多": "Twitter 有多种路由；用户、关键词、列表、媒体等路由可继续实例化。",
            "对Pip的含义": "需要完整保存路由模板、必填/可选参数、服务端配置和实例创建能力。",
            "代码证据": "Folo apps/desktop/layer/renderer/src/queries/discover.ts；RSSHub 路由快照",
        },
        {
            "能力层": "RSSHub热门实例",
            "Folo实现": "每条路由可附带 topFeeds，作为可直接订阅的热门具体实例。",
            "是否可静态穷举": "可按快照枚举",
            "渠道规模": f"{len(top_feeds)} 条实例记录",
            "Twitter为何很多": "Twitter 路由下会展示热门账号、关键词、列表等具体 Feed。",
            "对Pip的含义": "可作为高热推荐导入，但必须保留错误状态和运行配置要求，不能一律标记可用。",
            "代码证据": "rsshub-routes.snapshot.json 的 routes.*.topFeeds",
        },
        {
            "能力层": "直接RSS/任意URL添加",
            "Folo实现": "用户输入 http(s) URL，Folo 服务端发现页面中的 Feed 或直接解析 Feed。",
            "是否可静态穷举": "否",
            "渠道规模": "互联网开放集合",
            "Twitter为何很多": "除 RSSHub 外，也可能命中服务端已经登记的 Feed。",
            "对Pip的含义": "需要订阅时即时发现与校验，而不是提前把所有 URL 写进数据库。",
            "代码证据": "Folo DiscoverForm 的 rss/search 两种输入模式",
        },
    ]

    missing_routes = [
        row for row in routes if row["Pip数据库是否有模板"] == "否"
    ]
    snapshot_route_keys = {
        normalize_rsshub_route(row["完整路由模板"])
        for row in routes
    }
    matched_route_keys = snapshot_route_keys.intersection(coverage["rsshub_routes"])
    extra_route_keys = coverage["rsshub_routes"].difference(snapshot_route_keys)
    missing_top_feeds = [
        row for row in top_feeds if row["Pip覆盖状态"] == "未覆盖"
    ]
    fixed_status_counts = Counter(row["Pip当前覆盖状态"] for row in fixed_feeds)
    twitter_rows = [
        {
            "记录类型": "路由模板",
            "名称": row["渠道名称"],
            "地址或模板": row["完整路由模板"],
            "必填参数": row["必填参数"],
            "可选参数": row["可选参数"],
            "服务端配置": row["服务端配置项"],
            "Folo快照状态": row["测试状态"],
            "Pip当前状态": (
                "模板已入库"
                if row["Pip数据库是否有模板"] == "是"
                else "模板未入库"
            ),
            "说明": row["填写提示摘要"],
        }
        for row in routes
        if row["平台Key"] == "twitter"
    ]
    twitter_rows.extend(
        {
            "记录类型": "Folo固定推荐",
            "名称": row["标题"],
            "地址或模板": row["Feed地址"],
            "必填参数": "无，已实例化",
            "可选参数": "",
            "服务端配置": "TWITTER_AUTH_TOKEN 等 Twitter 服务端凭据",
            "Folo快照状态": "固定推荐",
            "Pip当前状态": row["Pip当前覆盖状态"],
            "说明": "具体 Twitter 账号实例。",
        }
        for row in fixed_feeds
        if row["Feed地址"].startswith("rsshub://twitter/")
    )
    twitter_rows.extend(
        {
            "记录类型": "RSSHub热门实例",
            "名称": row["Feed标题"],
            "地址或模板": row["Feed地址"],
            "必填参数": "无，已实例化",
            "可选参数": "",
            "服务端配置": "按所属路由要求配置",
            "Folo快照状态": row["快照可用状态"],
            "Pip当前状态": (
                "实例已入库"
                if row["Pip数据库是否已有实例"] == "是"
                else "实例未入库"
            ),
            "说明": row["错误信息"],
        }
        for row in top_feeds
        if row["平台Key"] == "twitter"
    )

    summary = {
        "生成时间": datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
        "Folo参考版本": folo.get("sourceVersion", ""),
        "Folo固定推荐Feed": len(fixed_feeds),
        "RSSHub平台命名空间": len(namespaces),
        "RSSHub路由模板": len(routes),
        "路由参数定义": len(parameters),
        "扩展参数表记录": len(extended_parameters),
        "RSSHub热门实例": len(top_feeds),
        "RSSHub可用热门实例": sum(
            1 for row in top_feeds if row["快照可用状态"] == "快照无错误"
        ),
        "RSSHub失效热门实例": sum(
            1 for row in top_feeds if row["快照可用状态"] == "快照有错误"
        ),
        "Folo发现页静态平台": len(discover_keys),
        "当前数据库渠道": coverage["row_count"],
        "当前数据库RSSHub路由能力": len(coverage["rsshub_routes"]),
        "当前数据库参数模板": len(coverage["route_templates"]),
        "与当前RSSHub快照精确匹配模板": len(matched_route_keys),
        "当前数据库缺失RSSHub模板": len(missing_routes),
        "当前数据库快照外模板": len(extra_route_keys),
        "当前数据库已有具体Feed": len(coverage["concrete_urls"]),
        "Folo固定推荐原地址已入库": fixed_status_counts["原地址已入库"],
        "Folo固定推荐替代地址已入库": fixed_status_counts["替代地址已入库"],
        "Folo固定推荐失效未入库": fixed_status_counts["源已失效未入库"],
        "可用热门实例未覆盖": len(missing_top_feeds),
        "Twitter路由模板": sum(1 for row in routes if row["平台Key"] == "twitter"),
        "Twitter固定推荐": sum(
            1 for row in fixed_feeds if row["Feed地址"].startswith("rsshub://twitter/")
        ),
        "Twitter热门实例": sum(1 for row in top_feeds if row["平台Key"] == "twitter"),
    }
    return {
        "summary": summary,
        "mechanisms": mechanisms,
        "fixed_feeds": fixed_feeds,
        "namespaces": namespaces,
        "routes": routes,
        "parameters": parameters,
        "extended_parameters": extended_parameters,
        "top_feeds": top_feeds,
        "missing_routes": missing_routes,
        "missing_top_feeds": missing_top_feeds,
        "twitter_rows": twitter_rows,
    }


def add_table_sheet(workbook, title, rows, widths=None):
    sheet = workbook.create_sheet(title)
    if not rows:
        sheet["A1"] = "无数据"
        return sheet
    headers = list(rows[0].keys())
    sheet.append(headers)
    for row in rows:
        sheet.append([compact_text(row.get(header, "")) for header in headers])

    for cell in sheet[1]:
        cell.fill = HEADER_FILL
        cell.font = HEADER_FONT
        cell.alignment = Alignment(horizontal="center", vertical="center", wrap_text=True)
    sheet.row_dimensions[1].height = 32
    sheet.freeze_panes = "A2"
    sheet.auto_filter.ref = sheet.dimensions

    for row in sheet.iter_rows(min_row=2):
        for cell in row:
            cell.font = BODY_FONT
            cell.alignment = Alignment(vertical="top", wrap_text=True)
            cell.border = THIN_BORDER

    if len(rows) <= 1_000_000:
        table = Table(
            displayName=f"T{len(workbook.worksheets):02d}{re.sub(r'[^A-Za-z0-9]', '', title)[:12] or 'Data'}",
            ref=sheet.dimensions,
        )
        table.tableStyleInfo = TableStyleInfo(
            name="TableStyleMedium2",
            showFirstColumn=False,
            showLastColumn=False,
            showRowStripes=True,
            showColumnStripes=False,
        )
        sheet.add_table(table)

    for index, header in enumerate(headers, start=1):
        width = (widths or {}).get(header)
        if width is None:
            samples = [text(rows[i].get(header, "")) for i in range(min(len(rows), 200))]
            width = min(max(len(header) + 2, max((len(item) for item in samples), default=0) + 2), 46)
        sheet.column_dimensions[get_column_letter(index)].width = width
    return sheet


def add_readme_sheet(workbook, data):
    sheet = workbook.active
    sheet.title = "说明与汇总"
    sheet.sheet_view.showGridLines = False
    sheet.column_dimensions["A"].width = 26
    sheet.column_dimensions["B"].width = 92
    sheet["A1"] = "Folo 全量渠道与参数梳理"
    sheet["A1"].font = TITLE_FONT
    sheet.merge_cells("A1:B1")
    sheet["A2"] = "关键结论"
    sheet["A2"].font = SECTION_FONT
    sheet["B2"] = (
        "Folo 的“渠道”不是一个固定清单。内置推荐、RSSHub 路由目录和服务端全局 Feed 搜索是三套机制。"
        "普通搜索结果来自 Folo 服务端动态索引，无法用静态 Excel 穷举；本工作簿完整枚举当前代码与快照可枚举的固定 Feed、"
        "RSSHub 平台、路由模板、参数、热门实例，并对照 Pip 当前数据库。"
    )
    sheet["B2"].fill = ACCENT_FILL
    sheet["B2"].alignment = Alignment(wrap_text=True, vertical="top")
    sheet.row_dimensions[2].height = 72

    row_index = 4
    sheet.cell(row_index, 1, "汇总指标").font = SECTION_FONT
    row_index += 1
    for key, value in data["summary"].items():
        sheet.cell(row_index, 1, key)
        sheet.cell(row_index, 2, value)
        row_index += 1

    row_index += 1
    sheet.cell(row_index, 1, "工作簿口径").font = SECTION_FONT
    row_index += 1
    notes = [
        ("Folo固定推荐", "中英文 onboarding 与 trending 的去重固定 Feed，共 337 条。之前“全面覆盖”主要核对的是这一层。"),
        ("RSSHub平台目录", "Folo 可浏览的平台命名空间；每个平台包含一条或多条可参数化路由。"),
        ("RSSHub路由模板", "真正决定“这个平台能订阅什么”的能力目录。必填参数由路由中的 :param 决定，可选参数由 :param? 决定。"),
        ("用户参数", "用户创建订阅实例时填写，例如 Twitter 用户名、列表 ID、关键词。"),
        ("服务端配置", "部署侧配置，例如 TWITTER_AUTH_TOKEN。它不是让普通用户填写的订阅参数。"),
        ("热门实例", "Folo/RSSHub 为路由附带的 topFeeds，可直接订阅，但快照可能记录失败或缺配置，不能一律视为可用。"),
        ("动态搜索", "Folo 普通搜索访问 api.folo.is 的全局 Feed 索引，数据随用户添加与服务端发现持续变化，无法静态列出“全部”。"),
        ("当前覆盖", "对照当前正在运行的 pip-studio-postgres；数据库不可访问时该列会全部按未覆盖处理。"),
    ]
    for key, value in notes:
        sheet.cell(row_index, 1, key)
        sheet.cell(row_index, 2, value)
        row_index += 1

    row_index += 1
    sheet.cell(row_index, 1, "源文件").font = SECTION_FONT
    row_index += 1
    sources = [
        ("Folo源码", str(FOLO_ROOT)),
        ("固定Feed快照", str(FOLO_CATALOG)),
        ("RSSHub路由快照", str(RSSHUB_CATALOG)),
        ("Folo覆盖结果", str(FOLO_COVERAGE)),
        ("Folo发现页平台目录", str(DISCOVER_SOURCES)),
    ]
    for key, value in sources:
        sheet.cell(row_index, 1, key)
        sheet.cell(row_index, 2, value)
        row_index += 1

    for row in sheet.iter_rows(min_row=1, max_row=row_index, min_col=1, max_col=2):
        for cell in row:
            if cell.coordinate != "A1" and not cell.font.bold:
                cell.font = BODY_FONT
            cell.alignment = Alignment(vertical="top", wrap_text=True)
            cell.border = THIN_BORDER
    return sheet


def build_workbook(output):
    data = workbook_rows()
    workbook = Workbook()
    add_readme_sheet(workbook, data)
    add_table_sheet(
        workbook,
        "Folo搜索机制",
        data["mechanisms"],
        {"Folo实现": 56, "Twitter为何很多": 52, "对Pip的含义": 58, "代码证据": 58},
    )
    add_table_sheet(
        workbook,
        "Folo固定推荐",
        data["fixed_feeds"],
        {"Feed地址": 58, "站点地址": 46, "描述": 72, "失效原因": 42},
    )
    add_table_sheet(
        workbook,
        "RSSHub平台目录",
        data["namespaces"],
        {"平台名称": 28, "平台域名": 36, "平台说明": 78},
    )
    add_table_sheet(
        workbook,
        "RSSHub路由模板",
        data["routes"],
        {
            "完整路由模板": 48,
            "Folo输入格式": 54,
            "示例路由": 48,
            "填写提示摘要": 82,
            "路由说明": 84,
            "平台说明": 64,
        },
    )
    add_table_sheet(
        workbook,
        "参数明细",
        data["parameters"],
        {
            "完整路由模板": 48,
            "简明填写提示": 76,
            "参数去哪里找": 58,
            "原始参数说明": 72,
            "参数帮助链接": 54,
        },
    )
    add_table_sheet(
        workbook,
        "扩展参数表",
        data["extended_parameters"],
        {"完整路由模板": 48, "说明": 72, "接受值": 44, "原始表头": 48},
    )
    add_table_sheet(
        workbook,
        "RSSHub热门实例",
        data["top_feeds"],
        {"所属路由模板": 48, "Feed地址": 62, "站点地址": 48, "错误信息": 82},
    )
    add_table_sheet(
        workbook,
        "Pip缺失路由模板",
        data["missing_routes"],
        {
            "完整路由模板": 48,
            "Folo输入格式": 54,
            "填写提示摘要": 82,
            "路由说明": 82,
        },
    )
    add_table_sheet(
        workbook,
        "Pip未收录热门实例",
        data["missing_top_feeds"],
        {"所属路由模板": 48, "Feed地址": 62, "错误信息": 82},
    )
    add_table_sheet(
        workbook,
        "Twitter专项",
        data["twitter_rows"],
        {"地址或模板": 72, "说明": 82, "服务端配置": 48},
    )

    for sheet in workbook.worksheets:
        sheet.sheet_properties.pageSetUpPr.fitToPage = True
        sheet.page_setup.fitToWidth = 1
        sheet.page_setup.fitToHeight = 0
        sheet.sheet_view.zoomScale = 85

    output.parent.mkdir(parents=True, exist_ok=True)
    workbook.save(output)
    return data["summary"]


def verify_workbook(path):
    workbook = load_workbook(path, read_only=True, data_only=False)
    expected = {
        "说明与汇总",
        "Folo搜索机制",
        "Folo固定推荐",
        "RSSHub平台目录",
        "RSSHub路由模板",
        "参数明细",
        "扩展参数表",
        "RSSHub热门实例",
        "Pip缺失路由模板",
        "Pip未收录热门实例",
        "Twitter专项",
    }
    missing = expected.difference(workbook.sheetnames)
    if missing:
        raise RuntimeError(f"工作簿缺少 Sheet: {sorted(missing)}")
    errors = []
    for sheet in workbook.worksheets:
        for row in sheet.iter_rows():
            for cell in row:
                if isinstance(cell.value, str) and cell.value.startswith(
                    ("#REF!", "#DIV/0!", "#VALUE!", "#N/A", "#NAME?")
                ):
                    errors.append(f"{sheet.title}!{cell.coordinate}={cell.value}")
    if errors:
        raise RuntimeError(f"工作簿存在公式错误: {errors[:20]}")
    return {
        "sheets": workbook.sheetnames,
        "rows": {sheet.title: sheet.max_row for sheet in workbook.worksheets},
        "errors": 0,
    }


def main():
    parser = argparse.ArgumentParser(description="生成 Folo 全量渠道与参数梳理工作簿")
    parser.add_argument("--output", type=Path, default=DEFAULT_OUTPUT)
    parser.add_argument("--json-output", type=Path)
    args = parser.parse_args()
    if args.json_output:
        data = workbook_rows()
        args.json_output.parent.mkdir(parents=True, exist_ok=True)
        args.json_output.write_text(
            json.dumps(data, ensure_ascii=False),
            encoding="utf-8",
        )
        print(
            json.dumps(
                {
                    "output": str(args.json_output),
                    "database": DEFAULT_DATABASE,
                    "summary": data["summary"],
                },
                ensure_ascii=False,
                indent=2,
            )
        )
        return
    summary = build_workbook(args.output)
    verification = verify_workbook(args.output)
    print(
        json.dumps(
            {
                "output": str(args.output),
                "summary": summary,
                "verification": verification,
            },
            ensure_ascii=False,
            indent=2,
        )
    )


if __name__ == "__main__":
    main()
