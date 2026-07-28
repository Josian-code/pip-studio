import http from "node:http";
import { createRequire } from "node:module";

import { chromium } from "playwright";

import { assertPublicHttpUrl } from "./security.mjs";

const require = createRequire(import.meta.url);
const readabilityScript = require.resolve("@mozilla/readability/Readability.js");
const port = positiveInt(process.env.PIP_BROWSER_PORT, 8090);
const authToken = String(process.env.PIP_BROWSER_AUTH_TOKEN || "").trim();
const maxConcurrency = positiveInt(process.env.PIP_BROWSER_MAX_CONCURRENCY, 2);
const maxRequestBytes = positiveInt(process.env.PIP_BROWSER_MAX_REQUEST_BYTES, 32 * 1024);
const requestTimeoutMillis = positiveInt(process.env.PIP_BROWSER_REQUEST_TIMEOUT_MILLIS, 20_000);
const maxRenderedBytes = positiveInt(process.env.PIP_BROWSER_MAX_RENDERED_BYTES, 2 * 1024 * 1024);
const maxSubrequests = positiveInt(process.env.PIP_BROWSER_MAX_SUBREQUESTS, 180);
const dnsCache = new Map();
let activeRequests = 0;
let browserPromise;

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
    const url = await assertPublicHttpUrl(payload?.url, dnsCache);
    const result = await extractRendered(url.toString());
    return send(response, 200, { ok: true, ...result });
  } catch (error) {
    const code = error instanceof RequestError ? error.code : String(error?.message || "extract_failed");
    const status = error instanceof RequestError ? error.status : code.startsWith("blocked_") ? 403 : 422;
    return send(response, status, { ok: false, error: code });
  } finally {
    activeRequests -= 1;
  }
});

server.requestTimeout = requestTimeoutMillis + 2_000;
server.headersTimeout = requestTimeoutMillis + 3_000;
server.listen(port, "0.0.0.0");

async function extractRendered(url) {
  const browser = await browserInstance();
  const context = await browser.newContext({
    bypassCSP: true,
    serviceWorkers: "block",
    userAgent: "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/124 Safari/537.36",
  });
  let subrequests = 0;
  try {
    await context.route("**/*", async (route) => {
      try {
        subrequests += 1;
        if (subrequests > maxSubrequests) return route.abort("blockedbyclient");
        const resourceType = route.request().resourceType();
        if (["image", "media", "font"].includes(resourceType)) return route.abort("blockedbyclient");
        await assertPublicHttpUrl(route.request().url(), dnsCache);
        return route.continue();
      } catch {
        return route.abort("blockedbyclient");
      }
    });
    const page = await context.newPage();
    await page.goto(url, { waitUntil: "domcontentloaded", timeout: requestTimeoutMillis });
    await page.waitForTimeout(600);
    const rendered = await page.content();
    if (Buffer.byteLength(rendered, "utf8") > maxRenderedBytes) {
      throw new RequestError(413, "rendered_dom_too_large");
    }
    await page.addScriptTag({ path: readabilityScript });
    const article = await page.evaluate(() => {
      const canonicalUrl = document.querySelector("link[rel=canonical]")?.href || location.href;
      const coverUrl = document.querySelector("meta[property='og:image']")?.content
        || document.querySelector("meta[name='twitter:image']")?.content
        || "";
      const parsed = new globalThis.Readability(document.cloneNode(true), {
        keepClasses: false,
        charThreshold: 80,
      }).parse();
      if (!parsed?.content || !parsed?.textContent?.trim()) return null;
      let normalizedCoverUrl = "";
      try {
        normalizedCoverUrl = coverUrl ? new URL(coverUrl, location.href).toString() : "";
      } catch {
        normalizedCoverUrl = "";
      }
      return {
        title: parsed.title || document.title || "",
        byline: parsed.byline || "",
        excerpt: parsed.excerpt || "",
        content: parsed.content,
        textContent: parsed.textContent,
        siteName: parsed.siteName || "",
        lang: parsed.lang || document.documentElement.lang || "",
        length: Number(parsed.length || parsed.textContent.length || 0),
        canonicalUrl,
        coverUrl: normalizedCoverUrl,
      };
    });
    if (!article) throw new RequestError(422, "content_not_found");
    return {
      ...article,
      finalUrl: page.url(),
      extractor: "playwright-readability",
      version: "playwright-1.61.1+mozilla-readability-0.6.0",
    };
  } finally {
    await context.close();
  }
}

function browserInstance() {
  browserPromise ??= chromium.launch({ headless: true, args: ["--disable-dev-shm-usage", "--no-sandbox"] });
  return browserPromise;
}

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

async function shutdown() {
  const browser = await browserPromise;
  if (browser) await browser.close();
  server.close(() => process.exit(0));
}

process.once("SIGTERM", shutdown);
process.once("SIGINT", shutdown);
