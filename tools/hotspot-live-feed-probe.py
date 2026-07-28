#!/usr/bin/env python3
"""Run bounded live Feed probes for a prepared channel audit directory."""

from __future__ import annotations

import argparse
import html
import json
import re
import socket
import time
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET
from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import datetime, timezone
from pathlib import Path
from typing import Any


MAX_RESPONSE_BYTES = 8 * 1024 * 1024
USER_AGENT = "PipStudio-Hotspot-Live-Audit/1.0"


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser()
    parser.add_argument("--output-dir", type=Path, required=True)
    parser.add_argument("--concurrency", type=int, default=8)
    parser.add_argument("--timeout", type=float, default=25.0)
    parser.add_argument("--retries", type=int, default=1)
    return parser.parse_args()


def now() -> str:
    return datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")


def text(value: Any) -> str:
    return str(value or "").strip()


def local_name(tag: str) -> str:
    return tag.rsplit("}", 1)[-1].lower()


def feed_item_count(payload: bytes) -> int:
    root = ET.fromstring(payload)
    root_name = local_name(root.tag)
    if root_name not in {"feed", "rss", "rdf"}:
        raise ValueError(f"unexpected XML root: {root_name}")
    return sum(1 for element in root.iter() if local_name(element.tag) in {"entry", "item"})


def bridge_error(payload: bytes, fallback_code: int) -> tuple[int, str]:
    source = payload.decode("utf-8", errors="replace")
    code_match = re.search(
        r"<strong>Code:</strong>\s*([0-9]+)",
        source,
        flags=re.IGNORECASE,
    )
    message_match = re.search(
        r"<strong>Message:</strong>\s*(.*?)\s*</div>",
        source,
        flags=re.IGNORECASE | re.DOTALL,
    )
    status_code = int(code_match.group(1)) if code_match else fallback_code
    if not message_match:
        return status_code, re.sub(r"<[^>]+>", " ", source)
    message = re.sub(r"<[^>]+>", " ", message_match.group(1))
    return status_code, html.unescape(re.sub(r"\s+", " ", message)).strip()


def classify_failure(message: str, status_code: int = 0) -> tuple[str, str]:
    normalized = message.lower()
    if status_code in {401, 403} or any(token in normalized for token in (
        "unauthorized", "authentication", "login required", "cookie required",
    )):
        return "REQUIRES_AUTH", "upstream_authentication_required"
    if status_code == 429 or any(token in normalized for token in (
        "captcha", "cloudflare", "too many requests", "rate limit", "anti-bot",
    )):
        return "ANTI_BOT_RESTRICTED", "upstream_anti_bot_restricted"
    if any(token in normalized for token in (
        "timed out", "timeout", "could not resolve", "name or service not known",
        "connection refused", "proxy", "network is unreachable",
    )):
        return "NETWORK_RESTRICTED", "upstream_network_unreachable"
    if any(token in normalized for token in (
        "invalid context", "required parameter", "missing parameter", "bridge not found",
    )):
        return "COLLECTOR_DEFECT", "bridge_contract_invalid"
    if status_code == 404 or any(token in normalized for token in (
        "page not found", "not found", "no longer exists",
    )):
        return "REFERENCE_OBSOLETE", "upstream_reference_obsolete"
    return "UPSTREAM_UNAVAILABLE", "upstream_request_failed"


