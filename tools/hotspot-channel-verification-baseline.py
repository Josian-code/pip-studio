#!/usr/bin/env python3
"""Build the reproducible hotspot channel verification baseline from the workbook."""

from __future__ import annotations

import argparse
import csv
import hashlib
import json
import re
import sys
from collections import Counter
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Any
from urllib.parse import urlsplit

from openpyxl import load_workbook


ROOT = Path(__file__).resolve().parents[1]
DEFAULT_WORKBOOK = (
    ROOT
    / "docs/product-planning/data/hotspot-reference-coverage"
    / "V1.2.1平台热榜与RSS渠道梳理.xlsx"
)
DEFAULT_OUTPUT_ROOT = (
    ROOT
    / "docs/product-planning/data/hotspot-reference-coverage/verification"
)
RELEASE_ACCEPTANCE_SCHEMA_VERSION = "hotspot-release-acceptance-v1"
MAX_LOCAL_ACCEPTANCE_DURATION_SECONDS = 30 * 60
MINIMUM_ACTIVE_CHANNEL_COUNT = 5000
HEADROOM_ACTIVE_CHANNEL_COUNT = 8000
FINAL_STATUSES = {
    "PASS",
    "PASS_WITH_FALLBACK",
    "REQUIRES_CONFIGURATION",
    "REQUIRES_AUTH",
    "NETWORK_RESTRICTED",
    "ANTI_BOT_RESTRICTED",
    "UPSTREAM_EMPTY",
    "UPSTREAM_UNAVAILABLE",
    "REFERENCE_OBSOLETE",
    "COMPLIANCE_BLOCKED",
    "UNSUPPORTED",
    "COLLECTOR_DEFECT",
}
LIMITATION_STATUSES = FINAL_STATUSES - {
    "PASS",
    "PASS_WITH_FALLBACK",
    "COLLECTOR_DEFECT",
    "UNSUPPORTED",
}
TEMPLATE_TYPES = {"参数模板", "Bridge模板", "Feed目录"}
NAMED_PLACEHOLDER_PATTERN = re.compile(
    r":([A-Za-z][A-Za-z0-9_-]*)(?:\{[^}]*\})?\??"
)
INTERPOLATED_PLACEHOLDER_PATTERN = re.compile(
    r":\$\{(?:parameter\.)?([A-Za-z][A-Za-z0-9_.-]*)\}(\?)?",
    re.IGNORECASE,
)
PARAMETER_SPLIT_PATTERN = re.compile(r"[,，、/|;\s]+")


@dataclass(frozen=True)
class WorkbookRow:
    sheet: str
    row_number: int
    values: dict[str, Any]


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser()
    parser.add_argument("--workbook", type=Path, default=DEFAULT_WORKBOOK)
    parser.add_argument("--output-root", type=Path, default=DEFAULT_OUTPUT_ROOT)
    parser.add_argument(
        "--live-results",
        type=Path,
        help="Live Probe JSONL; defaults to the workbook-hash output directory",
    )
    parser.add_argument(
        "--release-acceptance",
        type=Path,
        help="Release acceptance JSON; defaults to the workbook-hash output directory",
    )
    parser.add_argument("--check", action="store_true")
    return parser.parse_args()


def text(value: Any) -> str:
    if value is None:
        return ""
    return str(value).strip()


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for chunk in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def json_line(value: Any) -> str:
    return json.dumps(value, ensure_ascii=False, separators=(",", ":"))


def rows_from_sheet(
    workbook_path: Path,
    sheet_name: str,
    carry_headers: set[str],
) -> list[WorkbookRow]:
    workbook = load_workbook(workbook_path, read_only=True, data_only=True)
    sheet = workbook[sheet_name]
    rows = sheet.iter_rows(values_only=True)
    headers = [text(value) for value in next(rows)]
    carry: dict[str, str] = {}
    result: list[WorkbookRow] = []
    for row_number, raw_values in enumerate(rows, start=2):
        values = {
            header: raw_values[index] if index < len(raw_values) else None
            for index, header in enumerate(headers)
        }
        for header in carry_headers:
            current = text(values.get(header))
            if current:
                carry[header] = current
            elif header in carry:
                values[header] = carry[header]
        if any(text(value) for value in values.values()):
            result.append(WorkbookRow(sheet_name, row_number, values))
    workbook.close()
    return result


