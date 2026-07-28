#!/usr/bin/env python3
"""Write the non-runnable hotspot inventory into the reference workbook."""

from __future__ import annotations

import argparse
import hashlib
import json
import shutil
import subprocess
import sys
from copy import copy
from pathlib import Path
from typing import Any

from openpyxl import load_workbook
from openpyxl.styles import Alignment, PatternFill
from openpyxl.worksheet.table import Table, TableStyleInfo


ROOT = Path(__file__).resolve().parents[1]
DEFAULT_WORKBOOK = (
    ROOT
    / "docs/product-planning/data/hotspot-reference-coverage"
    / "V1.2.1平台热榜与RSS渠道梳理.xlsx"
)
DEFAULT_VERIFICATION_ROOT = (
    ROOT
    / "docs/product-planning/data/hotspot-reference-coverage/verification"
)
SHEET_NAME = "不可验证渠道"
SOURCE_SHEET_NAME = "平台-RSS渠道"
HEADERS = [
    "平台区域",
    "平台Key",
    "平台名称",
    "渠道类型",
    "渠道Key",
    "渠道名称",
    "目录类型",
    "采集模式",
    "原始Route或URL",
    "Provider",
    "必填参数",
    "不可验证原因",
    "当前状态",
    "生命周期",
    "来源项目",
    "解除条件",
    "是否需要用户填写",
    "来源Sheet",
    "来源行",
]
COLUMN_WIDTHS = [
    12,
    24,
    28,
    12,
    48,
    34,
    16,
    12,
    64,
    16,
    30,
    34,
    24,
    14,
    34,
    52,
    18,
    18,
    10,
]
REASON_LABELS = {
    "template_instance_parameters_required": "模板需要实例参数或代表实例",
    "bridge_service_or_parameters_required": "缺少RSS-Bridge服务或Bridge参数",
    "feed_discovery_instance_required": "缺少可直接采集的Feed实例",
    "feed_provider_instance_required": "缺少系统Feed Provider实例",
    "feed_source_configuration_required": "缺少Feed来源地址",
    "json_runtime_configuration_required": "缺少JSON采集配置",
    "html_runtime_configuration_required": "缺少HTML解析配置",
    "adapter_runtime_configuration_required": "缺少Adapter运行配置",
}
ACTION_LABELS = {
    "template_instance_parameters_required": "提供必填参数或选择合法代表实例后重新Live Probe",
    "bridge_service_or_parameters_required": "部署并配置RSS-Bridge，补齐必要参数后重新Live Probe",
    "feed_discovery_instance_required": "补充真实Feed URL或可生成Feed的完整模板后重新验证",
    "feed_provider_instance_required": "配置可用的RSSHub或其他Feed Provider后重新验证",
    "feed_source_configuration_required": "补充可访问的Feed URL后重新验证",
    "json_runtime_configuration_required": "补齐API地址、字段路径、请求头等JSON采集配置",
    "html_runtime_configuration_required": "补齐页面地址、列表选择器和字段选择器",
    "adapter_runtime_configuration_required": "实现或配置对应Adapter后使用生产采集链路验证",
}


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser()
    parser.add_argument("--workbook", type=Path, default=DEFAULT_WORKBOOK)
    parser.add_argument(
        "--verification-root",
        type=Path,
        default=DEFAULT_VERIFICATION_ROOT,
    )
    return parser.parse_args()


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for chunk in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def text(value: Any) -> str:
    return "" if value is None else str(value).strip()


def read_json_lines(path: Path) -> list[dict[str, Any]]:
    result: list[dict[str, Any]] = []
    with path.open(encoding="utf-8") as source:
        for line_number, line in enumerate(source, start=1):
            if not line.strip():
                continue
            try:
                result.append(json.loads(line))
            except json.JSONDecodeError as error:
                raise ValueError(f"invalid JSONL at {path}:{line_number}") from error
    return result


