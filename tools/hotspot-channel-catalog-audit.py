#!/usr/bin/env python3
"""Audit the generated five-sheet hotspot/RSS channel workbook."""

from __future__ import annotations

import re
import sys
from collections import Counter, defaultdict
from pathlib import Path

import pandas as pd
from openpyxl import load_workbook

from hotspot_platform_normalization import is_dirty_platform_name


ROOT = Path(__file__).resolve().parents[1]
WORKBOOK_PATH = (
    ROOT
    / "docs/product-planning/data/hotspot-reference-coverage"
    / "V1.2.1平台热榜与RSS渠道梳理.xlsx"
)
EXPECTED_SHEETS = [
    "总览",
    "平台-热榜渠道",
    "平台-RSS渠道",
    "参考项目统计",
    "口径说明",
]
PLATFORM_SHEETS = ["平台-热榜渠道", "平台-RSS渠道"]
PLATFORM_REGIONS = {"国内平台", "国外平台"}
REGION_ORDER = {"国内平台": 0, "国外平台": 1}


def assert_equal(actual: object, expected: object, message: str):
    if actual != expected:
        raise AssertionError(f"{message}: actual={actual!r}, expected={expected!r}")


def load_sheets() -> dict[str, pd.DataFrame]:
    excel = pd.ExcelFile(WORKBOOK_PATH)
    assert_equal(excel.sheet_names, EXPECTED_SHEETS, "Sheet 结构不一致")
    sheets = pd.read_excel(WORKBOOK_PATH, sheet_name=None, dtype=object)
    merge_columns = {
        "平台-热榜渠道": [
            "平台区域",
            "平台Key",
            "平台名称",
        ],
        "平台-RSS渠道": [
            "平台区域",
            "平台Key",
            "平台名称",
            "平台订阅类型",
        ],
    }
    for name, columns in merge_columns.items():
        sheets[name][columns] = sheets[name][columns].ffill()
    return sheets


def audit_excel_cells():
    workbook = load_workbook(WORKBOOK_PATH, read_only=True, data_only=False)
    errors = []
    formulas = []
    for sheet in workbook.worksheets:
        for row in sheet.iter_rows():
            for cell in row:
                value = cell.value
                if isinstance(value, str) and value.startswith("="):
                    formulas.append(f"{sheet.title}!{cell.coordinate}")
                if isinstance(value, str) and value.startswith(
                    ("#REF!", "#DIV/0!", "#VALUE!", "#N/A", "#NAME?")
                ):
                    errors.append(f"{sheet.title}!{cell.coordinate}={value}")
    assert_equal(formulas, [], "工作簿不应包含公式")
    assert_equal(errors, [], "工作簿存在 Excel 错误")


def audit_merged_platform_cells():
    workbook = load_workbook(WORKBOOK_PATH, read_only=False, data_only=False)
    platform_headers = {
        "平台-热榜渠道": {
            "平台区域",
            "平台Key",
            "平台名称",
        },
        "平台-RSS渠道": {
            "平台区域",
            "平台Key",
            "平台名称",
            "平台订阅类型",
        },
    }
    for sheet_name, expected_headers in platform_headers.items():
        sheet = workbook[sheet_name]
        header_map = {cell.value: cell.column for cell in sheet[1]}
        platform_columns = {
            header_map[header]
            for header in expected_headers
        }
        merged = [
            merged_range
            for merged_range in sheet.merged_cells.ranges
            if merged_range.min_col in platform_columns
        ]
        if not merged:
            raise AssertionError(f"{sheet_name} 未按平台合并单元格")
        for merged_range in merged:
            cell = sheet.cell(merged_range.min_row, merged_range.min_col)
            if cell.alignment.horizontal != "center":
                raise AssertionError(
                    f"{sheet_name} 平台合并单元格未居中: {merged_range}"
                )
        platform_key_column = header_map["平台Key"]
        visible_platform_keys = [
            sheet.cell(row_index, platform_key_column).value
            for row_index in range(2, sheet.max_row + 1)
            if sheet.cell(row_index, platform_key_column).value is not None
        ]
        platform_key_counts = Counter(visible_platform_keys)
        duplicate_platform_keys = sorted(
            platform_key
            for platform_key, count in platform_key_counts.items()
            if count > 1
        )
        assert_equal(
            duplicate_platform_keys,
            [],
            f"{sheet_name} 同一平台被拆成多个可见区块",
        )


