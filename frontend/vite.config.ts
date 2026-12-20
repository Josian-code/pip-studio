import { fileURLToPath, URL } from "node:url";
import { cp, mkdir, readFile, writeFile } from "node:fs/promises";
import { createZipBlob } from "./src/shared/lib/zip";
import path from "node:path";
import { defineConfig, loadEnv, type Plugin, type ProxyOptions, type ViteDevServer } from "vite";
import type { PreRenderedAsset } from "rollup";
import vue from "@vitejs/plugin-vue";
import { API_PROXY_PREFIXES } from "./src/shared/config/api-prefixes";

const frontendRoot = fileURLToPath(new URL(".", import.meta.url));
const publicRoot = path.resolve(frontendRoot, "public");

function studioManualChunks(id: string) {
  const normalizedId = id.replace(/\\/g, "/");

  if (normalizedId.includes("/node_modules/@tiptap/") || normalizedId.includes("/node_modules/prosemirror-")) {
    return "vendor-editor-prosemirror";
  }

  if (normalizedId.includes("/node_modules/gsap/")) {
    return "vendor-motion";
  }

  if (
    normalizedId.includes("/node_modules/vue/") ||
    normalizedId.includes("/node_modules/vue-router/") ||
    normalizedId.includes("/node_modules/pinia/")
  ) {
    return "vendor-vue";
  }

  return undefined;
}

function normalizeAssetName(assetInfo: PreRenderedAsset) {
  const sourceName = assetInfo.names?.[0] || assetInfo.originalFileNames?.[0] || "asset";
  return sourceName.replace(/\\/g, "/");
}

function studioAssetFileNames(assetInfo: PreRenderedAsset) {
  const assetName = normalizeAssetName(assetInfo);
  const extension = assetName.split(".").pop()?.toLowerCase() || "";

  if (extension === "css") {
    return "assets/css/[name]-[hash][extname]";
  }

  if (["woff", "woff2", "ttf", "otf", "eot"].includes(extension)) {
    return "assets/fonts/[name]-[hash][extname]";
  }

  if (/\.(png|jpe?g|webp|gif|avif|svg|ico)$/i.test(assetName)) {
    return "assets/images/[name]-[hash][extname]";
  }

  return "assets/misc/[name]-[hash][extname]";
}

const DEFAULT_BACKEND_DEV_TARGET = "http://127.0.0.1:9999";
const DEFAULT_OBJECT_STORAGE_DEV_TARGET = "http://127.0.0.1:19000";
const DEFAULT_ADMIN_DEV_TARGET = "http://127.0.0.1:5666";

function createProxyOptions(target: string, ws = false) {
  return {
    target,
    changeOrigin: true,
    ws,
  } satisfies ProxyOptions;
}

function normalizeProxyTarget(value: string | undefined, fallback: string) {
  return (value || fallback).trim() || fallback;
}

