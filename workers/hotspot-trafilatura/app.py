import asyncio
import os
import secrets
from typing import Any

import anyio
import trafilatura
from fastapi import FastAPI, HTTPException, Request
from fastapi.responses import JSONResponse
from lxml import html as lxml_html

WORKER_VERSION = "1.0.0"
MAX_REQUEST_BYTES = max(64 * 1024, int(os.getenv("PIP_TRAFILATURA_MAX_REQUEST_BYTES", str(2 * 1024 * 1024))))
MAX_CONTENT_CHARS = 512 * 1024
MAX_CONCURRENCY = max(1, int(os.getenv("PIP_TRAFILATURA_MAX_CONCURRENCY", "3")))
ACQUIRE_TIMEOUT_SECONDS = max(
    0.01,
    int(os.getenv("PIP_TRAFILATURA_ACQUIRE_TIMEOUT_MILLIS", "100")) / 1000,
)
AUTH_TOKEN = os.getenv("PIP_TRAFILATURA_AUTH_TOKEN", "").strip()

app = FastAPI(
    title="Pip Studio Hotspot Trafilatura Worker",
    version=WORKER_VERSION,
    docs_url=None,
    redoc_url=None,
    openapi_url=None,
)
extract_permits = asyncio.Semaphore(MAX_CONCURRENCY)


@app.get("/health")
async def health() -> dict[str, Any]:
    return {
        "status": "UP",
        "workerVersion": WORKER_VERSION,
        "engine": "trafilatura",
        "engineVersion": trafilatura.__version__,
    }


@app.post("/extract")
async def extract(request: Request) -> JSONResponse:
    _verify_token(request)
    payload = await _bounded_json(request)
    url = _http_url(payload.get("url"))
    source_html = payload.get("html") if isinstance(payload.get("html"), str) else ""
    if not url or not source_html.strip():
        raise HTTPException(status_code=400, detail="url and html are required")
    try:
        await asyncio.wait_for(extract_permits.acquire(), timeout=ACQUIRE_TIMEOUT_SECONDS)
    except TimeoutError as exc:
        raise HTTPException(status_code=429, detail="trafilatura worker is busy") from exc
    try:
        result = await anyio.to_thread.run_sync(lambda: _extract(url, source_html))
        if result is None:
            raise HTTPException(status_code=422, detail="content not found")
        return JSONResponse(result)
    finally:
        extract_permits.release()


def _extract(url: str, source_html: str) -> dict[str, Any] | None:
    content = trafilatura.extract(
        source_html,
        url=url,
        output_format="html",
        include_links=True,
        include_images=True,
        favor_precision=True,
        no_fallback=False,
    )
    if not content or not content.strip():
        return None
    content = content[:MAX_CONTENT_CHARS]
    try:
        text_content = " ".join(lxml_html.fromstring(content).text_content().split())
    except (ValueError, TypeError):
        text_content = ""
    if not text_content:
        return None
    return {
        "ok": True,
        "content": content,
        "textContent": text_content[:MAX_CONTENT_CHARS],
        "length": len(text_content),
        "extractor": "trafilatura",
        "version": f"trafilatura-{trafilatura.__version__}",
        "finalUrl": url,
    }


def _verify_token(request: Request) -> None:
    if not AUTH_TOKEN:
        return
    authorization = request.headers.get("authorization", "")
    provided = authorization[7:].strip() if authorization.startswith("Bearer ") else ""
    if not secrets.compare_digest(AUTH_TOKEN, provided):
        raise HTTPException(status_code=401, detail="worker token is invalid")


async def _bounded_json(request: Request) -> dict[str, Any]:
    declared_length = request.headers.get("content-length", "").strip()
    if declared_length:
        try:
            if int(declared_length) > MAX_REQUEST_BYTES:
                raise HTTPException(status_code=413, detail="request body is too large")
        except ValueError as exc:
            raise HTTPException(status_code=400, detail="content-length is invalid") from exc
    body = bytearray()
    async for chunk in request.stream():
        body.extend(chunk)
        if len(body) > MAX_REQUEST_BYTES:
            raise HTTPException(status_code=413, detail="request body is too large")
    try:
        import json

        value = json.loads(body.decode("utf-8"))
    except (UnicodeDecodeError, ValueError) as exc:
        raise HTTPException(status_code=400, detail="request body must be UTF-8 JSON") from exc
    if not isinstance(value, dict):
        raise HTTPException(status_code=400, detail="request body must be an object")
    return value


def _http_url(value: Any) -> str:
    text = str(value or "").strip()
    return text if text.startswith("https://") or text.startswith("http://") else ""