def build_platform_region_map(sheets: dict[str, pd.DataFrame]) -> dict[str, str]:
    regions: dict[str, set[str]] = defaultdict(set)
    for sheet_name in PLATFORM_SHEETS:
        frame = sheets[sheet_name]
        for platform_key, region in frame[
            ["平台Key", "平台区域"]
        ].itertuples(index=False, name=None):
            regions[str(platform_key)].add(str(region))
    inconsistent = {
        key: sorted(values)
        for key, values in regions.items()
        if len(values) > 1
    }
    assert_equal(inconsistent, {}, "同一平台跨 Sheet 区域不一致")
    return {key: next(iter(values)) for key, values in regions.items()}


def audit_overview(sheets: dict[str, pd.DataFrame]):
    overview = pd.read_excel(WORKBOOK_PATH, sheet_name="总览", header=None)
    metrics = {
        str(row[0]).strip(): row[1]
        for row in overview.itertuples(index=False, name=None)
        if len(row) >= 2 and pd.notna(row[0]) and pd.notna(row[1])
    }
    hotlist = sheets["平台-热榜渠道"]
    rss = sheets["平台-RSS渠道"]
    projects = sheets["参考项目统计"]
    region_map = build_platform_region_map(sheets)
    expected = {
        "热点平台总数": len(region_map),
        "国内平台数": sum(
            region == "国内平台" for region in region_map.values()
        ),
        "国外平台数": sum(
            region == "国外平台" for region in region_map.values()
        ),
        "热榜平台数": hotlist["平台Key"].nunique(),
        "RSS 平台数": rss["平台Key"].nunique(),
        "平台订阅类型数": rss["平台订阅类型"].nunique(),
        "正式热榜渠道": len(hotlist),
        "公共热榜": int(hotlist["榜单类型"].eq("公共热榜").sum()),
        "公共精选": int(hotlist["榜单类型"].eq("公共精选").sum()),
        "平台-RSS 业务渠道": len(rss),
        "热榜型 RSS": int(rss["是否热榜型RSS"].eq("是").sum()),
        "已折叠 RSS 实例": int(
            pd.to_numeric(rss["折叠实例数"], errors="coerce").fillna(0).sum()
        ),
        "参考项目": len(projects),
    }
    for label, expected_value in expected.items():
        if label not in metrics:
            raise AssertionError(f"总览缺少指标: {label}")
        assert_equal(int(metrics[label]), expected_value, f"总览指标 {label} 不一致")


def audit_required_fields(sheets: dict[str, pd.DataFrame]):
    required_columns = {
        "平台-热榜渠道": [
            "平台区域",
            "平台Key",
            "平台名称",
            "热榜渠道Key",
            "热榜渠道名称",
            "采集模式",
        ],
        "平台-RSS渠道": [
            "平台区域",
            "平台Key",
            "平台名称",
            "平台订阅类型",
            "RSS渠道Key",
            "RSS渠道名称",
            "Feed或Route URL",
            "参数",
        ],
        "参考项目统计": ["项目名称", "项目来源", "项目类型", "解析状态"],
        "口径说明": ["主题", "说明"],
    }
    for sheet_name, columns in required_columns.items():
        frame = sheets[sheet_name]
        for column in columns:
            values = frame[column].fillna("").astype(str).str.strip()
            if values.eq("").any():
                raise AssertionError(f"{sheet_name}.{column} 存在空值")

    forbidden_rss_channel_columns = {
        "RSS发现分类",
        "用户灵感类型归类",
        "建议灵感类型Key",
        "建议灵感类型",
    }
    rss = sheets["平台-RSS渠道"]
    residual = forbidden_rss_channel_columns.intersection(rss.columns)
    assert_equal(residual, set(), "平台-RSS渠道仍把类型字段挂在 RSS 渠道层")
    assert_equal(
        list(rss.columns[:4]),
        [
            "平台区域",
            "平台Key",
            "平台名称",
            "平台订阅类型",
        ],
        "平台-RSS渠道平台字段顺序错误",
    )

    required_topics = {
        "平台",
        "平台区域",
        "热榜渠道",
        "RSS 渠道",
        "平台订阅类型",
        "RSS 去重",
        "模板",
        "生命周期",
        "系统采集策略",
        "RSS 全量证据",
        "GitHub 候选层",
    }
    actual_topics = set(sheets["口径说明"]["主题"].astype(str))
    assert_equal(
        required_topics - actual_topics,
        set(),
        "口径说明缺少关键主题",
    )


