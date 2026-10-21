import http from "node:http";
import { createRequire } from "node:module";

import { chromium } from "playwright";

import { hasReadableBrowserMedia } from "./media-policy.mjs";
import {
  isNavigationRaceError,
  looksLikeVerificationShell,
  settleRenderedPage,
  withNavigationRetry,
} from "./page-policy.mjs";
import { safeHttpUrl } from "./security.mjs";
import { createEgressProxy } from "./egress-proxy.mjs";
import { closeContext, createBrowserRuntime } from "./browser-runtime.mjs";

const require = createRequire(import.meta.url);
const readabilityScript = require.resolve("@mozilla/readability/Readability.js");
const port = positiveInt(process.env.PIP_BROWSER_PORT, 8090);
const authToken = String(process.env.PIP_BROWSER_AUTH_TOKEN || "").trim();
const maxConcurrency = positiveInt(process.env.PIP_BROWSER_MAX_CONCURRENCY, 2);
const maxRequestBytes = positiveInt(process.env.PIP_BROWSER_MAX_REQUEST_BYTES, 32 * 1024);
const requestTimeoutMillis = positiveInt(process.env.PIP_BROWSER_REQUEST_TIMEOUT_MILLIS, 20_000);
const maxRenderedBytes = positiveInt(process.env.PIP_BROWSER_MAX_RENDERED_BYTES, 2 * 1024 * 1024);
const maxSubrequests = positiveInt(process.env.PIP_BROWSER_MAX_SUBREQUESTS, 180);
const minimumSettleMillis = positiveInt(process.env.PIP_BROWSER_MINIMUM_SETTLE_MILLIS, 1400);
const maximumSettleMillis = positiveInt(process.env.PIP_BROWSER_MAXIMUM_SETTLE_MILLIS, 3500);
const proxyServer = String(process.env.PIP_BROWSER_PROXY_SERVER || "").trim();
const allowFakeIpNetwork = String(process.env.PIP_BROWSER_ALLOW_FAKE_IP_NETWORK || "").toLowerCase() === "true";
const dnsCache = new Map();
let activeRequests = 0;
const browserRuntime = createBrowserRuntime(chromium);

const server = http.createServer(async (request, response) => {
  response.setHeader("Content-Type", "application/json; charset=utf-8");
  response.setHeader("Cache-Control", "no-store");
  if (request.method === "GET" && request.url === "/health") {
    return send(response, browserRuntime.healthy ? 200 : 503, { ok: browserRuntime.healthy, activeRequests, maxConcurrency });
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
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(new RequestError(504, "extract_timeout")), requestTimeoutMillis);
  const disconnected = () => { if (!response.writableEnded) controller.abort(new RequestError(499, "client_disconnected")); };
  response.once("close", disconnected);
  try {
    const payload = await readJson(request, maxRequestBytes, requestTimeoutMillis);
    controller.signal.throwIfAborted();
    const url = safeHttpUrl(payload?.url);
    if (!url) throw new RequestError(403, "blocked_url");
    const result = await extractRendered(url.toString(), controller.signal);
    return send(response, 200, { ok: true, ...result });
  } catch (error) {
    const code = error instanceof RequestError ? error.code : String(error?.message || "extract_failed");
    const status = error instanceof RequestError ? error.status : code.startsWith("blocked_") ? 403 : 422;
    return send(response, status, { ok: false, error: code });
  } finally {
    clearTimeout(timeout);
    response.removeListener("close", disconnected);
    activeRequests -= 1;
  }
});

server.requestTimeout = requestTimeoutMillis + 2_000;
server.headersTimeout = requestTimeoutMillis + 3_000;
server.listen(port, "0.0.0.0");

