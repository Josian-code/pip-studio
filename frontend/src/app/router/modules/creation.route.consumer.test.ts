// @vitest-environment jsdom
import { createApp, h, nextTick, provide } from "vue";
import { createPinia } from "pinia";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createMemoryHistory, createRouter, RouterView } from "vue-router";
import type { UserSessionPayload } from "@/features/user";
import { creationRoutes } from "./creation.route";

const ports = vi.hoisted(() => ({
  recoverLegacyCreation: vi.fn(),
  resolveLegacyArticleReview: vi.fn(),
  getLegacyContentSnapshot: vi.fn(),
  adoptLegacyContent: vi.fn(),
  recoverCreativeRequests: vi.fn(),
  adoptCreativeLegacySource: vi.fn(),
}));

vi.mock("@/features/content/creation/api/legacy-creation-recovery.api", () => ({
  recoverLegacyCreation: ports.recoverLegacyCreation,
  resolveLegacyArticleReview: ports.resolveLegacyArticleReview,
}));
vi.mock("@/features/content/creation/api/content-revision.api", () => ({
  getLegacyContentSnapshot: ports.getLegacyContentSnapshot,
  adoptLegacyContent: ports.adoptLegacyContent,
  archiveLegacyContentImage: vi.fn(),
  recoverLegacyContentImage: vi.fn(),
}));
vi.mock("@/features/content/creation/api/creative-recovery.api", () => ({
  recoverCreativeRequests: ports.recoverCreativeRequests,
}));
vi.mock("@/features/content/creation/api/creative-legacy-source.api", () => ({
  adoptCreativeLegacySource: ports.adoptCreativeLegacySource,
}));

type Mounted = {
  app: ReturnType<typeof createApp>;
  host: HTMLDivElement;
  router: ReturnType<typeof createRouter>;
  requests: Array<{ url: string; method: string }>;
  errors: unknown[];
};

const session: UserSessionPayload = {
  activeWorkspaceId: "11",
  authenticated: true,
  user: { id: "7" },
  permissions: ["content.read", "content.write", "material.read", "material.write"],
  activePlatformAccount: null,
  platformAccounts: [],
};

const legacySnapshot = {
  workspaceId: "11",
  contentItemId: "34",
  contentBodyId: "56",
  versionNo: 2,
  contentType: "article" as const,
  contentFormat: "markdown",
  sourceHash: "a".repeat(64),
  title: "历史原稿",
  summary: "历史摘要",
  markdown: "历史正文",
  html: "",
  caption: "",
  tagsJson: "[]",
  images: [],
  conversionHtml: "",
  cover: null,
};

const legacyImageSnapshot = {
  ...legacySnapshot,
  contentType: "image" as const,
  contentFormat: "imageGallery",
  title: "历史贴图",
  summary: "历史贴图配文",
  markdown: "",
  html: "",
  caption: "历史贴图配文",
  tagsJson: "[]",
};

const LEGACY_WRITE_PORTS = [
  "/content/brief",
  "/content/item/generate",
  "/content/revision",
  "/content/image-edit",
  "/execution/command",
  "/publish",
];

function responseData(data: unknown) {
  return new Response(JSON.stringify({ code: 200, data, message: "ok" }), {
    status: 200,
    headers: { "Content-Type": "application/json" },
  });
}

async function flushRouter() {
  for (let index = 0; index < 4; index += 1) {
    await Promise.resolve();
    await nextTick();
  }
  await new Promise<void>((resolve) => setTimeout(resolve, 0));
  await nextTick();
}

async function mountLegacyPath(path: string): Promise<Mounted> {
  const host = document.createElement("div");
  document.body.appendChild(host);
  const requests: Array<{ url: string; method: string }> = [];
  const errors: unknown[] = [];
  const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = String(input);
    requests.push({ url, method: init?.method ?? "GET" });
    if (url.includes("/content/brief/imageCanvases")) {
      return responseData({ options: [] });
    }
    return responseData({});
  });
  vi.stubGlobal("fetch", fetchMock);
  vi.stubGlobal("matchMedia", vi.fn(() => ({
    addEventListener: vi.fn(),
    matches: false,
    media: "",
    onchange: null,
    removeEventListener: vi.fn(),
  })));

  const router = createRouter({
    history: createMemoryHistory(),
    routes: creationRoutes,
  });
  const app = createApp({
    setup() {
      provide("shellSession", session);
      return () => h(RouterView);
    },
  });
  app.config.errorHandler = (error) => errors.push(error);
  app.use(createPinia());
  app.use(router);
  await router.push(path);
  await router.isReady();
  app.mount(host);
  await flushRouter();

  return { app, host, router, requests, errors };
}

