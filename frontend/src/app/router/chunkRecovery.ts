import type { RouteLocationNormalized, Router } from "vue-router";

import { APP_BASE_URL } from "@/shared/config";
import {
  getStudioSessionStorageItem,
  isStudioSessionStorageAvailable,
  removeStudioSessionStorageItem,
  setStudioSessionStorageItem,
} from "@/shared/lib/storage";

const CHUNK_RECOVERY_STORAGE_PREFIX = "pip-studio:route-chunk-recovery:";
const BUILD_RECOVERY_STORAGE_KEY = "pip-studio:app-build-recovery";
const BUILD_RELOAD_QUERY_KEY = "_pip_build";

type ChunkRecoveryStorage = Pick<Storage, "getItem" | "removeItem" | "setItem">;

type ChunkRecoveryOptions = {
  currentEntry?: (() => string) | undefined;
  fetchIndex?: (() => Promise<string>) | undefined;
  reload?: ((targetEntry?: string) => void) | undefined;
  storage?: ChunkRecoveryStorage | undefined;
};

let chunkRecoveryCleanup: (() => void) | null = null;
let chunkRecoveryInstalled = false;

function errorMessage(error: unknown): string {
  return error instanceof Error ? error.message : String(error || "");
}

function recoveryKey(fullPath: string): string {
  return `${CHUNK_RECOVERY_STORAGE_PREFIX}${fullPath || "/"}`;
}

function entryAsset(value: string): string {
  return value.match(/assets\/js\/index-[A-Za-z0-9_-]+\.js/)?.[0] || "";
}

function browserCurrentEntry(): string {
  if (typeof document === "undefined") return "";
  for (const script of Array.from(document.scripts)) {
    const asset = entryAsset(script.src || "");
    if (asset) return asset;
  }
  return "";
}

async function fetchCurrentIndex(): Promise<string> {
  const response = await fetch(APP_BASE_URL, {
    cache: "no-store",
    headers: {
      Accept: "text/html",
      "Cache-Control": "no-cache",
    },
  });
  if (!response.ok) {
    throw new Error(`应用入口检查失败（${response.status}）`);
  }
  return response.text();
}

function reloadApplication(targetEntry = ""): void {
  const url = new URL(window.location.href);
  url.searchParams.set(BUILD_RELOAD_QUERY_KEY, targetEntry || String(Date.now()));
  window.location.replace(url.toString());
}

function clearBuildReloadQuery(): void {
  if (typeof window === "undefined") return;
  const url = new URL(window.location.href);
  if (!url.searchParams.has(BUILD_RELOAD_QUERY_KEY)) return;
  url.searchParams.delete(BUILD_RELOAD_QUERY_KEY);
  window.history.replaceState(window.history.state, "", url.toString());
}

function browserStorage(): ChunkRecoveryStorage | undefined {
  if (!isStudioSessionStorageAvailable()) return undefined;
  return {
    getItem: (key) => getStudioSessionStorageItem(key) || null,
    removeItem: removeStudioSessionStorageItem,
    setItem: setStudioSessionStorageItem,
  };
}

function storageValue(storage: ChunkRecoveryStorage | undefined, key: string): string {
  try {
    return storage?.getItem(key) || "";
  } catch {
    return "";
  }
}

function setStorageValue(storage: ChunkRecoveryStorage | undefined, key: string, value: string): void {
  try {
    storage?.setItem(key, value);
  } catch {
    // 浏览器禁用会话存储时仍允许直接刷新恢复。
  }
}

function removeStorageValue(storage: ChunkRecoveryStorage | undefined, key: string): void {
  try {
    storage?.removeItem(key);
  } catch {
    // 清理失败不影响正常路由。
  }
}

/**
 * 判断错误是否来自部署后失效的路由懒加载资源。
 */
export function isRouteChunkLoadError(error: unknown): boolean {
  return /chunkloaderror|dynamically imported module|importing a module script failed|loading chunk|unable to preload css|^load failed$/i.test(
    errorMessage(error).trim()
  );
}

/**
 * 从入口 HTML 中提取当前主包资源。
 */
export function appEntryAssetFromHtml(html: string): string {
  return entryAsset(html);
}

/**
 * 安装路由懒加载和部署版本恢复。旧页面只自动刷新一次并保留当前 hash 路由。
 */
export function setupRouterChunkRecovery(router: Router, options: ChunkRecoveryOptions = {}): Router {
  if (chunkRecoveryInstalled) return router;
  chunkRecoveryInstalled = true;

  const storage = options.storage || browserStorage();
  const currentEntry = options.currentEntry || browserCurrentEntry;
  const fetchIndex = options.fetchIndex || fetchCurrentIndex;
  const reload = options.reload || reloadApplication;
  let disposed = false;

  async function checkDeployedEntry() {
    const activeEntry = currentEntry();
    if (!activeEntry) return;

    try {
      const deployedEntry = appEntryAssetFromHtml(await fetchIndex());
      if (disposed) return;

      if (!deployedEntry || deployedEntry === activeEntry) {
        removeStorageValue(storage, BUILD_RECOVERY_STORAGE_KEY);
        clearBuildReloadQuery();
        return;
      }

      if (storageValue(storage, BUILD_RECOVERY_STORAGE_KEY) === deployedEntry) {
        return;
      }

      setStorageValue(storage, BUILD_RECOVERY_STORAGE_KEY, deployedEntry);
      reload(deployedEntry);
    } catch {
      // 入口检查失败不影响当前页面和菜单导航，懒加载失败仍由 onError 兜底。
    }
  }

  // 版本检查只在应用启动后后台执行，不能阻塞任何一次路由导航。
  void checkDeployedEntry();

  const removeErrorHandler = router.onError((error, to) => {
    if (!isRouteChunkLoadError(error)) return;

    const key = recoveryKey(to.fullPath);
    if (storageValue(storage, key)) {
      removeStorageValue(storage, key);
      return;
    }

    setStorageValue(storage, key, "1");
    reload();
  });
  const removeAfterEach = router.afterEach((to: RouteLocationNormalized) => {
    removeStorageValue(storage, recoveryKey(to.fullPath));
  });

  chunkRecoveryCleanup = () => {
    disposed = true;
    removeErrorHandler();
    removeAfterEach();
  };
  return router;
}

export function cleanupRouterChunkRecovery(): void {
  chunkRecoveryCleanup?.();
  chunkRecoveryCleanup = null;
  chunkRecoveryInstalled = false;
}
