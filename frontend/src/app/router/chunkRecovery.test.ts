import { afterEach, describe, expect, it, vi } from "vitest";
import type { Router } from "vue-router";

import {
  appEntryAssetFromHtml,
  cleanupRouterChunkRecovery,
  isRouteChunkLoadError,
  setupRouterChunkRecovery,
} from "./chunkRecovery";

type RouterErrorHandler = Parameters<Router["onError"]>[0];
type RouterAfterHandler = Parameters<Router["afterEach"]>[0];

function createRouterStub() {
  let errorHandler: RouterErrorHandler | null = null;
  let afterHandler: RouterAfterHandler | null = null;
  const router = {
    afterEach: vi.fn((handler: RouterAfterHandler) => {
      afterHandler = handler;
      return vi.fn();
    }),
    beforeEach: vi.fn(),
    onError: vi.fn((handler: RouterErrorHandler) => {
      errorHandler = handler;
      return vi.fn();
    }),
  } as unknown as Router;

  return {
    after: () => {
      if (!afterHandler) throw new Error("afterEach handler was not installed");
      return afterHandler;
    },
    error: () => {
      if (!errorHandler) throw new Error("error handler was not installed");
      return errorHandler;
    },
    router,
  };
}

function route(fullPath: string) {
  return { fullPath } as Parameters<RouterErrorHandler>[1];
}

describe("router chunk recovery", () => {
  afterEach(() => {
    cleanupRouterChunkRecovery();
  });

  it("recognizes dynamic import failures", () => {
    expect(isRouteChunkLoadError(new Error("Failed to fetch dynamically imported module"))).toBe(true);
    expect(isRouteChunkLoadError(new Error("Load failed"))).toBe(true);
    expect(isRouteChunkLoadError(new Error("ordinary request failed"))).toBe(false);
  });

  it("extracts the deployed entry asset from index HTML", () => {
    expect(
      appEntryAssetFromHtml('<script type="module" crossorigin src="/pip/assets/js/index-CDisqEwM.js"></script>')
    ).toBe("assets/js/index-CDisqEwM.js");
    expect(appEntryAssetFromHtml("<main>missing entry</main>")).toBe("");
  });

  it("does not register a blocking navigation guard", async () => {
    const { router } = createRouterStub();
    const reload = vi.fn();
    const removeItem = vi.fn();
    setupRouterChunkRecovery(router, {
      currentEntry: () => "assets/js/index-current.js",
      fetchIndex: async () => '<script type="module" src="/pip/assets/js/index-current.js"></script>',
      reload,
      storage: {
        getItem: () => null,
        removeItem,
        setItem: vi.fn(),
      },
    });

    expect(router.beforeEach).not.toHaveBeenCalled();
    await vi.waitFor(() => expect(removeItem).toHaveBeenCalledWith("pip-studio:app-build-recovery"));
    expect(reload).not.toHaveBeenCalled();
  });

  it("does not block navigation while the entry check is pending", async () => {
    const { router } = createRouterStub();
    let resolveIndex: ((html: string) => void) | undefined;
    const fetchIndex = () =>
      new Promise<string>((resolve) => {
        resolveIndex = resolve;
      });

    setupRouterChunkRecovery(router, {
      currentEntry: () => "assets/js/index-current.js",
      fetchIndex,
      storage: {
        getItem: () => null,
        removeItem: vi.fn(),
        setItem: vi.fn(),
      },
    });

    expect(router.beforeEach).not.toHaveBeenCalled();
    resolveIndex?.('<script type="module" src="/pip/assets/js/index-current.js"></script>');
    await Promise.resolve();
  });

  it("reloads once when the browser entry is older than the deployed entry", async () => {
    const { router } = createRouterStub();
    const reload = vi.fn();
    const storage = new Map<string, string>();
    setupRouterChunkRecovery(router, {
      currentEntry: () => "assets/js/index-old.js",
      fetchIndex: async () => '<script type="module" src="/pip/assets/js/index-current.js"></script>',
      reload,
      storage: {
        getItem: (key) => storage.get(key) || null,
        removeItem: (key) => storage.delete(key),
        setItem: (key, value) => storage.set(key, value),
      },
    });

    await vi.waitFor(() => expect(reload).toHaveBeenCalledTimes(1));
    expect(reload).toHaveBeenCalledTimes(1);
    expect(reload).toHaveBeenCalledWith("assets/js/index-current.js");
  });

  it("reloads once when an old route chunk no longer exists", () => {
    const { error, router } = createRouterStub();
    const reload = vi.fn();
    const storage = new Map<string, string>();
    setupRouterChunkRecovery(router, {
      reload,
      storage: {
        getItem: (key) => storage.get(key) || null,
        removeItem: (key) => storage.delete(key),
        setItem: (key, value) => storage.set(key, value),
      },
    });

    error()(new Error("Failed to fetch dynamically imported module"), route("/drafts"), route("/dashboard"));
    error()(new Error("Failed to fetch dynamically imported module"), route("/drafts"), route("/dashboard"));

    expect(reload).toHaveBeenCalledTimes(1);
  });

  it("clears the recovery marker after navigation succeeds", () => {
    const { after, error, router } = createRouterStub();
    const reload = vi.fn();
    const removeItem = vi.fn();
    setupRouterChunkRecovery(router, {
      reload,
      storage: {
        getItem: () => null,
        removeItem,
        setItem: vi.fn(),
      },
    });

    after()(route("/settings?section=models"), route("/dashboard"), undefined);
    error()(new Error("ordinary request failed"), route("/settings?section=models"), route("/dashboard"));

    expect(removeItem).toHaveBeenCalledWith("pip-studio:route-chunk-recovery:/settings?section=models");
    expect(reload).not.toHaveBeenCalled();
  });
});