function writeRequests(mounted: Mounted) {
  return mounted.requests.filter(({ url, method }) =>
    method !== "GET" && LEGACY_WRITE_PORTS.some((port) => url.includes(port)));
}

function clickButton(mounted: Mounted, text: string) {
  const button = [...mounted.host.querySelectorAll("button"), ...document.body.querySelectorAll("button")]
    .find((candidate) => candidate.textContent?.includes(text));
  expect(button).toBeDefined();
  button?.click();
}

afterEach(() => {
  document.body.innerHTML = "";
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("legacy creation routes consume their real target pages", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    ports.recoverLegacyCreation.mockResolvedValue({
      commandId: "19",
      commandType: "generateArticle",
      commandStatus: "unknown",
      jobs: [{ jobId: "18", status: "unknown", legacyArticleId: "91" }],
      hasMoreJobs: false,
      stickerPlan: null,
      stickerImage: null,
    });
    ports.resolveLegacyArticleReview.mockResolvedValue({ contentItemId: "34" });
    ports.getLegacyContentSnapshot.mockResolvedValue(legacySnapshot);
    ports.adoptLegacyContent.mockResolvedValue({
      workspaceId: "11",
      contentItemId: "71",
      version: "1",
      briefId: "72",
      contentType: "article",
      presentationSubtype: null,
      distributionIdentity: "legacy-71",
      working: null,
      frozenBodyId: null,
    });
    ports.recoverCreativeRequests.mockResolvedValue({ itemId: null, briefId: null, sourceJobId: null });
    ports.adoptCreativeLegacySource.mockResolvedValue({
      brief: { briefId: "81", version: "1" },
      sourceResolution: { jobId: "82" },
    });
  });

  it.each([
    {
      name: "recoverOriginalTask",
      query: "taskId=18&commandId=19",
      target: "/creation/legacy-recovery",
      heading: "历史创作任务核对",
    },
    {
      name: "migrateReviewedWork",
      query: "contentItemId=34&contentBodyId=56",
      target: "/creation/migrate",
      heading: "历史作品审阅",
    },
    {
      name: "adoptLegacySource",
      query: "sourceContentItemId=34&sourceBodyId=56",
      target: "/creation/legacy-source",
      heading: "从历史作品创作",
    },
    {
      name: "launchNewIntent",
      query: "sourceType=title&title=新的创作",
      target: "/creation",
      heading: "图文创作",
    },
    {
      name: "blocked",
      query: "taskId=18&taskId=19",
      target: "/creation/legacy-blocked",
      heading: "原创作链接待核对",
    },
  ])("mounts the real article target for $name without legacy write side effects", async ({
    query,
    target,
    heading,
  }) => {
    const mounted = await mountLegacyPath(`/articles/new?${query}`);
    try {
      expect(mounted.router.currentRoute.value.path).toBe(target);
      expect(mounted.host.querySelector("h1")?.textContent).toContain(heading);
      expect(mounted.errors).toEqual([]);
      expect(writeRequests(mounted)).toEqual([]);
    } finally {
      mounted.app.unmount();
    }
  }, 20_000);

  it.each([
    {
      name: "recoverOriginalTask",
      query: "taskId=18&commandId=19",
      target: "/creation/legacy-recovery",
      heading: "历史创作任务核对",
    },
    {
      name: "migrateReviewedWork",
      query: "contentItemId=34&contentBodyId=56",
      target: "/creation/migrate",
      heading: "历史作品审阅",
    },
    {
      name: "adoptLegacySource",
      query: "sourceContentItemId=34&sourceBodyId=56",
      target: "/creation/legacy-source",
      heading: "从历史作品创作",
    },
    {
      name: "launchNewIntent",
      query: "sourceType=title&title=新的图片创作",
      target: "/creation",
      heading: "图片创作",
    },
    {
      name: "blocked",
      query: "taskId=18&taskId=19",
      target: "/creation/legacy-blocked",
      heading: "原创作链接待核对",
    },
  ])("mounts the real sticker target for $name without legacy write side effects", async ({
    query,
    target,
    heading,
  }) => {
    const mounted = await mountLegacyPath(`/stickers/new?${query}`);
    try {
      expect(mounted.router.currentRoute.value.path).toBe(target);
      expect(mounted.host.querySelector("h1")?.textContent).toContain(heading);
      expect(mounted.errors).toEqual([]);
      expect(writeRequests(mounted)).toEqual([]);
    } finally {
      mounted.app.unmount();
    }
  });

  it("uses the same real target-page contract for the sticker route", async () => {
    const mounted = await mountLegacyPath("/stickers/new?sourceType=manual");
    try {
      expect(mounted.router.currentRoute.value.path).toBe("/creation");
      expect(mounted.host.querySelector("h1")?.textContent).toContain("图片创作");
      expect(mounted.host.textContent).not.toContain("贴图规划");
      expect(mounted.errors).toEqual([]);
      expect(writeRequests(mounted)).toEqual([]);
    } finally {
      mounted.app.unmount();
    }
  });

  it("lets the real recovery page perform only read recovery and legacy review", async () => {
    const mounted = await mountLegacyPath("/articles/new?taskId=18&commandId=19");
    try {
      expect(ports.recoverLegacyCreation).toHaveBeenCalledWith(
        { workspaceId: "11", commandId: "19", jobId: "18" },
        expect.any(AbortSignal),
      );
      clickButton(mounted, "审阅原稿");
      await flushRouter();
      expect(ports.resolveLegacyArticleReview).toHaveBeenCalledWith("11", "91", expect.any(AbortSignal));
      expect(mounted.router.currentRoute.value.path).toBe("/creation/migrate");
      expect(ports.adoptLegacyContent).not.toHaveBeenCalled();
      expect(writeRequests(mounted)).toEqual([]);
    } finally {
      mounted.app.unmount();
    }
  });

  it("lets the real sticker recovery page review its original work without creating a new plan", async () => {
    ports.recoverLegacyCreation.mockResolvedValueOnce({
      commandId: null,
      commandType: "generateSticker",
      commandStatus: "unknown",
      jobs: [],
      hasMoreJobs: false,
      stickerPlan: {
        contentItemId: "34",
        contentCandidatesAtLeast: 1,
        usageRecordsAtLeast: 1,
        executionPhase: "completed",
      },
      stickerImage: null,
    });
    const mounted = await mountLegacyPath("/stickers/new?taskId=18");
    try {
      expect(ports.recoverLegacyCreation).toHaveBeenCalledWith(
        { workspaceId: "11", jobId: "18" },
        expect.any(AbortSignal),
      );
      clickButton(mounted, "审阅原稿");
      await flushRouter();
      expect(mounted.router.currentRoute.value.path).toBe("/creation/migrate");
      expect(mounted.router.currentRoute.value.query).toMatchObject({
        workspaceId: "11",
        contentItemId: "34",
      });
      expect(ports.resolveLegacyArticleReview).not.toHaveBeenCalled();
      expect(ports.adoptLegacyContent).not.toHaveBeenCalled();
      expect(ports.adoptCreativeLegacySource).not.toHaveBeenCalled();
      expect(writeRequests(mounted)).toEqual([]);
    } finally {
      mounted.app.unmount();
    }
  });

  it("lets the real migration page adopt the reviewed work through its typed port", async () => {
    const mounted = await mountLegacyPath("/articles/new?contentItemId=34&contentBodyId=56");
    try {
      expect(ports.getLegacyContentSnapshot).toHaveBeenCalledWith(
        { workspaceId: "11", contentItemId: "34", contentBodyId: "56" },
        expect.any(AbortSignal),
      );
      clickButton(mounted, "审阅并采用");
      await flushRouter();
      clickButton(mounted, "采用到创作工作区");
      await flushRouter();
      expect(ports.adoptLegacyContent).toHaveBeenCalledOnce();
      expect(ports.adoptLegacyContent.mock.calls[0]?.[0]).toMatchObject({
        workspaceId: "11",
        sourceContentItemId: "34",
        sourceBodyId: "56",
        expectedSourceHash: "a".repeat(64),
      });
      expect(ports.adoptCreativeLegacySource).not.toHaveBeenCalled();
      expect(ports.recoverCreativeRequests).not.toHaveBeenCalled();
    } finally {
      mounted.app.unmount();
    }
  });

  it("lets the real sticker migration page adopt the reviewed gallery through its typed port", async () => {
    ports.getLegacyContentSnapshot.mockResolvedValueOnce(legacyImageSnapshot);
    const mounted = await mountLegacyPath("/stickers/new?contentItemId=34&contentBodyId=56");
    try {
      expect(ports.getLegacyContentSnapshot).toHaveBeenCalledWith(
        { workspaceId: "11", contentItemId: "34", contentBodyId: "56" },
        expect.any(AbortSignal),
      );
      clickButton(mounted, "审阅并采用");
      await flushRouter();
      clickButton(mounted, "采用到创作工作区");
      await flushRouter();
      expect(ports.adoptLegacyContent).toHaveBeenCalledOnce();
      expect(ports.adoptLegacyContent.mock.calls[0]?.[0]).toMatchObject({
        workspaceId: "11",
        sourceContentItemId: "34",
        sourceBodyId: "56",
        expectedSourceHash: "a".repeat(64),
        document: { contentType: "image", schemaVersion: 4 },
      });
      expect(ports.adoptCreativeLegacySource).not.toHaveBeenCalled();
      expect(ports.recoverCreativeRequests).not.toHaveBeenCalled();
      expect(writeRequests(mounted)).toEqual([]);
    } finally {
      mounted.app.unmount();
    }
  });

  it("lets the real source page adopt the reviewed source through its typed port", async () => {
    const mounted = await mountLegacyPath(
      "/articles/new?sourceContentItemId=34&sourceBodyId=56&contentType=article",
    );
    try {
      expect(ports.getLegacyContentSnapshot).toHaveBeenCalledWith(
        { workspaceId: "11", contentItemId: "34", contentBodyId: "56" },
        expect.any(AbortSignal),
      );
      clickButton(mounted, "审阅并继续创作");
      await flushRouter();
      clickButton(mounted, "采用资料");
      await flushRouter();
      expect(ports.adoptCreativeLegacySource).toHaveBeenCalledOnce();
      expect(ports.adoptCreativeLegacySource.mock.calls[0]?.[0]).toMatchObject({
        workspaceId: "11",
        sourceContentItemId: "34",
        sourceBodyId: "56",
        expectedSourceHash: "a".repeat(64),
        creationMode: "general",
        accountId: null,
        sceneKey: null,
        contentType: "article",
      });
      expect(ports.adoptLegacyContent).not.toHaveBeenCalled();
      expect(ports.recoverCreativeRequests).not.toHaveBeenCalled();
    } finally {
      mounted.app.unmount();
    }
  });

  it("lets the real sticker source page adopt the reviewed source through its typed port", async () => {
    ports.getLegacyContentSnapshot.mockResolvedValueOnce(legacyImageSnapshot);
    const mounted = await mountLegacyPath(
      "/stickers/new?sourceContentItemId=34&sourceBodyId=56&contentType=image",
    );
    try {
      expect(ports.getLegacyContentSnapshot).toHaveBeenCalledWith(
        { workspaceId: "11", contentItemId: "34", contentBodyId: "56" },
        expect.any(AbortSignal),
      );
      clickButton(mounted, "审阅并继续创作");
      await flushRouter();
      clickButton(mounted, "采用资料");
      await flushRouter();
      expect(ports.adoptCreativeLegacySource).toHaveBeenCalledOnce();
      expect(ports.adoptCreativeLegacySource.mock.calls[0]?.[0]).toMatchObject({
        workspaceId: "11",
        sourceContentItemId: "34",
        sourceBodyId: "56",
        expectedSourceHash: "a".repeat(64),
        creationMode: "general",
        accountId: null,
        sceneKey: null,
        contentType: "image",
        presentationSubtype: null,
      });
      expect(ports.adoptLegacyContent).not.toHaveBeenCalled();
      expect(ports.recoverCreativeRequests).not.toHaveBeenCalled();
      expect(writeRequests(mounted)).toEqual([]);
    } finally {
      mounted.app.unmount();
    }
  });

  it("keeps the real unified creation page free of legacy writes", async () => {
    const mounted = await mountLegacyPath("/articles/new?sourceType=title&title=新的创作");
    try {
      expect(mounted.router.currentRoute.value.path).toBe("/creation");
      await flushRouter();
      expect(ports.adoptLegacyContent).not.toHaveBeenCalled();
      expect(ports.adoptCreativeLegacySource).not.toHaveBeenCalled();
      expect(ports.recoverCreativeRequests).not.toHaveBeenCalled();
      expect(writeRequests(mounted)).toEqual([]);
    } finally {
      mounted.app.unmount();
    }
  });

  it("keeps the real blocked page free of business writes", async () => {
    const mounted = await mountLegacyPath("/articles/new?taskId=18&taskId=19");
    try {
      expect(mounted.router.currentRoute.value.path).toBe("/creation/legacy-blocked");
      expect(mounted.host.querySelector("h1")?.textContent).toContain("原创作链接待核对");
      expect(ports.recoverLegacyCreation).not.toHaveBeenCalled();
      expect(ports.adoptLegacyContent).not.toHaveBeenCalled();
      expect(ports.adoptCreativeLegacySource).not.toHaveBeenCalled();
      expect(writeRequests(mounted)).toEqual([]);
    } finally {
      mounted.app.unmount();
    }
  });

  it("keeps the sticker blocked page free of business writes", async () => {
    const mounted = await mountLegacyPath("/stickers/new?taskId=18&taskId=19");
    try {
      expect(mounted.router.currentRoute.value.path).toBe("/creation/legacy-blocked");
      expect(mounted.host.querySelector("h1")?.textContent).toContain("原创作链接待核对");
      expect(ports.recoverLegacyCreation).not.toHaveBeenCalled();
      expect(ports.adoptLegacyContent).not.toHaveBeenCalled();
      expect(ports.adoptCreativeLegacySource).not.toHaveBeenCalled();
      expect(writeRequests(mounted)).toEqual([]);
    } finally {
      mounted.app.unmount();
    }
  });
});