def split_sources(raw_value: Any) -> list[str]:
    return [
        part.strip()
        for part in re.split(r"\s*\|\s*", text(raw_value))
        if part.strip()
    ]


def direct_http_url(raw_value: Any) -> str:
    for candidate in split_sources(raw_value):
        if not candidate.lower().startswith(("http://", "https://")):
            continue
        if named_placeholders(candidate) or "*" in candidate:
            continue
        try:
            parsed = urlsplit(candidate)
        except ValueError:
            continue
        if parsed.scheme in {"http", "https"} and parsed.hostname:
            return candidate
    return ""


def normalize_parameter_name(raw_value: Any) -> str:
    value = text(raw_value).strip("[]`").lstrip(":").rstrip("?")
    if value.casefold().startswith("parameter."):
        value = value.split(".", 1)[1]
    return value


def parameters(raw_value: Any) -> list[str]:
    raw = text(raw_value)
    if not raw or raw in {"无", "none", "None", "N/A", "-"}:
        return []
    return sorted(
        {
            normalize_parameter_name(item)
            for item in PARAMETER_SPLIT_PATTERN.split(raw)
            if normalize_parameter_name(item)
        },
        key=str.casefold,
    )


def normalized_template_route(raw_value: Any) -> str:
    candidates = split_sources(raw_value)
    if not candidates:
        return ""
    return candidates[0].replace("`", "").strip()


def named_placeholders(raw_value: Any) -> list[str]:
    route = normalized_template_route(raw_value)
    interpolated = {
        normalize_parameter_name(match.group(1))
        for match in INTERPOLATED_PLACEHOLDER_PATTERN.finditer(route)
    }
    route_without_interpolation = INTERPOLATED_PLACEHOLDER_PATTERN.sub("", route)
    colon_named = {
        normalize_parameter_name(match.group(1))
        for match in NAMED_PLACEHOLDER_PATTERN.finditer(route_without_interpolation)
    }
    return sorted(interpolated | colon_named, key=str.casefold)


def route_parameter_requirement(raw_value: Any) -> tuple[list[str], list[str]]:
    route = normalized_template_route(raw_value)
    required: set[str] = set()
    optional: set[str] = set()
    for match in INTERPOLATED_PLACEHOLDER_PATTERN.finditer(route):
        parameter = normalize_parameter_name(match.group(1))
        (optional if match.group(2) else required).add(parameter)
    route_without_interpolation = INTERPOLATED_PLACEHOLDER_PATTERN.sub("", route)
    for match in NAMED_PLACEHOLDER_PATTERN.finditer(route_without_interpolation):
        parameter = normalize_parameter_name(match.group(1))
        token = match.group(0)
        (optional if token.endswith("?") else required).add(parameter)
    optional.difference_update(required)
    return (
        sorted(required, key=str.casefold),
        sorted(optional, key=str.casefold),
    )


def template_compile(directory_type: str, raw_route: Any, raw_parameters: Any) -> dict[str, Any]:
    route = normalized_template_route(raw_route)
    declared = parameters(raw_parameters)
    placeholders = named_placeholders(route)
    required_parameters, optional_parameters = route_parameter_requirement(route)
    declared_casefold = {item.casefold() for item in declared}
    missing_declarations = sorted(
        {
            placeholder
            for placeholder in placeholders
            if placeholder.casefold() not in declared_casefold
        },
        key=str.casefold,
    )
    errors: list[str] = []
    warnings: list[str] = []
    if not route:
        errors.append("template_route_empty")
    if missing_declarations:
        errors.append("placeholder_declaration_missing")
    wildcard_count = route.count("*")
    if directory_type == "参数模板" and declared and not placeholders:
        if wildcard_count:
            warnings.append("parameters_bound_by_wildcard")
        else:
            warnings.append("declared_parameters_document_runtime_choices")
    if directory_type == "Bridge模板":
        bridge_name = route
        if not bridge_name or bridge_name.lower().startswith(("http://", "https://")):
            errors.append("bridge_name_missing")
    return {
        "compiled": not errors,
        "route": route,
        "declaredParameters": declared,
        "placeholders": placeholders,
        "requiredParameters": required_parameters,
        "optionalParameters": optional_parameters,
        "wildcardCount": wildcard_count,
        "missingDeclarations": missing_declarations,
        "warnings": warnings,
        "errors": errors,
    }


