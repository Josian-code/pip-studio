import asyncio
import base64
import calendar
import json
import os
import secrets
from datetime import datetime, timezone
from typing import Any

import anyio
import feedparser
from fastapi import FastAPI, HTTPException, Request
from fastapi.responses import JSONResponse

REQUEST_SCHEMA_VERSION = "pip-hotspot-feedparser-request-v1"
RESPONSE_SCHEMA_VERSION = "pip-hotspot-feedparser-response-v1"
WORKER_VERSION = "1.0.1"
MAX_PAYLOAD_BYTES = 5 * 1024 * 1024
MAX_REQUEST_BYTES = 8 * 1024 * 1024
MAX_CONTENT_CHARS = 512 * 1024
MAX_TEXT_CHARS = 4096
MAX_URL_CHARS = 8192
MAX_ERROR_CHARS = 512

MAX_CONCURRENCY = max(1, int(os.getenv("PIP_FEEDPARSER_MAX_CONCURRENCY", "8")))
ACQUIRE_TIMEOUT_SECONDS = max(
    0.01,
    int(os.getenv("PIP_FEEDPARSER_ACQUIRE_TIMEOUT_MILLIS", "100")) / 1000,
)
AUTH_TOKEN = os.getenv("PIP_FEEDPARSER_AUTH_TOKEN", "").strip()

app = FastAPI(
    title="Pip Studio Hotspot Feedparser Worker",
    version=WORKER_VERSION,
    docs_url=None,
    redoc_url=None,
    openapi_url=None,
)
parse_permits = asyncio.Semaphore(MAX_CONCURRENCY)


@app.get("/health")
async def health() -> dict[str, Any]:
    return {
        "status": "UP",
        "workerVersion": WORKER_VERSION,
        "engine": "feedparser",
        "engineVersion": feedparser.__version__,
        "protocolVersion": RESPONSE_SCHEMA_VERSION,
    }


@app.post("/v1/parse")
async def parse_feed(request: Request) -> JSONResponse:
    _verify_token(request)
    body = await _bounded_body(request)
    payload = _request_payload(body)
    try:
        await asyncio.wait_for(parse_permits.acquire(), timeout=ACQUIRE_TIMEOUT_SECONDS)
    except TimeoutError as exc:
        raise HTTPException(status_code=429, detail="feedparser worker is busy") from exc
    try:
        result = await anyio.to_thread.run_sync(
            lambda: _parse_payload(
                payload["payload"],
                payload["contentType"],
                payload["limit"],
            )
        )
        return JSONResponse(result)
    finally:
        parse_permits.release()


def _verify_token(request: Request) -> None:
    if not AUTH_TOKEN:
        return
    provided = request.headers.get("X-Pip-Worker-Token", "")
    if not secrets.compare_digest(AUTH_TOKEN, provided):
        raise HTTPException(status_code=401, detail="worker token is invalid")


async def _bounded_body(request: Request) -> bytes:
    declared_length = request.headers.get("content-length", "").strip()
    if declared_length:
        try:
            if int(declared_length) > MAX_REQUEST_BYTES:
                raise HTTPException(status_code=413, detail="request body is too large")
        except ValueError:
            raise HTTPException(status_code=400, detail="content-length is invalid")
    chunks = bytearray()
    async for chunk in request.stream():
        chunks.extend(chunk)
        if len(chunks) > MAX_REQUEST_BYTES:
            raise HTTPException(status_code=413, detail="request body is too large")
    return bytes(chunks)


def _request_payload(body: bytes) -> dict[str, Any]:
    try:
        root = json.loads(body.decode("utf-8"))
    except (UnicodeDecodeError, json.JSONDecodeError) as exc:
        raise HTTPException(status_code=400, detail="request body must be UTF-8 JSON") from exc
    if not isinstance(root, dict):
        raise HTTPException(status_code=400, detail="request body must be an object")
    if root.get("schemaVersion") != REQUEST_SCHEMA_VERSION:
        raise HTTPException(status_code=400, detail="request protocol version is unsupported")
    try:
        payload = base64.b64decode(root.get("payloadBase64", ""), validate=True)
    except (ValueError, TypeError) as exc:
        raise HTTPException(status_code=400, detail="payloadBase64 is invalid") from exc
    if not payload or len(payload) > MAX_PAYLOAD_BYTES:
        raise HTTPException(status_code=413, detail="feed payload is empty or too large")
    limit = _non_negative_int(root.get("limit"), 0)
    return {
        "payload": payload,
        "contentType": _limited_text(root.get("contentType"), MAX_TEXT_CHARS),
        "limit": limit,
    }


def _parse_payload(payload: bytes, content_type: str, limit: int) -> dict[str, Any]:
    parsed = feedparser.parse(
        payload,
        response_headers={"content-type": content_type} if content_type else {},
    )
    entries = []
    entries_to_parse = parsed.entries if limit <= 0 else parsed.entries[:limit]
    for entry in entries_to_parse:
        item = _entry(entry)
        if item["title"]:
            entries.append(item)
    bozo_exception = getattr(parsed, "bozo_exception", None)
    return {
        "schemaVersion": RESPONSE_SCHEMA_VERSION,
        "workerVersion": WORKER_VERSION,
        "engine": "feedparser",
        "engineVersion": feedparser.__version__,
        "bozo": bool(getattr(parsed, "bozo", False)),
        "bozoExceptionType": type(bozo_exception).__name__ if bozo_exception else "",
        "bozoExceptionMessage": (
            _limited_text(str(bozo_exception), MAX_ERROR_CHARS)
            if bozo_exception
            else ""
        ),
        "items": entries,
    }