def required_parameters(record: dict[str, Any]) -> list[str]:
    compilation = record.get("templateCompilation") or {}
    required = [text(value) for value in compilation.get("requiredParameters") or []]
    if text(record.get("directoryType")) == "Bridge模板":
        required = [text(value) for value in record.get("parameters") or []]
    if compilation.get("wildcardCount") and not required:
        required = [text(value) for value in record.get("parameters") or []]
    return sorted({value for value in required if value}, key=str.casefold)


def provider(record: dict[str, Any]) -> str:
    directory_type = text(record.get("directoryType"))
    source_candidates = [text(value) for value in record.get("sourceCandidates") or []]
    route = text((record.get("templateCompilation") or {}).get("route"))
    source = route or next((value for value in source_candidates if value), "")
    if directory_type == "Bridge模板":
        return "RSS-Bridge"
    if source.lower().startswith(("http://", "https://")):
        return "Direct"
    if source.startswith("/"):
        return "RSSHub"
    if text(record.get("channelKind")) == "hotlist":
        return "系统采集配置"
    return "待确定"


def row_for(record: dict[str, Any]) -> list[Any]:
    reason_code = text(record.get("reasonCode"))
    required = required_parameters(record)
    user_input = "是" if required else "否"
    return [
        text(record.get("platformRegion")),
        text(record.get("platformKey")),
        text(record.get("platformName")),
        "热榜" if text(record.get("channelKind")) == "hotlist" else "RSS订阅",
        text(record.get("channelKey")),
        text(record.get("channelName")),
        text(record.get("directoryType")),
        text(record.get("expectedMode")),
        " | ".join(text(value) for value in record.get("sourceCandidates") or [] if text(value)),
        provider(record),
        "、".join(required) if required else "无",
        REASON_LABELS.get(reason_code, reason_code or "缺少可执行验证条件"),
        text(record.get("status")),
        text(record.get("lifecycle")),
        " | ".join(text(value) for value in record.get("referenceProjects") or [] if text(value)),
        ACTION_LABELS.get(reason_code, text(record.get("suggestedAction"))),
        user_input,
        text(record.get("sheet")),
        int(record.get("rowNumber") or 0),
    ]


def desired_rows(records: list[dict[str, Any]]) -> list[list[Any]]:
    selected = [
        record
        for record in records
        if text(record.get("validationEnvironment")) == "catalog-static-v1"
        and text(record.get("status")) == "REQUIRES_CONFIGURATION"
    ]
    selected.sort(
        key=lambda record: (
            text(record.get("channelKind")),
            text(record.get("platformKey")),
            text(record.get("channelKey")),
        )
    )
    return [HEADERS, *(row_for(record) for record in selected)]


def existing_rows(workbook_path: Path) -> list[list[Any]] | None:
    workbook = load_workbook(workbook_path, read_only=True, data_only=False)
    try:
        if SHEET_NAME not in workbook.sheetnames:
            return None
        sheet = workbook[SHEET_NAME]
        return [
            ["" if cell.value is None else cell.value for cell in row]
            for row in sheet.iter_rows(min_row=1, max_row=sheet.max_row, max_col=len(HEADERS))
        ]
    finally:
        workbook.close()


def write_sheet(workbook_path: Path, rows: list[list[Any]]) -> None:
    workbook = load_workbook(workbook_path)
    try:
        if SHEET_NAME in workbook.sheetnames:
            del workbook[SHEET_NAME]
        source_index = workbook.sheetnames.index(SOURCE_SHEET_NAME)
        sheet = workbook.create_sheet(SHEET_NAME, source_index + 1)
        source_sheet = workbook[SOURCE_SHEET_NAME]
        for row in rows:
            sheet.append(row)

        for cell in sheet[1]:
            source = source_sheet.cell(1, min(cell.column, source_sheet.max_column))
            cell.font = copy(source.font)
            cell.fill = copy(source.fill)
            cell.border = copy(source.border)
            cell.alignment = copy(source.alignment)
            cell.number_format = source.number_format
            cell.protection = copy(source.protection)

        body_fill = PatternFill(fill_type="solid", fgColor="FFF9E6")
        for row in sheet.iter_rows(min_row=2):
            for cell in row:
                cell.alignment = Alignment(
                    vertical="top",
                    wrap_text=True,
                )
            if row[16].value == "是":
                row[10].fill = body_fill
                row[16].fill = body_fill

        sheet.freeze_panes = "A2"
        sheet.auto_filter.ref = f"A1:S{sheet.max_row}"
        sheet.row_dimensions[1].height = source_sheet.row_dimensions[1].height
        for index, width in enumerate(COLUMN_WIDTHS, start=1):
            sheet.column_dimensions[chr(64 + index)].width = width

        table = Table(displayName="UnverifiableChannelsTable", ref=f"A1:S{sheet.max_row}")
        table.tableStyleInfo = TableStyleInfo(
            name="TableStyleMedium2",
            showFirstColumn=False,
            showLastColumn=False,
            showRowStripes=True,
            showColumnStripes=False,
        )
        sheet.add_table(table)
        workbook.save(workbook_path)
    finally:
        workbook.close()