def static_status(
    channel_kind: str,
    directory_type: str,
    expected_mode: str,
    raw_route: Any,
    raw_parameters: Any,
) -> tuple[str, str, list[str], dict[str, Any] | None]:
    mode = text(expected_mode).lower()
    route = normalized_template_route(raw_route)
    source_url = direct_http_url(raw_route)
    if channel_kind == "rss" and directory_type in TEMPLATE_TYPES:
        compilation = template_compile(directory_type, raw_route, raw_parameters)
        if not compilation["compiled"]:
            return (
                "COLLECTOR_DEFECT",
                "catalog_template_compile_failed",
                ["template_compile_failed"],
                compilation,
            )
        return (
            "REQUIRES_CONFIGURATION",
            {
                "参数模板": "template_instance_parameters_required",
                "Bridge模板": "bridge_service_or_parameters_required",
                "Feed目录": "feed_discovery_instance_required",
            }[directory_type],
            ["template_compiled"],
            compilation,
        )
    if channel_kind == "rss":
        if source_url:
            return (
                "NOT_TESTED",
                "live_probe_required",
                [],
                None,
            )
        return (
            "REQUIRES_CONFIGURATION",
            (
                "feed_provider_instance_required"
                if route
                else "feed_source_configuration_required"
            ),
            [
                "provider_instance_required"
                if route
                else "source_configuration_missing"
            ],
            None,
        )
    if channel_kind == "hotlist":
        if mode not in {"rss", "json", "html", "adapter"}:
            return (
                "COLLECTOR_DEFECT",
                "unsupported_collect_mode",
                ["collect_mode_invalid"],
                None,
            )
        if mode == "rss" and source_url:
            return (
                "NOT_TESTED",
                "live_probe_required",
                [],
                None,
            )
        reason_by_mode = {
            "rss": "feed_provider_instance_required",
            "json": "json_runtime_configuration_required",
            "html": "html_runtime_configuration_required",
            "adapter": "adapter_runtime_configuration_required",
        }
        return (
            "REQUIRES_CONFIGURATION",
            reason_by_mode[mode],
            ["runtime_configuration_required"],
            None,
        )
    return (
        "COLLECTOR_DEFECT",
        "unsupported_channel_kind",
        ["channel_kind_invalid"],
        None,
    )


def hotlist_record(
    row: WorkbookRow,
    workbook_hash: str,
    generated_at: str,
) -> dict[str, Any]:
    values = row.values
    platform_key = text(values.get("平台Key"))
    channel_key = text(values.get("热榜渠道Key"))
    raw_source = text(values.get("原始Route或URL"))
    expected_mode = text(values.get("采集模式"))
    status, reason, labels, compilation = static_status(
        "hotlist",
        "ranking_feed",
        expected_mode,
        raw_source,
        "",
    )
    return {
        "inventoryKey": f"HOTLIST:{platform_key}:{channel_key}",
        "workbookHash": workbook_hash,
        "sheet": row.sheet,
        "rowNumber": row.row_number,
        "platformRegion": text(values.get("平台区域")),
        "platformKey": platform_key,
        "platformName": text(values.get("平台名称")),
        "channelKey": channel_key,
        "channelName": text(values.get("热榜渠道名称")),
        "channelKind": "hotlist",
        "directoryType": "ranking_feed",
        "expectedMode": expected_mode,
        "actualMode": "",
        "sourceUrl": direct_http_url(raw_source),
        "sourceCandidates": split_sources(raw_source),
        "sourceStatus": text(values.get("当前覆盖状态")),
        "lifecycle": text(values.get("生命周期")),
        "rankingRss": text(values.get("是否热榜型RSS")),
        "referenceProjects": split_sources(values.get("来源项目")),
        "suggestedAction": text(values.get("建议动作")),
        "templateCompilation": compilation,
        "validationEnvironment": "catalog-static-v1",
        "status": status,
        "reasonCode": reason,
        "diagnosticLabels": labels,
        "generatedAt": generated_at,
    }