function normalizeAppBase(value: string | undefined, fallback = "/pip/") {
  const rawValue = (value || fallback).trim() || fallback;
  if (/^https?:\/\//i.test(rawValue)) return rawValue.endsWith("/") ? rawValue : `${rawValue}/`;
  if (rawValue === "/") return "/";
  return `/${rawValue.replace(/^\/+|\/+$/g, "")}/`;
}

function createDevProxy(
  base: string,
  backendTarget: string,
  objectStorageTarget: string,
  adminDevBase: string,
  adminDevTarget: string,
) {
  const contextPath = base === "/" || /^https?:\/\//i.test(base) ? "" : base.replace(/\/+$/, "");
  const backendProxy = createProxyOptions(backendTarget);
  const entries = API_PROXY_PREFIXES.flatMap((prefix) => {
    const prefixedPath = contextPath ? `${contextPath}${prefix}` : prefix;
    const paths = prefixedPath === prefix ? [prefix] : [prefix, prefixedPath];
    return paths.map((apiPath) => [
      `^${apiPath.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")}(?:/|\\?|$)`,
      backendProxy,
    ]);
  });
  return {
    [adminDevBase.replace(/\/+$/, "")]: createProxyOptions(adminDevTarget, true),
    "/pip-studio": createProxyOptions(objectStorageTarget),
    ...Object.fromEntries(entries),
  };
}

const publisherAsset = "assets/connector/pip-publisher.zip";

// 开发下载和部署产物使用同一白名单，避免打包测试、配置或本地文件。
async function publisherArchive() {
  const files = ["manifest.json", "popup.html", "popup.css", "popup.js", "editor.js", "destinations.json", "icon.png"];
  const archive = await createZipBlob(await Promise.all(files.map(async (name) => {
    const source = name === "destinations.json" ? "src/shared/config/publish-destinations.json"
      : "publish-helper/" + name;
    return { path: name, data: await readFile(path.join(frontendRoot, source)), lastModified: new Date(2026, 0, 1) };
  })));
  return Buffer.from(await archive.arrayBuffer());
}

function studioPublicAssetsPlugin() {
  return {
    name: "studio-public-assets",
    apply: "build" as const,
    async writeBundle() {
      const distRoot = path.resolve(frontendRoot, "dist");
      await mkdir(path.dirname(path.join(distRoot, publisherAsset)), { recursive: true });
      await writeFile(path.join(distRoot, publisherAsset), await publisherArchive());
      await cp(path.join(publicRoot, "connector/pip-connector.mjs"), path.join(distRoot, "assets/connector/pip-connector.mjs"));
      await cp(path.join(publicRoot, "brand-assets/pip-brand-icon.png"), path.join(distRoot, "assets/images/brand-assets/pip-brand-icon.png"), {
        force: true,
      });
      await cp(path.join(publicRoot, "portal-assets"), path.join(distRoot, "assets/images/portal-assets"), {
        force: true,
        recursive: true,
      });
      await cp(path.join(publicRoot, "platform-logos"), path.join(distRoot, "assets/images/platform-logos"), {
        force: true,
        recursive: true,
      });
      await cp(path.join(publicRoot, "model-provider-logos"), path.join(distRoot, "assets/images/model-provider-logos"), {
        force: true,
        recursive: true,
      });
      await cp(path.join(publicRoot, "work-cover-presets"), path.join(distRoot, "assets/images/work-cover-presets"), {
        force: true,
        recursive: true,
      });
      await cp(path.join(publicRoot, "account-assets"), path.join(distRoot, "assets/images/account-assets"), {
        force: true,
        recursive: true,
      });
      await cp(path.join(publicRoot, "ai-tool-logos"), path.join(distRoot, "assets/images/ai-tool-logos"), {
        force: true,
        recursive: true,
      });
    },
  };
}

function studioDevPublicAssetsPlugin(base: string): Plugin {
  const basePath = base === "/" || /^https?:\/\//i.test(base) ? "" : base.replace(/\/+$/, "");
  const imageAliases = [
    ["/assets/connector/", "/connector/"],
    ["/assets/images/brand-assets/", "/brand-assets/"],
    ["/assets/images/portal-assets/", "/portal-assets/"],
    ["/assets/images/platform-logos/", "/platform-logos/"],
    ["/assets/images/model-provider-logos/", "/model-provider-logos/"],
    ["/assets/images/work-cover-presets/", "/work-cover-presets/"],
    ["/assets/images/account-assets/", "/account-assets/"],
    ["/assets/images/ai-tool-logos/", "/ai-tool-logos/"],
  ] as const;
  const aliases = basePath
    ? imageAliases.flatMap(
        ([source, target]) => [[`${basePath}${source}`, `${basePath}${target}`], [source, target]] as const,
      )
    : imageAliases;

  return {
    name: "studio-dev-public-assets",
    apply: "serve",
    configureServer(server: ViteDevServer) {
      server.middlewares.use((request, response, next) => {
        const pathname = request.url?.split("?")[0];
        if (pathname !== "/" + publisherAsset && pathname !== basePath + "/" + publisherAsset) return next();
        publisherArchive().then((bytes) => {
          response.setHeader("Content-Type", "application/zip");
          response.setHeader("Content-Disposition", 'attachment; filename="pip-publisher.zip"');
          response.end(bytes);
        }).catch(next);
      });
      server.middlewares.use((request, _response, next) => {
        const url = request.url || "";
        const alias = aliases.find(([prefix]) => url.startsWith(prefix));
        if (alias) {
          request.url = `${alias[1]}${url.slice(alias[0].length)}`;
        }
        next();
      });
    },
  };
}

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), "");
  const base = normalizeAppBase(env["VITE_PUBLIC_PATH"] || env["VITE_BASE_PATH"]);
  const backendTarget = normalizeProxyTarget(env["VITE_DEV_BACKEND_TARGET"], DEFAULT_BACKEND_DEV_TARGET);
  const objectStorageTarget = normalizeProxyTarget(env["VITE_DEV_OBJECT_STORAGE_TARGET"], DEFAULT_OBJECT_STORAGE_DEV_TARGET);
  const adminDevTarget = normalizeProxyTarget(env["VITE_ADMIN_DEV_TARGET"], DEFAULT_ADMIN_DEV_TARGET);
  const adminDevBase = normalizeAppBase(env["VITE_ADMIN_DEV_BASE_PATH"], `${base}admin-dev/`);

  if (/^https?:\/\//i.test(adminDevBase)) {
    throw new Error("VITE_ADMIN_DEV_BASE_PATH 必须是同源路径，不能配置为完整 URL。");
  }

  return {
    base,
    plugins: [vue(), studioDevPublicAssetsPlugin(base), studioPublicAssetsPlugin()],
    resolve: {
      alias: {
        "@": fileURLToPath(new URL("./src", import.meta.url)),
      },
    },
    server: {
      proxy: createDevProxy(base, backendTarget, objectStorageTarget, adminDevBase, adminDevTarget),
    },
    build: {
      outDir: "dist",
      emptyOutDir: true,
      copyPublicDir: false,
      assetsDir: "assets",
      chunkSizeWarningLimit: 850,
      rollupOptions: {
        output: {
          assetFileNames: studioAssetFileNames,
          chunkFileNames: "assets/js/[name]-[hash].js",
          entryFileNames: "assets/js/[name]-[hash].js",
          manualChunks: studioManualChunks,
        },
      },
    },
  };
});