def probe(target: dict[str, Any], timeout: float, retries: int) -> dict[str, Any]:
    started_at = now()
    started = time.monotonic()
    status_code = 0
    last_error = ""
    for attempt in range(retries + 1):
        try:
            request = urllib.request.Request(
                target["sourceUrl"],
                headers={"Accept": "application/atom+xml, application/rss+xml, application/xml;q=0.9", "User-Agent": USER_AGENT},
            )
            with urllib.request.urlopen(request, timeout=timeout) as response:
                status_code = int(response.status or 0)
                payload = response.read(MAX_RESPONSE_BYTES + 1)
            if len(payload) > MAX_RESPONSE_BYTES:
                raise ValueError("feed response exceeds 8 MiB audit limit")
            item_count = feed_item_count(payload)
            if item_count <= 0:
                status, reason = "UPSTREAM_EMPTY", "feed_contains_no_items"
                message = "Feed parsed successfully but contains no items"
            else:
                status, reason = "PASS", "items_parsed"
                message = f"Parsed {item_count} feed items"
            return result(target, started_at, started, status, reason, status_code, item_count, message)
        except urllib.error.HTTPError as error:
            outer_status_code = int(error.code or 0)
            status_code, bridge_message = bridge_error(error.read(65536), outer_status_code)
            last_error = f"HTTP {status_code}: {bridge_message}"
        except (urllib.error.URLError, socket.timeout, TimeoutError, ET.ParseError, ValueError) as error:
            last_error = str(error)
        if attempt < retries:
            time.sleep(min(1.0, 0.25 * (attempt + 1)))
    status, reason = classify_failure(last_error, status_code)
    return result(target, started_at, started, status, reason, status_code, 0, last_error)


def result(
    target: dict[str, Any],
    started_at: str,
    started: float,
    status: str,
    reason_code: str,
    status_code: int,
    item_count: int,
    message: str,
) -> dict[str, Any]:
    return {
        "schemaVersion": "hotspot-live-feed-probe-v1",
        "workbookHash": target["workbookHash"],
        "inventoryKey": target["inventoryKey"],
        "platformKey": target.get("platformKey", ""),
        "channelKey": target.get("channelKey", ""),
        "configHash": target.get("configHash", ""),
        "actualMode": "rss",
        "validationEnvironment": "local-rss-bridge-live-audit-v1",
        "status": status,
        "reasonCode": reason_code,
        "statusCode": status_code,
        "itemCount": item_count,
        "latencyMillis": round((time.monotonic() - started) * 1000),
        "errorCode": "" if status == "PASS" else reason_code,
        "message": text(message)[:2000],
        "startedAt": started_at,
        "completedAt": now(),
    }


def main() -> None:
    args = parse_args()
    output_dir = args.output_dir.resolve()
    metadata = json.loads((output_dir / "metadata.json").read_text(encoding="utf-8"))
    targets = [
        json.loads(line)
        for line in (output_dir / "baseline.jsonl").read_text(encoding="utf-8").splitlines()
        if line.strip()
    ]
    if any(target.get("workbookHash") != metadata.get("workbookHash") for target in targets):
        raise ValueError("baseline workbook hash does not match metadata")
    completed: dict[str, dict[str, Any]] = {}
    result_path = output_dir / "live-probe-results.jsonl"
    if result_path.exists():
        for line in result_path.read_text(encoding="utf-8").splitlines():
            if not line.strip():
                continue
            record = json.loads(line)
            if record.get("workbookHash") == metadata.get("workbookHash"):
                completed[record["inventoryKey"]] = record

    def checkpoint() -> None:
        ordered_completed = [
            completed[target["inventoryKey"]]
            for target in targets
            if target["inventoryKey"] in completed
        ]
        result_path.write_text(
            "".join(
                f"{json.dumps(record, ensure_ascii=False, separators=(',', ':'))}\n"
                for record in ordered_completed
            ),
            encoding="utf-8",
        )

    with ThreadPoolExecutor(max_workers=max(1, args.concurrency)) as executor:
        pending_targets = [target for target in targets if target["inventoryKey"] not in completed]
        futures = {
            executor.submit(probe, target, args.timeout, max(0, args.retries)): target
            for target in pending_targets
        }
        for future in as_completed(futures):
            record = future.result()
            completed[record["inventoryKey"]] = record
            print(f"[{len(completed)}/{len(targets)}] {record['status']} {record['channelKey']}", flush=True)
            checkpoint()
    ordered = [completed[target["inventoryKey"]] for target in targets]
    result_path.write_text(
        "".join(f"{json.dumps(record, ensure_ascii=False, separators=(',', ':'))}\n" for record in ordered),
        encoding="utf-8",
    )


if __name__ == "__main__":
    main()