def rss_record(
    row: WorkbookRow,
    workbook_hash: str,
    generated_at: str,
) -> dict[str, Any]:
    values = row.values
    platform_key = text(values.get("平台Key"))
    channel_key = text(values.get("RSS渠道Key"))
    directory_type = text(values.get("目录类型"))
    raw_source = text(values.get("Feed或Route URL"))
    status, reason, labels, compilation = static_status(
        "rss",
        directory_type,
        "rss",
        raw_source,
        values.get("参数"),
    )
    return {
        "inventoryKey": f"RSS:{platform_key}:{channel_key}",
        "workbookHash": workbook_hash,
        "sheet": row.sheet,
        "rowNumber": row.row_number,
        "platformRegion": text(values.get("平台区域")),
        "platformKey": platform_key,
        "platformName": text(values.get("平台名称")),
        "subscriptionType": text(values.get("平台订阅类型")),
        "channelKey": channel_key,
        "channelName": text(values.get("RSS渠道名称")),
        "channelKind": "rss",
        "directoryType": directory_type,
        "expectedMode": "rss",
        "actualMode": "",
        "sourceUrl": direct_http_url(raw_source),
        "sourceCandidates": split_sources(raw_source),
        "parameters": parameters(values.get("参数")),
        "foldedInstanceCount": int(values.get("折叠实例数") or 0),
        "instanceExample": text(values.get("实例示例")),
        "dataLevel": text(values.get("数据层级")),
        "sourceStatus": text(values.get("当前RSS目录状态")),
        "sourceValidationStatus": text(values.get("验证状态")),
        "lifecycle": text(values.get("生命周期")),
        "rankingRss": text(values.get("是否热榜型RSS")),
        "referenceProjects": split_sources(values.get("来源项目")),
        "suggestedAction": text(values.get("建议动作")),
        "templateCompilation": compilation,
        "validationEnvironment": "catalog-static-v1",
        "status": status,
        "reasonCode": reason,
        "diagnosticLabels": labels,
        "generatedAt": generated_at,
    }


def build_records(workbook_path: Path, workbook_hash: str, generated_at: str) -> list[dict[str, Any]]:
    hotlist_rows = rows_from_sheet(
        workbook_path,
        "平台-热榜渠道",
        {"平台区域", "平台Key", "平台名称"},
    )
    rss_rows = rows_from_sheet(
        workbook_path,
        "平台-RSS渠道",
        {"平台区域", "平台Key", "平台名称", "平台订阅类型"},
    )
    records = [
        *(hotlist_record(row, workbook_hash, generated_at) for row in hotlist_rows),
        *(rss_record(row, workbook_hash, generated_at) for row in rss_rows),
    ]
    if any(
        not record["platformKey"] or not record["channelKey"]
        for record in records
    ):
        raise ValueError("inventory key contains an empty platform or channel key")
    keys = [record["inventoryKey"] for record in records]
    duplicates = [key for key, count in Counter(keys).items() if count > 1]
    if duplicates:
        raise ValueError(f"duplicate inventory keys: {duplicates[:10]}")
    return records


