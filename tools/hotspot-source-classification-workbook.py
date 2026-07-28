#!/usr/bin/env python3
"""Generate the channel-first source classification audit workbook."""

from __future__ import annotations

import argparse
import json
from collections import Counter, defaultdict
from pathlib import Path
from typing import Any

from openpyxl import Workbook
from openpyxl.styles import Alignment, Font, PatternFill
from openpyxl.utils import get_column_letter


ROOT = Path(__file__).resolve().parents[1]
DEFAULT_INPUT = (
    ROOT
    / "docs/product-planning/data/hotspot-reference-coverage/source-classification.json"
)
DEFAULT_OUTPUT = (
    ROOT
    / "docs/product-planning/data/hotspot-reference-coverage/V1.2.1平台主题分类审计.xlsx"
)
DEFAULT_PLATFORM_OUTPUT = (
    ROOT
    / "docs/product-planning/data/hotspot-reference-coverage/platform-topic-classification.json"
)

HEADER_FILL = PatternFill("solid", fgColor="1F4E78")
SUBHEADER_FILL = PatternFill("solid", fgColor="D9EAF7")
PENDING_FILL = PatternFill("solid", fgColor="FFF2CC")
HEADER_FONT = Font(name="Arial", size=10, bold=True, color="FFFFFF")
BODY_FONT = Font(name="Arial", size=10, color="000000")
TITLE_FONT = Font(name="Arial", size=14, bold=True, color="1F1F1F")


def text(value: Any) -> str:
    return str(value or "").strip()


def values(value: Any) -> list[str]:
    if not isinstance(value, list):
        return []
    return [text(item) for item in value if text(item)]


def load_catalog(path: Path) -> dict[str, Any]:
    with path.open("r", encoding="utf-8") as source:
        catalog = json.load(source)
    if catalog.get("schemaVersion") != "hotspot-source-classification-v2":
        raise ValueError(f"Unsupported source classification: {catalog.get('schemaVersion')}")
    return catalog


def category_labels(catalog: dict[str, Any]) -> dict[str, str]:
    return {
        text(item.get("key")): text(item.get("label"))
        for item in catalog.get("categoryDefinitions", [])
    }


def aggregate_platforms(
    catalog: dict[str, Any], labels: dict[str, str]
) -> list[dict[str, Any]]:
    channels_by_platform: dict[str, list[dict[str, Any]]] = defaultdict(list)
    for channel in catalog.get("channels", []):
        key = text(channel.get("canonicalPlatformKey")) or text(
            channel.get("sourcePlatformKey")
        )
        channels_by_platform[key].append(channel)

    platforms: list[dict[str, Any]] = []
    confidence_weight = {"high": 3, "medium": 2, "low": 1}
    for platform_key, channels in sorted(channels_by_platform.items()):
        category_weights: Counter[str] = Counter()
        confidence_counts: Counter[str] = Counter()
        source_platform_keys: set[str] = set()
        evidence_sources: Counter[str] = Counter()
        classified_channel_count = 0
        pending_channel_count = 0
        for channel in channels:
            source_platform_keys.add(text(channel.get("sourcePlatformKey")))
            classification = channel.get("classification") or {}
            confidence = text(classification.get("confidence")) or "low"
            confidence_counts[confidence] += 1
            category_keys = values(classification.get("categoryKeys"))
            effective_keys = [
                key for key in category_keys if key and key != "pending_review"
            ]
            if effective_keys:
                classified_channel_count += 1
            else:
                pending_channel_count += 1
            for category_key in effective_keys:
                category_weights[category_key] += confidence_weight.get(confidence, 1)
            for evidence in classification.get("evidence") or []:
                source = text(evidence.get("source"))
                if source:
                    evidence_sources[source] += 1

        ranked_categories = sorted(
            category_weights.items(), key=lambda item: (-item[1], item[0])
        )
        category_keys = [item[0] for item in ranked_categories[:8]]
        if not category_keys:
            category_keys = ["pending_review"]
        primary_key = category_keys[0]
        platform_name = next(
            (
                text(channel.get("canonicalPlatformName"))
                for channel in channels
                if text(channel.get("canonicalPlatformName"))
            ),
            platform_key,
        )
        platform_confidence = (
            "low"
            if primary_key == "pending_review"
            else "high"
            if confidence_counts["high"] > 0
            else "medium"
        )
        platforms.append(
            {
                "platformKey": platform_key,
                "platformName": platform_name,
                "primaryCategoryKey": primary_key,
                "primaryCategoryName": labels.get(primary_key, "待核验"),
                "categoryKeys": category_keys,
                "categoryNames": [labels.get(key, "待核验") for key in category_keys],
                "confidence": platform_confidence,
                "reviewRequired": primary_key == "pending_review",
                "channelCount": len(channels),
                "classifiedChannelCount": classified_channel_count,
                "pendingChannelCount": pending_channel_count,
                "sourcePlatformKeys": sorted(key for key in source_platform_keys if key),
                "categoryWeights": dict(ranked_categories),
                "evidenceSourceCounts": dict(
                    sorted(evidence_sources.items(), key=lambda item: (-item[1], item[0]))
                ),
                "channelIds": [channel.get("channelId") for channel in channels],
            }
        )
    return platforms