def audit_platform_identities_and_regions(sheets: dict[str, pd.DataFrame]):
    key_names: dict[str, set[str]] = defaultdict(set)
    name_keys: dict[str, set[str]] = defaultdict(set)
    region_map = build_platform_region_map(sheets)
    for sheet_name in PLATFORM_SHEETS:
        frame = sheets[sheet_name]
        if frame[["平台区域", "平台Key", "平台名称"]].isna().any().any():
            raise AssertionError(f"{sheet_name} 存在空平台身份")
        invalid_regions = set(frame["平台区域"].astype(str)) - PLATFORM_REGIONS
        assert_equal(invalid_regions, set(), f"{sheet_name} 存在非法平台区域")
        region_sequence = [
            REGION_ORDER[value]
            for value in frame["平台区域"].astype(str)
        ]
        if region_sequence != sorted(region_sequence):
            raise AssertionError(f"{sheet_name} 未按国内平台、国外平台顺序排列")
        for platform_key, platform_name in frame[
            ["平台Key", "平台名称"]
        ].itertuples(index=False, name=None):
            key = str(platform_key).strip()
            name = str(platform_name).strip()
            if is_dirty_platform_name(name):
                raise AssertionError(f"{sheet_name} 存在污染平台名称: {key}={name}")
            key_names[key].add(name)
            name_keys[name.casefold()].add(key)
    assert_equal(
        {
            key: sorted(names)
            for key, names in key_names.items()
            if len(names) > 1
        },
        {},
        "同一平台 Key 对应多个名称",
    )
    assert_equal(
        {
            name: sorted(keys)
            for name, keys in name_keys.items()
            if len(keys) > 1
        },
        {},
        "同一平台名称被拆成多个平台 Key",
    )

    expected_regions = {
        "bilibili": "国内平台",
        "xiaohongshu": "国内平台",
        "linuxdo": "国内平台",
        "ximalaya": "国内平台",
        "xiaoyuzhou": "国内平台",
        "github": "国外平台",
        "gov-immiau": "国外平台",
        "twitter": "国外平台",
        "youtube": "国外平台",
    }
    actual_regions = {
        key: region_map.get(key)
        for key in expected_regions
    }
    assert_equal(actual_regions, expected_regions, "国内外平台样本归类错误")

    rss = sheets["平台-RSS渠道"]
    subscription_types = (
        rss.groupby("平台Key")["平台订阅类型"]
        .nunique()
    )
    if subscription_types.gt(1).any():
        raise AssertionError("同一平台对应多个平台订阅类型")
    rss_by_platform = rss.drop_duplicates("平台Key").set_index("平台Key")
    expected_subscription_types = {
        "bilibili": "社交媒体",
        "xiaohongshu": "社交媒体",
        "linuxdo": "论坛",
        "github": "编程",
        "youtube": "音视频",
        "ximalaya": "音视频",
        "xiaoyuzhou": "音视频",
    }
    actual_subscription_types = {
        key: rss_by_platform.at[key, "平台订阅类型"]
        for key in expected_subscription_types
    }
    assert_equal(
        actual_subscription_types,
        expected_subscription_types,
        "Folo 式平台订阅类型样本归类错误",
    )


def audit_hotlist_relations(sheets: dict[str, pd.DataFrame]):
    hotlist = sheets["平台-热榜渠道"]
    if hotlist[["平台Key", "热榜渠道Key"]].duplicated().any():
        raise AssertionError("平台-热榜渠道存在重复平台渠道组合")
    modes = set(hotlist["采集模式"].dropna().astype(str))
    if not modes <= {"json", "html", "adapter"}:
        raise AssertionError(f"热榜渠道出现非法采集模式: {sorted(modes)}")