async function extractRendered(url, signal) {
  const proxy = await createEgressProxy({ upstream: proxyServer, cache: dnsCache, signal, allowFakeIpNetwork, maxRequests: maxSubrequests });
  let context;
  let aborted;
  const abortPromise = new Promise((_, reject) => {
    aborted = () => reject(signal.reason);
    signal.addEventListener("abort", aborted, { once: true });
    if (signal.aborted) aborted();
  });
  const work = async () => {
  await proxy.validate(url);
  const browser = await browserRuntime.get();
  signal.throwIfAborted();
  context = await browser.newContext({
    proxy: { server: proxy.url, bypass: "<-loopback>" },
    bypassCSP: true,
    serviceWorkers: "block",
    userAgent: "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/124 Safari/537.36",
  });
  if (signal.aborted) { await closeContext(context, browserRuntime); signal.throwIfAborted(); }
  let subrequests = 0;
  try {
    await context.routeWebSocket("**/*", (socket) => socket.close());
    await context.route("**/*", async (route) => {
      try {
        subrequests += 1;
        if (subrequests > maxSubrequests) return route.abort("blockedbyclient");
        const resourceType = route.request().resourceType();
        if (["image", "media", "font"].includes(resourceType)) return route.abort("blockedbyclient");
        return route.continue();
      } catch {
        return route.abort("blockedbyclient");
      }
    });
    const page = await context.newPage();
    let article;
    try {
      await withNavigationRetry(page, async () => {
        await page.goto(url, { waitUntil: "domcontentloaded", timeout: requestTimeoutMillis });
        await settleRenderedPage(page, {
          minimumWaitMillis: minimumSettleMillis,
          maximumWaitMillis: maximumSettleMillis,
        });
        const renderedBytes = Buffer.byteLength(await page.content(), "utf8");
        if (renderedBytes > maxRenderedBytes) {
          throw new RequestError(413, "rendered_dom_too_large");
        }
        await page.addScriptTag({ path: readabilityScript });
        article = await page.evaluate(() => {
      const canonicalUrl = document.querySelector("link[rel=canonical]")?.href || location.href;
      const coverUrl = document.querySelector("meta[property='og:image']")?.content
        || document.querySelector("meta[name='twitter:image']")?.content
        || "";
      const media = (() => {
        const result = [];
        const seen = new Set();
        const absoluteUrl = (value) => {
          try {
            return value ? new URL(String(value).trim(), location.href).toString() : "";
          } catch {
            return "";
          }
        };
        const looksDecorativeImage = (element, sourceUrl) => {
          const width = Number(element?.naturalWidth || element?.width || element?.getAttribute?.("width") || 0);
          const height = Number(element?.naturalHeight || element?.height || element?.getAttribute?.("height") || 0);
          if ((width > 0 && width <= 4) || (height > 0 && height <= 4)) return true;
          const identity = [
            element?.id,
            element?.className,
            element?.getAttribute?.("alt"),
            sourceUrl,
          ].map((value) => String(value || "").toLowerCase()).join(" ");
          return /(?:^|[/_.\-\s])(logo|avatar|icon|emoji|sprite|badge|qrcode|qr-code)(?:[/_.\-\s]|$)/u.test(identity)
            || identity.includes("二维码");
        };
        const add = (type, value, element, source = "browser-dom") => {
          if (result.length >= 24) return;
          const sourceUrl = absoluteUrl(value);
          if (!sourceUrl || seen.has(`${type}:${sourceUrl}`)) return;
          if (type === "image" && looksDecorativeImage(element, sourceUrl)) return;
          seen.add(`${type}:${sourceUrl}`);
          const duration = Number(element?.duration || 0);
          result.push({
            type,
            sourceUrl,
            source,
            mimeType: String(element?.type || ""),
            title: String(element?.title || element?.getAttribute?.("aria-label") || ""),
            durationSeconds: Number.isFinite(duration) && duration > 0 ? Math.round(duration) : 0,
            width: Number(element?.videoWidth || element?.naturalWidth || element?.width || 0),
            height: Number(element?.videoHeight || element?.naturalHeight || element?.height || 0),
          });
        };
        const addSrcset = (element, source) => {
          const candidates = String(element?.getAttribute?.("srcset") || "")
            .split(",")
            .map((entry) => entry.trim().split(/\s+/u)[0])
            .filter(Boolean);
          if (candidates.length) add("image", candidates.at(-1), element, source);
        };
        const contentRoots = [...document.querySelectorAll("article, main, [role='main']")];
        contentRoots.forEach((root) => root.querySelectorAll("img").forEach((element) => {
          add("image", element.currentSrc || element.src, element, "page_browser");
          for (const attribute of ["data-src", "data-original", "data-lazy-src", "data-url"]) {
            add("image", element.getAttribute(attribute), element, "page_browser");
          }
          addSrcset(element, "page_browser");
        }));
        document.querySelectorAll("img").forEach((element) => {
          add("image", element.currentSrc || element.src, element);
          for (const attribute of ["data-src", "data-original", "data-lazy-src", "data-url"]) {
            add("image", element.getAttribute(attribute), element, `browser-${attribute}`);
          }
          addSrcset(element, "browser-srcset");
        });
        document.querySelectorAll("video").forEach((element) => {
          add("video", element.currentSrc || element.src, element, "page_browser");
          add("image", element.poster, element, "page_cover");
          element.querySelectorAll("source[src]").forEach((source) => add("video", source.src, source, "page_browser"));
        });
        document.querySelectorAll("audio").forEach((element) => {
          add("audio", element.currentSrc || element.src, element, "page_browser");
          element.querySelectorAll("source[src]").forEach((source) => add("audio", source.src, source, "page_browser"));
        });
        document.querySelectorAll("article iframe[src], main iframe[src], [role='main'] iframe[src]").forEach((element) => {
          add("video", element.src, element, "page_browser");
        });
        for (const [selector, type] of [
          ["meta[property='og:video']", "video"],
          ["meta[property='og:video:url']", "video"],
          ["meta[property='og:audio']", "audio"],
          ["meta[property='og:image']", "image"],
        ]) {
          document.querySelectorAll(selector).forEach((element) => {
            add(type, element.getAttribute("content"), element, type === "image" ? "page_cover" : "page_browser");
          });
        }
        return result;
      })();
      const parsed = new globalThis.Readability(document.cloneNode(true), {
        keepClasses: false,
        charThreshold: 80,
      }).parse();
      let normalizedCoverUrl = "";
      try {
        normalizedCoverUrl = coverUrl ? new URL(coverUrl, location.href).toString() : "";
      } catch {
        normalizedCoverUrl = "";
      }
      return {
        title: parsed?.title || document.title || "",
        byline: parsed?.byline || "",
        excerpt: parsed?.excerpt || "",
        content: parsed?.content || "",
        textContent: parsed?.textContent || "",
        siteName: parsed?.siteName || "",
        lang: parsed?.lang || document.documentElement.lang || "",
        length: Number(parsed?.length || parsed?.textContent?.length || 0),
        canonicalUrl,
        coverUrl: normalizedCoverUrl,
        media,
      };
        });
      }, {
        maxRetries: 1,
        waitMillis: 350,
        loadStateTimeoutMillis: 2_000,
      });
    } catch (error) {
      if (isNavigationRaceError(error)) {
        throw new RequestError(422, "content_not_found");
      }
      throw error;
    }
    if (looksLikeVerificationShell(article?.textContent)) {
      throw new RequestError(422, "verification_shell");
    }
    if ((!article?.content || !article?.textContent?.trim()) && !hasReadableBrowserMedia(article?.media)) {
      throw new RequestError(422, "content_not_found");
    }
    return {
      ...article,
      finalUrl: page.url(),
      extractor: article.content ? "playwright-readability" : "playwright-media",
      version: "playwright-1.61.1+mozilla-readability-0.6.0+settle-v1",
    };
  } finally {
    await closeContext(context, browserRuntime);
  }
  };
  try {
    return await Promise.race([work(), abortPromise]);
  } finally {
    signal.removeEventListener("abort", aborted);
    proxy.close();
    if (context) await closeContext(context, browserRuntime);
  }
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
  browserRuntime.kill();
  server.close(() => process.exit(0));
}

process.once("SIGTERM", shutdown);
process.once("SIGINT", shutdown);