def _entry(entry: Any) -> dict[str, Any]:
    content_value, content_type = _entry_content(entry)
    authors = _authors(entry)
    media = _media(entry)
    image_url = next(
        (item["sourceUrl"] for item in media if item["type"] == "image"),
        "",
    )
    return {
        "title": _limited_text(_value(entry, "title"), MAX_TEXT_CHARS),
        "url": _limited_text(
            _first(_value(entry, "link"), _value(entry, "href")),
            MAX_URL_CHARS,
        ),
        "externalId": _limited_text(
            _first(_value(entry, "id"), _value(entry, "guid"), _value(entry, "link")),
            MAX_URL_CHARS,
        ),
        "description": _limited_text(
            _first(_value(entry, "summary"), _value(entry, "description")),
            MAX_TEXT_CHARS,
        ),
        "publishedAt": _entry_time(entry, "published_parsed", "published"),
        "sourceUpdatedAt": _entry_time(entry, "updated_parsed", "updated"),
        "author": _limited_text(_value(entry, "author"), MAX_TEXT_CHARS),
        "imageUrl": image_url,
        "content": _limited_text(content_value, MAX_CONTENT_CHARS),
        "contentType": _limited_text(content_type, 128),
        "authors": authors,
        "media": media,
    }


def _entry_content(entry: Any) -> tuple[str, str]:
    contents = entry.get("content", []) if hasattr(entry, "get") else []
    if isinstance(contents, list):
        for content in contents:
            value = _value(content, "value")
            if value:
                return value, _first(_value(content, "type"), "text/html")
    summary = _first(_value(entry, "summary"), _value(entry, "description"))
    return summary, _first(_value(entry, "summary_detail", "type"), "text/html")


def _authors(entry: Any) -> list[dict[str, str]]:
    result: list[dict[str, str]] = []
    seen: set[tuple[str, str]] = set()
    values = entry.get("authors", []) if hasattr(entry, "get") else []
    if not isinstance(values, list):
        values = []
    if not values and _value(entry, "author"):
        values = [{"name": _value(entry, "author")}]
    for value in values:
        name = _limited_text(_value(value, "name"), MAX_TEXT_CHARS)
        url = _limited_text(_first(_value(value, "href"), _value(value, "url")), MAX_URL_CHARS)
        key = (name, url)
        if not any(key) or key in seen:
            continue
        seen.add(key)
        result.append({"name": name, "url": url, "avatarUrl": ""})
    return result


def _media(entry: Any) -> list[dict[str, Any]]:
    result: list[dict[str, Any]] = []
    seen: set[tuple[str, str]] = set()
    for field, source in (
        ("media_thumbnail", "media_thumbnail"),
        ("media_content", "media_content"),
        ("enclosures", "enclosure"),
    ):
        values = entry.get(field, []) if hasattr(entry, "get") else []
        if not isinstance(values, list):
            continue
        for value in values:
            url = _limited_text(
                _first(_value(value, "url"), _value(value, "href")),
                MAX_URL_CHARS,
            )
            mime_type = _limited_text(_first(_value(value, "type"), _value(value, "medium")), 256)
            media_type = _media_type(mime_type, url, source)
            key = (media_type, url)
            if not url or key in seen:
                continue
            seen.add(key)
            result.append(
                {
                    "type": media_type,
                    "sourceUrl": url,
                    "source": source,
                    "mimeType": mime_type,
                    "title": _limited_text(_value(value, "title"), MAX_TEXT_CHARS),
                    "sizeBytes": _bounded_int(
                        _first(_value(value, "length"), _value(value, "filesize")),
                        0,
                        2**63 - 1,
                        0,
                    ),
                    "durationSeconds": _bounded_int(_value(value, "duration"), 0, 2**31 - 1, 0),
                    "width": _bounded_int(_value(value, "width"), 0, 2**31 - 1, 0),
                    "height": _bounded_int(_value(value, "height"), 0, 2**31 - 1, 0),
                }
            )
    return result


def _media_type(mime_type: str, url: str, source: str) -> str:
    normalized = mime_type.lower()
    if normalized.startswith("image/") or source == "media_thumbnail":
        return "image"
    if normalized.startswith("video/"):
        return "video"
    if normalized.startswith("audio/"):
        return "audio"
    lowered_url = url.lower()
    if lowered_url.endswith((".png", ".jpg", ".jpeg", ".webp", ".gif")):
        return "image"
    return "file"


def _entry_time(entry: Any, parsed_field: str, raw_field: str) -> str:
    parsed = entry.get(parsed_field) if hasattr(entry, "get") else None
    if parsed:
        try:
            timestamp = calendar.timegm(parsed)
            return datetime.fromtimestamp(timestamp, timezone.utc).isoformat().replace("+00:00", "Z")
        except (OverflowError, TypeError, ValueError):
            pass
    return _limited_text(_value(entry, raw_field), MAX_TEXT_CHARS)


def _value(value: Any, field: str, nested_field: str | None = None) -> str:
    if not hasattr(value, "get"):
        return ""
    result = value.get(field, "")
    if nested_field and hasattr(result, "get"):
        result = result.get(nested_field, "")
    if result is None:
        return ""
    return str(result).strip()


def _first(*values: Any) -> str:
    for value in values:
        text = "" if value is None else str(value).strip()
        if text:
            return text
    return ""


def _limited_text(value: Any, max_chars: int) -> str:
    text = "" if value is None else str(value).strip()
    return text if len(text) <= max_chars else text[:max_chars].strip()


def _bounded_int(value: Any, minimum: int, maximum: int, fallback: int) -> int:
    try:
        parsed = int(value)
    except (TypeError, ValueError):
        return fallback
    return max(minimum, min(parsed, maximum))


def _non_negative_int(value: Any, fallback: int) -> int:
    try:
        parsed = int(value)
    except (TypeError, ValueError):
        return fallback
    return max(0, parsed)