def audit_rss_relations(sheets: dict[str, pd.DataFrame]):
    rss = sheets["平台-RSS渠道"]
    if rss["RSS渠道Key"].duplicated().any():
        raise AssertionError("平台-RSS渠道存在重复 RSS渠道Key")
    static_host_suffixes = (
        ".github.io",
        ".netlify.app",
        ".pages.dev",
        ".vercel.app",
    )
    technical_host_platforms = {
        "cloudflare-pages",
        "github-pages",
        "netlify",
        "vercel",
    }
    residual_host_platforms = rss[
        rss["平台Key"].astype(str).isin(technical_host_platforms)
        & rss["Feed或Route URL"].astype(str).str.contains(
            "|".join(re.escape(suffix) for suffix in static_host_suffixes),
            case=False,
            regex=True,
        )
    ][["平台Key", "RSS渠道Key", "Feed或Route URL"]].head(10)
    assert_equal(
        residual_host_platforms.to_dict("records"),
        [],
        "平台-RSS渠道仍把静态托管服务当成内容平台",
    )
    forbidden_instance_patterns = (
        (
            re.compile(r"^https?://api\.xgo\.ing/rss/user/", re.IGNORECASE),
            "template:twitter:user-feed",
        ),
        (
            re.compile(
                r"^https?://(?:wechat2rss\.(?:xlab\.app|bestblogs\.dev)/feed/"
                r"|werss\.bestblogs\.dev/feeds/)",
                re.IGNORECASE,
            ),
            "template:wechat:wechat2rss",
        ),
        (
            re.compile(
                r"^https?://plink\.anyfeeder\.com/weixin/[^/?#]+",
                re.IGNORECASE,
            ),
            "template:wechat:anyfeeder",
        ),
        (
            re.compile(
                r"^https?://(?!api\.)[^./]+\.substack\.com/feed/?"
                r"(?:[?#].*)?$",
                re.IGNORECASE,
            ),
            "template:substack:publication",
        ),
        (
            re.compile(
                r"^https?://[^./]+\.blogspot\.com/"
                r"(?:feeds/posts/default|atom\.xml|rss\.xml)(?:[?#].*)?$",
                re.IGNORECASE,
            ),
            "template:blogger:blog",
        ),
        (
            re.compile(
                r"^https?://[^./]+\.wordpress\.com/(?:feed/?)?"
                r"(?:[?#].*)?$",
                re.IGNORECASE,
            ),
            "template:wordpress:site",
        ),
    )
    residual = [
        (channel_key, route)
        for channel_key, route in rss[
            ["RSS渠道Key", "Feed或Route URL"]
        ].itertuples(index=False, name=None)
        if any(
            pattern.match(str(route)) and channel_key != template_key
            for pattern, template_key in forbidden_instance_patterns
        )
    ]
    assert_equal(residual[:10], [], "平台-RSS渠道仍残留账号实例")

    rsshub_proxy_rows = rss[
        rss["Feed或Route URL"]
        .astype(str)
        .str.match(r"^https?://rsshub(?::\d+)?/", case=False)
    ]
    invalid_rsshub_proxy_rows = rsshub_proxy_rows[
        rsshub_proxy_rows["平台Key"].eq("rsshub")
        & ~rsshub_proxy_rows["Feed或Route URL"]
        .astype(str)
        .str.match(r"^https?://rsshub(?::\d+)?/rsshub(?:/|$)", case=False)
    ]
    assert_equal(
        invalid_rsshub_proxy_rows[
            ["RSS渠道Key", "Feed或Route URL"]
        ].head(10).to_dict("records"),
        [],
        "RSSHub 实例地址仍被误当成内容平台",
    )


def audit_reference_projects(sheets: dict[str, pd.DataFrame]):
    projects = sheets["参考项目统计"]
    assert_equal(len(projects), 42, "参考项目数量不一致")
    if projects["项目名称"].duplicated().any():
        raise AssertionError("参考项目统计存在重复项目")


def main():
    if not WORKBOOK_PATH.exists():
        raise FileNotFoundError(WORKBOOK_PATH)
    sheets = load_sheets()
    audit_excel_cells()
    audit_merged_platform_cells()
    audit_overview(sheets)
    audit_required_fields(sheets)
    audit_platform_identities_and_regions(sheets)
    audit_hotlist_relations(sheets)
    audit_rss_relations(sheets)
    audit_reference_projects(sheets)
    region_map = build_platform_region_map(sheets)
    print(
        {
            "workbook": str(WORKBOOK_PATH),
            "sheets": len(sheets),
            "platforms": len(region_map),
            "domesticPlatforms": sum(
                region == "国内平台" for region in region_map.values()
            ),
            "foreignPlatforms": sum(
                region == "国外平台" for region in region_map.values()
            ),
            "hotlistChannels": len(sheets["平台-热榜渠道"]),
            "rssBusinessChannels": len(sheets["平台-RSS渠道"]),
            "referenceProjects": len(sheets["参考项目统计"]),
            "status": "passed",
        }
    )


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        print(f"AUDIT FAILED: {error}", file=sys.stderr)
        raise