def merge_live_results(
    records: list[dict[str, Any]],
    workbook_hash: str,
    live_results_path: Path | None,
) -> list[dict[str, Any]]:
    if live_results_path is None or not live_results_path.exists():
        return records
    records_by_key = {record["inventoryKey"]: record for record in records}
    latest_results: dict[str, dict[str, Any]] = {}
    with live_results_path.open(encoding="utf-8") as source:
        for line_number, raw_line in enumerate(source, start=1):
            line = raw_line.strip()
            if not line:
                continue
            try:
                result = json.loads(line)
            except json.JSONDecodeError as error:
                raise ValueError(
                    f"invalid Live Probe JSONL at line {line_number}"
                ) from error
            if result.get("workbookHash") != workbook_hash:
                raise ValueError(
                    f"Live Probe workbook hash mismatch at line {line_number}"
                )
            inventory_key = text(result.get("inventoryKey"))
            if inventory_key not in records_by_key:
                raise ValueError(
                    f"unknown Live Probe inventory key at line {line_number}: "
                    f"{inventory_key}"
                )
            status = text(result.get("status"))
            if status not in FINAL_STATUSES:
                raise ValueError(
                    f"invalid Live Probe status at line {line_number}: {status}"
                )
            latest_results[inventory_key] = result

    for inventory_key, result in latest_results.items():
        record = records_by_key[inventory_key]
        record["actualMode"] = text(result.get("actualMode"))
        record["validationEnvironment"] = text(
            result.get("validationEnvironment")
        ) or "production-fetch-runtime-v1"
        record["status"] = text(result.get("status"))
        record["reasonCode"] = text(result.get("reasonCode"))
        record["validatedAt"] = text(result.get("completedAt"))
        record["diagnosticLabels"] = sorted(
            set(record["diagnosticLabels"]) | {"live_probe_evidence"}
        )
        record["runtimeEvidence"] = {
            "schemaVersion": text(result.get("schemaVersion")),
            "channelId": max(0, int(result.get("channelId") or 0)),
            "platformKey": text(result.get("platformKey")),
            "channelKey": text(result.get("channelKey")),
            "collectConfigHash": text(result.get("collectConfigHash")),
            "adapterCode": text(result.get("adapterCode")),
            "fieldCoverageJson": text(result.get("fieldCoverageJson")) or "{}",
            "adapterVersion": text(result.get("adapterVersion")),
            "configVersion": text(result.get("configVersion")),
            "statusCode": max(0, int(result.get("statusCode") or 0)),
            "itemCount": max(0, int(result.get("itemCount") or 0)),
            "latencyMillis": max(0, int(result.get("latencyMillis") or 0)),
            "errorCode": text(result.get("errorCode")),
            "message": text(result.get("message")),
            "registrableDomain": text(result.get("registrableDomain")),
            "startedAt": text(result.get("startedAt")),
            "completedAt": text(result.get("completedAt")),
        }
    return records


def load_release_acceptance(
    acceptance_path: Path,
    workbook_hash: str,
) -> dict[str, Any]:
    if not acceptance_path.exists():
        return {
            "schemaVersion": RELEASE_ACCEPTANCE_SCHEMA_VERSION,
            "manifestPresent": False,
            "workbookHashMatched": False,
            "acceptedAt": "",
            "testWindowWithinLimit": False,
            "capacityAcceptancePassed": False,
            "feedParserAcceptancePassed": False,
            "multiInstanceAcceptancePassed": False,
            "webSubProtocolAcceptancePassed": False,
            "webSubEnabledByDefault": False,
            "webSubDeploymentValidated": False,
            "webSubReleaseCompatible": False,
        }

    try:
        manifest = json.loads(acceptance_path.read_text(encoding="utf-8"))
    except json.JSONDecodeError as error:
        raise ValueError("invalid release acceptance JSON") from error

    if manifest.get("schemaVersion") != RELEASE_ACCEPTANCE_SCHEMA_VERSION:
        raise ValueError("unsupported release acceptance schema version")
    if text(manifest.get("workbookSha256")) != workbook_hash:
        raise ValueError("release acceptance workbook hash mismatch")

    test_window = manifest.get("testWindow") or {}
    total_duration_seconds = max(
        0,
        int(test_window.get("totalDurationSeconds") or 0),
    )
    maximum_duration_seconds = max(
        0,
        int(test_window.get("maximumDurationSeconds") or 0),
    )
    test_window_within_limit = (
        bool(test_window.get("passed"))
        and 0 < maximum_duration_seconds <= MAX_LOCAL_ACCEPTANCE_DURATION_SECONDS
        and 0 < total_duration_seconds <= maximum_duration_seconds
    )

    capacity = manifest.get("capacity") or {}
    minimum_active_channel_count = max(
        0,
        int(capacity.get("minimumActiveChannelCount") or 0),
    )
    headroom_active_channel_count = max(
        0,
        int(capacity.get("headroomActiveChannelCount") or 0),
    )
    first_activation_channel_count = max(
        0,
        int(capacity.get("firstActivationChannelCount") or 0),
    )
    capacity_acceptance_passed = (
        bool(capacity.get("passed"))
        and minimum_active_channel_count >= MINIMUM_ACTIVE_CHANNEL_COUNT
        and headroom_active_channel_count >= HEADROOM_ACTIVE_CHANNEL_COUNT
        and first_activation_channel_count >= MINIMUM_ACTIVE_CHANNEL_COUNT
        and test_window_within_limit
    )

    feed_parser = manifest.get("feedParser") or {}
    feed_parser_acceptance_passed = (
        bool(feed_parser.get("passed"))
        and bool(feed_parser.get("realFeedValidated"))
        and bool(feed_parser.get("promotionValidated"))
        and bool(feed_parser.get("rollbackValidated"))
    )

    multi_instance = manifest.get("multiInstance") or {}
    multi_instance_acceptance_passed = (
        bool(multi_instance.get("passed"))
        and int(multi_instance.get("normalInstanceCount") or 0) >= 2
        and bool(multi_instance.get("failureRecoveryValidated"))
        and bool(multi_instance.get("fencingValidated"))
        and bool(multi_instance.get("idempotencyValidated"))
    )

    websub = manifest.get("webSub") or {}
    websub_enabled_by_default = bool(websub.get("enabledByDefault"))
    websub_deployment_validated = bool(websub.get("deploymentValidated"))
    websub_protocol_acceptance_passed = (
        bool(websub.get("localProtocolTestsPassed"))
        and bool(websub.get("pollingFallbackValidated"))
    )
    websub_release_compatible = (
        websub_protocol_acceptance_passed
        and (not websub_enabled_by_default or websub_deployment_validated)
    )

    return {
        "schemaVersion": RELEASE_ACCEPTANCE_SCHEMA_VERSION,
        "manifestPresent": True,
        "workbookHashMatched": True,
        "acceptedAt": text(manifest.get("acceptedAt")),
        "testWindowWithinLimit": test_window_within_limit,
        "testWindow": {
            "totalDurationSeconds": total_duration_seconds,
            "maximumDurationSeconds": maximum_duration_seconds,
        },
        "capacityAcceptancePassed": capacity_acceptance_passed,
        "feedParserAcceptancePassed": feed_parser_acceptance_passed,
        "multiInstanceAcceptancePassed": multi_instance_acceptance_passed,
        "webSubProtocolAcceptancePassed": websub_protocol_acceptance_passed,
        "webSubEnabledByDefault": websub_enabled_by_default,
        "webSubDeploymentValidated": websub_deployment_validated,
        "webSubReleaseCompatible": websub_release_compatible,
        "evidence": manifest.get("evidence") or [],
    }