def write_compact_platform_catalog(
    path: Path,
    source_catalog: dict[str, Any],
    platforms: list[dict[str, Any]],
    labels: dict[str, str],
) -> None:
    distribution = {}
    for category_key, label in labels.items():
        distribution[category_key] = {
            "label": label,
            "platformCount": sum(
                category_key in platform["categoryKeys"] for platform in platforms
            ),
            "primaryPlatformCount": sum(
                platform["primaryCategoryKey"] == category_key
                for platform in platforms
            ),
        }
    output = {
        "schemaVersion": "hotspot-platform-topic-classification-v3",
        "classifierVersion": source_catalog.get("classifierVersion"),
        "generatedAt": source_catalog.get("generatedAt"),
        "sourceSchemaVersion": source_catalog.get("schemaVersion"),
        "platformCount": len(platforms),
        "reviewRequiredCount": sum(platform["reviewRequired"] for platform in platforms),
        "topicDefinitions": [
            {"key": key, "label": label} for key, label in labels.items()
        ],
        "distribution": distribution,
        "methodology": source_catalog.get("methodology"),
        "platforms": platforms,
    }
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(
        json.dumps(output, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )


def style_sheet(sheet, widths: dict[int, float]) -> None:
    sheet.freeze_panes = "A2"
    sheet.auto_filter.ref = sheet.dimensions
    for cell in sheet[1]:
        cell.fill = HEADER_FILL
        cell.font = HEADER_FONT
        cell.alignment = Alignment(horizontal="center", vertical="center")
    for row in sheet.iter_rows(min_row=2):
        for cell in row:
            cell.font = BODY_FONT
            cell.alignment = Alignment(vertical="top", wrap_text=True)
    for column_index, width in widths.items():
        sheet.column_dimensions[get_column_letter(column_index)].width = width
    sheet.sheet_view.showGridLines = False


def evidence_summary(channel: dict[str, Any]) -> tuple[str, str, str, str]:
    classification = channel.get("classification") or {}
    evidence = classification.get("evidence") or []
    sources = sorted(
        {text(item.get("source")) for item in evidence if text(item.get("source"))}
    )
    reasons = []
    matched = []
    urls = []
    for item in evidence:
        if text(item.get("reason")):
            reasons.append(text(item.get("reason")))
        matched.extend(values(item.get("matchedText")))
        if text(item.get("url")):
            urls.append(text(item.get("url")))
    return (
        "、".join(sources),
        "；".join(dict.fromkeys(reasons)),
        "、".join(dict.fromkeys(matched)),
        "；".join(dict.fromkeys(urls)),
    )


def write_workbook(
    path: Path,
    catalog: dict[str, Any],
    platforms: list[dict[str, Any]],
    labels: dict[str, str],
) -> None:
    workbook = Workbook()
    overview = workbook.active
    overview.title = "分类说明"
    overview["A1"] = "V1.2.1 平台与渠道主题分类审计"
    overview["A1"].font = TITLE_FONT
    overview.merge_cells("A1:D1")
    overview.append(["指标", "结果", "口径", "备注"])
    summary_rows = [
        ("分类器版本", catalog.get("classifierVersion"), "渠道证据优先", ""),
        ("渠道总数", catalog.get("channelCount"), "生产保留渠道", ""),
        ("平台总数", len(platforms), "按渠道规范化平台去重", ""),
        (
            "渠道待核验",
            catalog.get("reviewRequiredChannelCount"),
            "无足够官方页、Feed、目录或搜索证据",
            "不按名称强行猜测",
        ),
        (
            "平台待核验",
            sum(platform["reviewRequired"] for platform in platforms),
            "所属渠道全部待核验",
            "",
        ),
        (
            "分类原则",
            "渠道先分类，平台后聚合",
            "漫画、动漫、游戏分开",
            "官方平台页不得污染拆分后的子产品",
        ),
    ]
    for row in summary_rows:
        overview.append(row)
    overview["A2"].fill = HEADER_FILL
    for cell in overview[2]:
        cell.fill = HEADER_FILL
        cell.font = HEADER_FONT
    for row in overview.iter_rows(min_row=3):
        for cell in row:
            cell.font = BODY_FONT
            cell.alignment = Alignment(vertical="top", wrap_text=True)
    overview.column_dimensions["A"].width = 20
    overview.column_dimensions["B"].width = 35
    overview.column_dimensions["C"].width = 48
    overview.column_dimensions["D"].width = 48
    overview.sheet_view.showGridLines = False

    platform_sheet = workbook.create_sheet("平台分类")
    platform_sheet.append(
        [
            "平台Key",
            "平台名称",
            "主分类",
            "全部分类",
            "置信度",
            "渠道数",
            "已分类渠道数",
            "待核验渠道数",
            "来源平台Key",
            "分类权重",
            "证据来源统计",
        ]
    )
    for platform in platforms:
        platform_sheet.append(
            [
                platform["platformKey"],
                platform["platformName"],
                platform["primaryCategoryName"],
                "、".join(platform["categoryNames"]),
                platform["confidence"],
                platform["channelCount"],
                platform["classifiedChannelCount"],
                platform["pendingChannelCount"],
                "、".join(platform["sourcePlatformKeys"]),
                json.dumps(platform["categoryWeights"], ensure_ascii=False),
                json.dumps(platform["evidenceSourceCounts"], ensure_ascii=False),
            ]
        )
        if platform["reviewRequired"]:
            for cell in platform_sheet[platform_sheet.max_row]:
                cell.fill = PENDING_FILL
    style_sheet(
        platform_sheet,
        {1: 28, 2: 28, 3: 18, 4: 38, 5: 12, 6: 10, 7: 14, 8: 14, 9: 35, 10: 45, 11: 45},
    )

    source_platforms = {
        text(platform.get("platformKey")): platform
        for platform in catalog.get("platforms", [])
    }
    channel_sheet = workbook.create_sheet("渠道分类")
    channel_sheet.append(
        [
            "渠道ID",
            "原平台Key",
            "原平台名称",
            "规范平台Key",
            "规范平台名称",
            "渠道名称",
            "来源类型",
            "来源URL",
            "主分类",
            "全部分类",
            "置信度",
            "证据来源",
            "证据理由",
            "命中证据",
            "证据URL",
            "联网查询",
            "搜索结果数",
            "官方页面数",
        ]
    )
    pending_rows = []
    for channel in catalog.get("channels", []):
        classification = channel.get("classification") or {}
        source_key = text(channel.get("sourcePlatformKey"))
        platform_evidence = (source_platforms.get(source_key) or {}).get("evidence") or {}
        sources, reasons, matched, evidence_urls = evidence_summary(channel)
        category_names = values(classification.get("categoryNames"))
        row = [
            channel.get("channelId"),
            source_key,
            text(channel.get("sourcePlatformName")),
            text(channel.get("canonicalPlatformKey")),
            text(channel.get("canonicalPlatformName")),
            text(channel.get("channelName")),
            text(channel.get("sourceKind")),
            text(channel.get("sourceUrl")),
            text(classification.get("categoryName")),
            "、".join(category_names),
            text(classification.get("confidence")),
            sources,
            reasons,
            matched,
            evidence_urls,
            text(platform_evidence.get("query")),
            len(platform_evidence.get("searchResults") or []),
            len(platform_evidence.get("officialPages") or []),
        ]
        channel_sheet.append(row)
        if text(classification.get("categoryKey")) == "pending_review":
            pending_rows.append(row)
            for cell in channel_sheet[channel_sheet.max_row]:
                cell.fill = PENDING_FILL
    style_sheet(
        channel_sheet,
        {
            1: 20,
            2: 28,
            3: 28,
            4: 28,
            5: 28,
            6: 36,
            7: 12,
            8: 55,
            9: 18,
            10: 32,
            11: 12,
            12: 26,
            13: 45,
            14: 55,
            15: 55,
            16: 45,
            17: 12,
            18: 12,
        },
    )

    pending_sheet = workbook.create_sheet("待核验渠道")
    pending_sheet.append([cell.value for cell in channel_sheet[1]])
    for row in pending_rows:
        pending_sheet.append(row)
        for cell in pending_sheet[pending_sheet.max_row]:
            cell.fill = PENDING_FILL
    style_sheet(
        pending_sheet,
        {
            1: 20,
            2: 28,
            3: 28,
            4: 28,
            5: 28,
            6: 36,
            7: 12,
            8: 55,
            9: 18,
            10: 32,
            11: 12,
            12: 26,
            13: 45,
            14: 55,
            15: 55,
            16: 45,
            17: 12,
            18: 12,
        },
    )

    dictionary_sheet = workbook.create_sheet("分类字典")
    dictionary_sheet.append(["分类Key", "中文名称", "作用域", "说明"])
    for category_key, label in labels.items():
        dictionary_sheet.append(
            [
                category_key,
                label,
                "source",
                "平台和渠道的主要内容场景；与热点内容行业 content 作用域分开维护。",
            ]
        )
    style_sheet(dictionary_sheet, {1: 24, 2: 24, 3: 14, 4: 72})

    path.parent.mkdir(parents=True, exist_ok=True)
    workbook.save(path)


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--input", type=Path, default=DEFAULT_INPUT)
    parser.add_argument("--output", type=Path, default=DEFAULT_OUTPUT)
    parser.add_argument("--platform-output", type=Path, default=DEFAULT_PLATFORM_OUTPUT)
    args = parser.parse_args()

    catalog = load_catalog(args.input)
    labels = category_labels(catalog)
    platforms = aggregate_platforms(catalog, labels)
    write_compact_platform_catalog(
        args.platform_output, catalog, platforms, labels
    )
    write_workbook(args.output, catalog, platforms, labels)
    print(
        json.dumps(
            {
                "input": str(args.input),
                "output": str(args.output),
                "platformOutput": str(args.platform_output),
                "platformCount": len(platforms),
                "channelCount": catalog.get("channelCount"),
                "pendingChannelCount": catalog.get("reviewRequiredChannelCount"),
                "pendingPlatformCount": sum(
                    platform["reviewRequired"] for platform in platforms
                ),
            },
            ensure_ascii=False,
            indent=2,
        )
    )


if __name__ == "__main__":
    main()