def rewrite_hash_in_json_lines(source: Path, target: Path, old_hash: str, new_hash: str) -> None:
    with source.open(encoding="utf-8") as reader, target.open("w", encoding="utf-8") as writer:
        for line_number, line in enumerate(reader, start=1):
            if not line.strip():
                continue
            try:
                record = json.loads(line)
            except json.JSONDecodeError as error:
                raise ValueError(f"invalid JSONL at {source}:{line_number}") from error
            if text(record.get("workbookHash")) != old_hash:
                raise ValueError(f"unexpected workbook hash at {source}:{line_number}")
            record["workbookHash"] = new_hash
            writer.write(json.dumps(record, ensure_ascii=False, separators=(",", ":")) + "\n")


def migrate_verification(
    workbook_path: Path,
    verification_root: Path,
    old_hash: str,
    new_hash: str,
) -> None:
    old_dir = verification_root / old_hash
    new_dir = verification_root / new_hash
    if not old_dir.is_dir():
        raise FileNotFoundError(old_dir)
    new_dir.mkdir(parents=True, exist_ok=True)
    rewrite_hash_in_json_lines(
        old_dir / "live-probe-results.jsonl",
        new_dir / "live-probe-results.jsonl",
        old_hash,
        new_hash,
    )
    acceptance = json.loads((old_dir / "release-acceptance.json").read_text(encoding="utf-8"))
    acceptance["workbookSha256"] = new_hash
    (new_dir / "release-acceptance.json").write_text(
        json.dumps(acceptance, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    subprocess.run(
        [
            sys.executable,
            str(ROOT / "tools/hotspot-channel-verification-baseline.py"),
            "--workbook",
            str(workbook_path),
            "--output-root",
            str(verification_root),
            "--live-results",
            str(new_dir / "live-probe-results.jsonl"),
            "--release-acceptance",
            str(new_dir / "release-acceptance.json"),
        ],
        cwd=ROOT,
        check=True,
    )


def main() -> None:
    args = parse_args()
    workbook_path = args.workbook.resolve()
    verification_root = args.verification_root.resolve()
    old_hash = sha256_file(workbook_path)
    baseline_path = verification_root / old_hash / "channel-verification.jsonl"
    if not baseline_path.is_file():
        raise FileNotFoundError(baseline_path)
    rows = desired_rows(read_json_lines(baseline_path))
    if existing_rows(workbook_path) == rows:
        print(json.dumps({"changed": False, "workbookHash": old_hash, "rowCount": len(rows) - 1}))
        return

    backup_path = workbook_path.with_suffix(".xlsx.before-unverifiable-sheet")
    shutil.copy2(workbook_path, backup_path)
    try:
        write_sheet(workbook_path, rows)
        new_hash = sha256_file(workbook_path)
        migrate_verification(workbook_path, verification_root, old_hash, new_hash)
    except Exception:
        shutil.copy2(backup_path, workbook_path)
        raise
    finally:
        backup_path.unlink(missing_ok=True)
    print(
        json.dumps(
            {
                "changed": True,
                "oldWorkbookHash": old_hash,
                "newWorkbookHash": new_hash,
                "rowCount": len(rows) - 1,
            },
            ensure_ascii=False,
            indent=2,
        )
    )


if __name__ == "__main__":
    main()