def build_summary(
    workbook_path: Path,
    workbook_hash: str,
    generated_at: str,
    records: list[dict[str, Any]],
    release_acceptance: dict[str, Any] | None = None,
) -> dict[str, Any]:
    acceptance = release_acceptance or {
        "manifestPresent": False,
        "testWindowWithinLimit": False,
        "capacityAcceptancePassed": False,
        "feedParserAcceptancePassed": False,
        "multiInstanceAcceptancePassed": False,
        "webSubProtocolAcceptancePassed": False,
        "webSubEnabledByDefault": False,
        "webSubDeploymentValidated": False,
        "webSubReleaseCompatible": False,
    }
    status_counts = Counter(record["status"] for record in records)
    hotlist = [record for record in records if record["channelKind"] == "hotlist"]
    rss = [record for record in records if record["channelKind"] == "rss"]
    platform_keys = {record["platformKey"] for record in records}
    active_or_covered_not_tested = sum(
        record["status"] == "NOT_TESTED"
        and (
            record["lifecycle"] == "active"
            or record["sourceStatus"] in {"已覆盖", "已接入", "已进入目录"}
            or record.get("sourceValidationStatus") == "已接入"
        )
        for record in records
    )
    active_configuration_gaps = sum(
        record["status"] == "REQUIRES_CONFIGURATION"
        and record["lifecycle"] == "active"
        for record in records
    )
    collector_defect_count = status_counts["COLLECTOR_DEFECT"] + status_counts["UNSUPPORTED"]
    runtime_evidence_count = sum(
        record["validationEnvironment"] != "catalog-static-v1"
        for record in records
    )
    executable_records = [
        record
        for record in records
        if record["expectedMode"].lower() == "rss"
        and bool(record["sourceUrl"])
        and record["directoryType"] not in TEMPLATE_TYPES
    ]
    executable_without_runtime_evidence = sum(
        record["validationEnvironment"] == "catalog-static-v1"
        for record in executable_records
    )
    capacity_acceptance_passed = bool(
        acceptance.get("capacityAcceptancePassed")
    )
    feed_parser_acceptance_passed = bool(
        acceptance.get("feedParserAcceptancePassed")
    )
    multi_instance_acceptance_passed = bool(
        acceptance.get("multiInstanceAcceptancePassed")
    )
    websub_release_compatible = bool(
        acceptance.get("webSubReleaseCompatible")
    )
    release_ready = (
        status_counts["NOT_TESTED"] == 0
        and collector_defect_count == 0
        and active_or_covered_not_tested == 0
        and active_configuration_gaps == 0
        and executable_without_runtime_evidence == 0
        and capacity_acceptance_passed
        and feed_parser_acceptance_passed
        and multi_instance_acceptance_passed
        and websub_release_compatible
    )
    blocking_reasons: list[str] = []
    if status_counts["NOT_TESTED"]:
        blocking_reasons.append("仍有固定频道或热榜缺少真实Live Probe证据")
    if collector_defect_count:
        blocking_reasons.append("仍有目录编译或采集器缺陷未关闭")
    if active_or_covered_not_tested:
        blocking_reasons.append("active、已覆盖或已接入渠道仍存在NOT_TESTED")
    if active_configuration_gaps:
        blocking_reasons.append("active渠道仍缺少可执行采集配置或Provider实例")
    if executable_without_runtime_evidence:
        blocking_reasons.append("仍有可执行固定频道缺少生产抓取运行证据")
    if not capacity_acceptance_passed:
        blocking_reasons.append("30分钟内5,000/8,000渠道容量验收未通过")
    if not feed_parser_acceptance_passed:
        blocking_reasons.append("Feedparser真实Feed灰度与回滚验收未通过")
    if not multi_instance_acceptance_passed:
        blocking_reasons.append("独立JVM多实例恢复、fencing与幂等验收未通过")
    if not websub_release_compatible:
        blocking_reasons.append("WebSub协议验收或默认关闭发布条件未满足")
    return {
        "schemaVersion": "hotspot-channel-verification-summary-v3",
        "workbook": {
            "path": str(workbook_path.relative_to(ROOT)),
            "sha256": workbook_hash,
            "generatedAt": generated_at,
        },
        "inventory": {
            "platformCount": len(platform_keys),
            "hotlistChannelCount": len(hotlist),
            "rssChannelCount": len(rss),
            "totalChannelCount": len(records),
            "stableKeyEmptyCount": 0,
            "stableKeyDuplicateCount": 0,
            "directProbeCandidateCount": sum(
                bool(record["sourceUrl"]) and record["status"] == "NOT_TESTED"
                for record in records
            ),
            "executableChannelCount": len(executable_records),
            "runtimeEvidenceCount": runtime_evidence_count,
            "executableWithoutRuntimeEvidenceCount": executable_without_runtime_evidence,
            "templateCompiledCount": sum(
                "template_compiled" in record["diagnosticLabels"]
                for record in records
            ),
        },
        "standardValidationDistribution": dict(sorted(status_counts.items())),
        "releaseAcceptance": acceptance,
        "releaseGate": {
            "inventoryIdentityValid": True,
            "allChannelsClassified": status_counts["NOT_TESTED"] == 0,
            "allExecutableChannelsHaveRuntimeEvidence": (
                executable_without_runtime_evidence == 0
            ),
            "activeOrCoveredNotTestedCount": active_or_covered_not_tested,
            "activeConfigurationGapCount": active_configuration_gaps,
            "collectorDefectCount": collector_defect_count,
            "capacityAcceptancePassed": capacity_acceptance_passed,
            "feedParserAcceptancePassed": feed_parser_acceptance_passed,
            "multiInstanceAcceptancePassed": multi_instance_acceptance_passed,
            "webSubProtocolAcceptancePassed": bool(
                acceptance.get("webSubProtocolAcceptancePassed")
            ),
            "webSubEnabledByDefault": bool(
                acceptance.get("webSubEnabledByDefault")
            ),
            "webSubDeploymentValidated": bool(
                acceptance.get("webSubDeploymentValidated")
            ),
            "webSubReleaseCompatible": websub_release_compatible,
            "releaseReady": release_ready,
            "blockingReasons": blocking_reasons,
        },
        "notes": [
            "REQUIRES_CONFIGURATION means the catalog identity is known but a parser, adapter, Provider instance, route instance, credential, or representative runtime configuration is still required.",
            "Active REQUIRES_CONFIGURATION channels remain a release blocker; candidate, template, and disabled catalog entries may remain configuration-dependent.",
            "PASS and other runtime statuses must be produced by the bounded Live Probe runner and merged into this baseline.",
        ],
    }


