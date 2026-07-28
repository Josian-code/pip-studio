import http from "node:http";

import { extractReadable } from "./extractor.mjs";

const port = positiveInt(process.env.PIP_READABILITY_PORT, 8090);
const authToken = String(process.env.PIP_READABILITY_AUTH_TOKEN || "").trim();
const maxConcurrency = positiveInt(process.env.PIP_READABILITY_MAX_CONCURRENCY, 4);
const maxRequestBytes = positiveInt(process.env.PIP_READABILITY_MAX_REQUEST_BYTES, 2 * 1024 * 1024);
const requestTimeoutMillis = positiveInt(process.env.PIP_READABILITY_REQUEST_TIMEOUT_MILLIS, 10_000);
let activeRequests = 0;

const server = http.createServer(async (request, response) => {
  response.setHeader("Content-Type", "application/json; charset=utf-8");
  response.setHeader("Cache-Control", "no-store");

  if (request.method === "GET" && request.url === "/health") {
    return send(response, 200, { ok: true, activeRequests, maxConcurrency });
  }
  if (request.method !== "POST" || request.url !== "/extract") {
    return send(response, 404, { ok: false, error: "not_found" });
  }
  if (authToken && bearerToken(request) !== authToken) {
    return send(response, 401, { ok: false, error: "unauthorized" });
  }
  if (activeRequests >= maxConcurrency) {
    response.setHeader("Retry-After", "1");
    return send(response, 429, { ok: false, error: "busy" });
  }

  activeRequests += 1;
  try {
    const payload = await readJson(request, maxRequestBytes, requestTimeoutMillis);
    const url = safeHttpUrl(payload?.url);
    const html = typeof payload?.html === "string" ? payload.html : "";
    if (!url || !html.trim()) {
      return send(response, 400, { ok: false, error: "invalid_payload" });
    }
    const article = extractReadable(url, html);
    if (!article) {
      return send(response, 422, { ok: false, error: "content_not_found" });
    }
    return send(response, 200, {
      ok: true,
      ...article,
    });
  } catch (error) {
    const code = error instanceof RequestError ? error.code : "extract_failed";
    const status = error instanceof RequestError ? error.status : 500;
    return send(response, status, { ok: false, error: code });
  } finally {
    activeRequests -= 1;
  }
});

server.requestTimeout = requestTimeoutMillis + 1_000;
server.headersTimeout = requestTimeoutMillis + 2_000;
server.listen(port, "0.0.0.0");

function readJson(request, byteLimit, timeoutMillis) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let size = 0;
    const timeout = setTimeout(() => {
      request.destroy();
      reject(new RequestError(408, "request_timeout"));
    }, timeoutMillis);
    request.on("data", (chunk) => {
      size += chunk.length;
      if (size > byteLimit) {
        clearTimeout(timeout);
        request.destroy();
        reject(new RequestError(413, "request_too_large"));
        return;
      }
      chunks.push(chunk);
    });
    request.on("end", () => {
      clearTimeout(timeout);
      try {
        resolve(JSON.parse(Buffer.concat(chunks).toString("utf8")));
      } catch {
        reject(new RequestError(400, "invalid_json"));
      }
    });
    request.on("error", () => {
      clearTimeout(timeout);
      reject(new RequestError(400, "request_failed"));
    });
  });
}

function safeHttpUrl(value) {
  try {
    const url = new URL(String(value || ""));
    return url.protocol === "http:" || url.protocol === "https:" ? url.toString() : "";
  } catch {
    return "";
  }
}

function bearerToken(request) {
  const authorization = String(request.headers.authorization || "");
  return authorization.startsWith("Bearer ") ? authorization.slice(7).trim() : "";
}

function positiveInt(value, fallback) {
  const parsed = Number.parseInt(String(value || ""), 10);
  return Number.isFinite(parsed) && parsed > 0 ? parsed : fallback;
}

function send(response, status, payload) {
  if (response.writableEnded) return;
  response.statusCode = status;
  response.end(JSON.stringify(payload));
}

class RequestError extends Error {
  constructor(status, code) {
    super(code);
    this.status = status;
    this.code = code;
  }
}