def csv_text(records: list[dict[str, Any]], statuses: set[str]) -> str:
    selected = [record for record in records if record["status"] in statuses]
    columns = [
        "inventoryKey",
        "sheet",
        "rowNumber",
        "platformKey",
        "channelKey",
        "channelKind",
        "directoryType",
        "status",
        "reasonCode",
        "sourceUrl",
        "lifecycle",
        "sourceStatus",
        "suggestedAction",
    ]
    from io import StringIO

    output = StringIO()
    writer = csv.DictWriter(
        output,
        fieldnames=columns,
        extrasaction="ignore",
        lineterminator="\n",
    )
    writer.writeheader()
    writer.writerows(selected)
    return output.getvalue()


def generated_files(
    workbook_path: Path,
    workbook_hash: str,
    generated_at: str,
    live_results_path: Path | None = None,
    release_acceptance_path: Path | None = None,
) -> dict[str, str]:
    records = build_records(workbook_path, workbook_hash, generated_at)
    records = merge_live_results(records, workbook_hash, live_results_path)
    acceptance_path = (
        release_acceptance_path
        if release_acceptance_path is not None
        else DEFAULT_OUTPUT_ROOT / workbook_hash / "release-acceptance.json"
    )
    release_acceptance = load_release_acceptance(
        acceptance_path,
        workbook_hash,
    )
    summary = build_summary(
        workbook_path,
        workbook_hash,
        generated_at,
        records,
        release_acceptance,
    )
    return {
        "channel-verification.jsonl": "".join(f"{json_line(record)}\n" for record in records),
        "channel-verification-summary.json": f"{json.dumps(summary, ensure_ascii=False, indent=2)}\n",
        "collector-defects.csv": csv_text(records, {"COLLECTOR_DEFECT", "UNSUPPORTED"}),
        "accepted-limitations.csv": csv_text(records, LIMITATION_STATUSES),
    }


def check_or_write(output_dir: Path, files: dict[str, str], check: bool) -> None:
    if check:
        stale = [
            name
            for name, content in files.items()
            if not (output_dir / name).exists()
            or (output_dir / name).read_text(encoding="utf-8") != content
        ]
        if stale:
            raise ValueError(f"verification baseline is stale: {', '.join(stale)}")
        return
    output_dir.mkdir(parents=True, exist_ok=True)
    for name, content in files.items():
        (output_dir / name).write_text(content, encoding="utf-8")


def main() -> None:
    args = parse_args()
    workbook_path = args.workbook.resolve()
    if not workbook_path.exists():
        raise FileNotFoundError(workbook_path)
    workbook_hash = sha256_file(workbook_path)
    output_dir = args.output_root.resolve() / workbook_hash
    live_results_path = (
        args.live_results.resolve()
        if args.live_results is not None
        else output_dir / "live-probe-results.jsonl"
    )
    release_acceptance_path = (
        args.release_acceptance.resolve()
        if args.release_acceptance is not None
        else output_dir / "release-acceptance.json"
    )
    existing_summary = output_dir / "channel-verification-summary.json"
    generated_at = datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")
    if existing_summary.exists():
        existing_workbook = json.loads(
            existing_summary.read_text(encoding="utf-8")
        ).get("workbook", {})
        if existing_workbook.get("sha256") == workbook_hash:
            generated_at = text(existing_workbook.get("generatedAt")) or generated_at
    files = generated_files(
        workbook_path,
        workbook_hash,
        generated_at,
        live_results_path,
        release_acceptance_path,
    )
    check_or_write(output_dir, files, args.check)
    summary = json.loads(files["channel-verification-summary.json"])
    print(
        json.dumps(
            {
                "workbookHash": workbook_hash,
                "outputDir": str(output_dir),
                "inventory": summary["inventory"],
                "standardValidationDistribution": summary["standardValidationDistribution"],
                "releaseGate": summary["releaseGate"],
                "check": args.check,
            },
            ensure_ascii=False,
            indent=2,
        )
    )


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        print(f"VERIFICATION BASELINE FAILED: {error}", file=sys.stderr)
        raise
