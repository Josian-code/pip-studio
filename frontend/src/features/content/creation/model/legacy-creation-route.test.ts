import { createMemoryHistory, createRouter } from "vue-router";
import { describe, expect, it } from "vitest";
import {
  legacyContentMigrationRoute,
  legacyExpandedHotspotCreationRoute,
  legacyHotspotCreationRoute,
  legacyLinkCreationRoute,
  legacyManualCreationRoute,
  legacyTitleCreationRoute,
  resolveLegacyCreationRoute,
} from "./legacy-creation-route";
import { readCreationLaunchPreset } from "./creation-launch";
import { creationRoutes } from "@/app/router/modules/creation.route";

describe("single legacy creation decision", () => {
  it.each(["article", "image"] as const)("routes a blank %s intent without opening the old creator", (type) => {
    expect(resolveLegacyCreationRoute({}, type)).toEqual({ kind: "launchNewIntent", location: {
      path: "/creation", query: { launchMode: "general", launchMethod: "independent",
        launchContentType: type }, replace: true,
    } });
  });

  it("keeps an original job and command ahead of a link without creating a new intent", () => {
    expect(resolveLegacyCreationRoute({ sourceType: "link", sourceUrl: "https://example.com/a",
      taskId: "18", commandId: "19" }, "article")).toEqual({ kind: "recoverOriginalTask", location: {
      path: "/creation/legacy-recovery", query: { legacyOrigin: "article", taskId: "18", commandId: "19" },
      replace: true,
    } });
  });

  it("keeps the original task ahead of both work and source identities", () => {
    expect(resolveLegacyCreationRoute({ taskId: "18", contentItemId: "34", sourceContentItemId: "56" }, "image"))
      .toMatchObject({ kind: "recoverOriginalTask", location: { path: "/creation/legacy-recovery",
        query: { taskId: "18", legacyOrigin: "image" } } });
  });

  it("separates an old work from the same work selected as a new source", () => {
    expect(resolveLegacyCreationRoute({ contentItemId: "34", contentBodyId: "56" }, "article"))
      .toEqual({ kind: "migrateReviewedWork", location: {
        path: "/creation/migrate", query: { contentItemId: "34", contentBodyId: "56" }, replace: true,
      } });
    expect(resolveLegacyCreationRoute({ sourceContentItemId: "34", sourceBodyId: "56",
      expectedSourceHash: "a".repeat(64) }, "image"))
      .toEqual({ kind: "adoptLegacySource", location: {
        path: "/creation/legacy-source", query: { sourceContentItemId: "34", sourceBodyId: "56",
          expectedSourceHash: "a".repeat(64), contentType: "image" }, replace: true,
      } });
  });

  it.each([
    { sourceType: "title", title: "故事", taskId: ["18", "19"] },
    { taskId: "0", sourceUrl: "https://example.com/a" },
    { sourceContentItemId: "34", contentItemId: "35" },
    { sourceContentItemId: "34", sourceType: "hotspot", hotspotId: "12" },
    { contentBodyId: "56" },
    { sourceBodyId: "56" },
    { workspaceId: "12", unknownExecutionKey: "17" },
    { sourceType: "title", title: "故事", commandId: "9223372036854775808" },
  ])("blocks an ambiguous or invalid identity rather than falling back to old writing: %j", (query) => {
    expect(resolveLegacyCreationRoute(query, "article").kind).toBe("blocked");
  });

  it("preserves safe title intent and chooses image for a blank image creator", () => {
    expect(resolveLegacyCreationRoute({ sourceType: "title", title: "画一张日落图" }, "image"))
      .toMatchObject({ kind: "launchNewIntent", location: { path: "/creation",
        query: { launchContentType: "image", launchIntent: "画一张日落图" } } });
    expect(resolveLegacyCreationRoute({ sourceType: "manual" }, "image"))
      .toMatchObject({ kind: "launchNewIntent", location: { path: "/creation",
        query: { launchContentType: "image", launchMethod: "independent" } } });
  });
});

describe("both registered legacy /new route consumers", () => {
  it.each([
    ["/articles/new", "article"], ["/stickers/new", "image"],
  ] as const)("applies the single decision at %s, without mounting an old paid creator", (path, type) => {
    const route = creationRoutes.find((item) => item.path === path);
    expect(route && "beforeEnter" in route).toBeTruthy();
    if (!route || !("beforeEnter" in route)) throw new Error("Missing legacy route guard");
    const cases: Array<[Record<string, unknown>, string]> = [
      [{ taskId: "18", sourceType: "link", sourceUrl: "https://example.com/a" }, "/creation/legacy-recovery"],
      [{ contentItemId: "34", contentBodyId: "56" }, "/creation/migrate"],
      [{ sourceContentItemId: "34", sourceBodyId: "56" }, "/creation/legacy-source"],
      [{ sourceType: "title", title: "新的创作" }, "/creation"],
      [{ taskId: ["18", "19"] }, "/creation/legacy-blocked"],
    ];
    for (const [query, expected] of cases) {
      const result = route.beforeEnter({ query });
      expect(result.path).toBe(expected);
      if (expected === "/creation") expect(result.query).toMatchObject({ launchContentType: type });
      if (expected === "/creation/legacy-recovery") expect(result.query).toMatchObject({ taskId: "18" });
      if (expected === "/creation/legacy-source") expect(result.query).toMatchObject({ contentType: type });
    }
  });

  it.each([
    ["/articles/new", "article"],
    ["/stickers/new", "image"],
  ] as const)("runs the real router guard for %s before resolving a page", async (path, type) => {
    const router = createRouter({
      history: createMemoryHistory(),
      routes: creationRoutes,
    });
    const cases: Array<[Record<string, unknown>, string]> = [
      [{ taskId: "18" }, "/creation/legacy-recovery"],
      [{ contentItemId: "34", contentBodyId: "56" }, "/creation/migrate"],
      [{ sourceContentItemId: "34", sourceBodyId: "56" }, "/creation/legacy-source"],
      [{ sourceType: "manual" }, "/creation"],
      [{ taskId: ["18", "19"] }, "/creation/legacy-blocked"],
    ];
    for (const [query, expectedPath] of cases) {
      await router.push({ path, query: query as Record<string, string> });
      expect(router.currentRoute.value.path).toBe(expectedPath);
      if (expectedPath === "/creation") {
        expect(router.currentRoute.value.query["launchContentType"]).toBe(type);
      }
      await router.replace({ path: "/creation" });
    }
  }, 20_000);
});

describe("legacyContentMigrationRoute", () => {
  it("routes a pure item id to server review in the current workspace", () => {
    expect(legacyContentMigrationRoute({ contentItemId: "34" })).toEqual({
      path: "/creation/migrate",
      query: { contentItemId: "34" },
      replace: true,
    });
    expect(legacyContentMigrationRoute({ contentItemId: "34", contentBodyId: "56" })?.query)
      .toEqual({ contentItemId: "34", contentBodyId: "56" });
  });

  it("routes an explicitly scoped legacy work to review", () => {
    expect(legacyContentMigrationRoute({ workspaceId: "12", contentItemId: "34" })).toEqual({
      path: "/creation/migrate",
      query: { workspaceId: "12", contentItemId: "34" },
      replace: true,
    });
    expect(legacyContentMigrationRoute({
      workspaceId: "12", contentItemId: "34", contentBodyId: "56",
    })?.query).toEqual({ workspaceId: "12", contentItemId: "34", contentBodyId: "56" });
  });

  it("leaves mixed or unresolved legacy links on their original route", () => {
    for (const query of [
      { contentBodyId: "56" },
      { workspaceId: "", contentItemId: "34" },
      { workspaceId: ["12", "13"], contentItemId: "34" },
      { contentItemId: "34", commandId: "78" },
      { workspaceId: "12", contentItemId: "34", commandId: "78" },
      { workspaceId: "12", contentItemId: "34", sourceType: "hotspot" },
      { workspaceId: "12", contentItemId: "34", unknown: "value" },
      { workspaceId: "12", contentItemId: "34", contentBodyId: ["56", "57"] },
      { workspaceId: "12", contentItemId: "9223372036854775808" },
    ]) expect(legacyContentMigrationRoute(query)).toBeNull();
  });
});

describe("legacyTitleCreationRoute", () => {
  it("preserves an article title as editable independent intent", () => {
    const route = legacyTitleCreationRoute({
      workspaceId: "12", sourceType: "title", title: "我想写的故事",
    }, "article");
    expect(route?.query).toEqual({
      workspaceId: "12", launchMode: "general", launchMethod: "independent",
      launchContentType: "article", launchIntent: "我想写的故事",
    });
    expect(readCreationLaunchPreset(route!.query)?.intent).toBe("我想写的故事");
  });

  it("preserves image title and points without treating them as a verified source", () => {
    const route = legacyTitleCreationRoute({
      sourceType: "title", title: "春天的海报", keyPoints: "清新、竖版",
    }, "image");
    expect(readCreationLaunchPreset(route!.query)).toMatchObject({
      mode: "general", method: "independent", contentType: "image",
      intent: "春天的海报", notes: "清新、竖版",
    });
    expect(legacyTitleCreationRoute({ sourceType: "title", keyPoints: "一组清新图片" }, "image")?.query)
      .toMatchObject({ launchIntent: "一组清新图片" });
  });

  it("preserves image-only legacy title and keyword aliases", () => {
    const route = legacyTitleCreationRoute({
      sourceType: "title", hotspot: "海边日落", keywords: "暖色、方图",
    }, "image");
    expect(readCreationLaunchPreset(route!.query)).toMatchObject({
      mode: "general", method: "independent", contentType: "image",
      intent: "海边日落", notes: "暖色、方图",
    });
    expect(legacyTitleCreationRoute({ sourceType: "title", hotspot: "海边日落" }, "article"))
      .toBeNull();
  });

  it("leaves mixed, overlong and unrecognized title inputs on the original page", () => {
    for (const query of [
      { sourceType: "title", title: "文章", keyPoints: "旧文章页不消费这个字段" },
      { sourceType: "title", title: "文章", summary: "正文" },
      { sourceType: "title", title: "文章", commandId: "12" },
      { sourceType: "title", title: "文章", contentItemId: "34" },
      { sourceType: "title", title: "x".repeat(8001) },
      { sourceType: "title", title: ["文章", "其他"] },
    ]) expect(legacyTitleCreationRoute(query, "article")).toBeNull();
    for (const query of [
      { sourceType: "title", title: "甲", hotspot: "乙" },
      { sourceType: "title", keyPoints: "甲", keywords: "乙" },
      { sourceType: "title", hotspot: "海报", commandId: "12" },
      { sourceType: "title", keywords: "a".repeat(8001) },
      { sourceType: "title", hotspot: ["甲", "乙"] },
    ]) expect(legacyTitleCreationRoute(query, "image")).toBeNull();
    expect(legacyTitleCreationRoute({ sourceType: "title", title: " " }, "image")).toBeNull();
  });
});

describe("legacyLinkCreationRoute", () => {
  it.each(["article", "image"] as const)("prefills %s without starting any work", (contentType) => {
    const route = legacyLinkCreationRoute({
      workspaceId: "12", sourceType: "link", sourceUrl: "https://example.com/story?x=1", title: "用户写的标题",
    }, contentType);
    expect(route).toEqual({
      path: "/creation",
      query: {
        workspaceId: "12",
        launchMode: "general",
        launchMethod: "replica",
        launchContentType: contentType,
        launchSourceUrl: "https://example.com/story?x=1",
        launchSourceLabel: "用户写的标题",
      },
      replace: true,
    });
    expect(readCreationLaunchPreset(route!.query)).toMatchObject({
      mode: "general", method: "replica", contentType,
      source: { kind: "link", url: "https://example.com/story?x=1", label: "用户写的标题" },
    });
  });

  it("uses the current session workspace when the old link had no explicit workspace", () => {
    expect(legacyLinkCreationRoute({ sourceType: "link", sourceUrl: "http://example.org/a" }, "article")?.query)
      .toEqual({
        launchMode: "general", launchMethod: "replica", launchContentType: "article",
        launchSourceUrl: "http://example.org/a",
      });
  });

  it("preserves the image creator's URL alias without treating it as an article URL", () => {
    const route = legacyLinkCreationRoute({
      sourceType: "link", url: "https://example.com/image-story", title: "故事",
    }, "image");
    expect(readCreationLaunchPreset(route!.query)).toMatchObject({
      mode: "general", method: "replica", contentType: "image",
      source: { kind: "link", url: "https://example.com/image-story", label: "故事" },
    });
    expect(legacyLinkCreationRoute({ sourceType: "link", url: "https://example.com/image-story" }, "article"))
      .toBeNull();
  });

  it.each([
    ["article", "summary", "用户手写的原文摘录"],
    ["image", "sourceExcerpt", "用户提供的图片说明"],
  ] as const)("keeps a %s link's %s as user text, not verified webpage content",
    (contentType, excerptKey, excerpt) => {
      const route = legacyLinkCreationRoute({
        sourceType: "link", sourceUrl: "https://example.com/story",
        [excerptKey]: excerpt,
      }, contentType);
      expect(route?.query).toMatchObject({ launchSourceExcerpt: excerpt });
      expect(readCreationLaunchPreset(route!.query)).toMatchObject({
        source: { kind: "link", url: "https://example.com/story" },
        sourceExcerpt: excerpt,
      });
      expect(readCreationLaunchPreset({
        ...route!.query, launchMethod: "independent",
      })?.sourceExcerpt).toBeUndefined();
    });

  it("keeps lossy, invalid and unresolved links on the old route", () => {
    for (const query of [
      { sourceType: "link", sourceUrl: "https://example.com/a", summary: "a".repeat(8001) },
      { sourceType: "link", sourceUrl: "https://example.com/a", summary: ["a", "b"] },
      { sourceType: "link", sourceUrl: "https://example.com/a", commandId: "123" },
      { sourceType: "link", sourceUrl: "https://example.com/a", contentItemId: "34" },
      { sourceType: "link", sourceUrl: "https://example.com/a", unknown: "anything" },
      { sourceType: "link", sourceUrl: "https://example.com/a", title: "a".repeat(257) },
      { sourceType: "link", sourceUrl: "https://example.com/a", workspaceId: "0" },
      { sourceType: "link", sourceUrl: "https://example.com/a", workspaceId: ["12", "13"] },
      { sourceType: "link", url: "https://example.com/a" },
      { sourceType: "link", sourceUrl: "file:///etc/passwd" },
      { sourceType: "link", sourceUrl: "https://user:pass@example.com/a" },
      { sourceType: "link", sourceUrl: "https://example.com/a", taskId: "123" },
    ]) expect(legacyLinkCreationRoute(query, "article")).toBeNull();
    for (const query of [
      { sourceType: "link", sourceUrl: "https://example.com/a", url: "https://example.com/b" },
      { sourceType: "link", url: "https://example.com/a", summary: "a", sourceExcerpt: "b" },
      { sourceType: "link", url: "https://example.com/a", sourceExcerpt: "a".repeat(8001) },
      { sourceType: "link", url: "https://example.com/a", commandId: "12" },
      { sourceType: "link", url: "https://example.com/a", taskId: "12" },
      { sourceType: "link", url: ["https://example.com/a", "https://example.com/b"] },
    ]) expect(legacyLinkCreationRoute(query, "image")).toBeNull();
  });

  it("does not apply source parameters to an unrelated launch", () => {
    expect(readCreationLaunchPreset({
      launchMode: "social", launchMethod: "replica", launchContentType: "article",
      launchSourceUrl: "https://example.com/a",
    })?.source).toBeUndefined();
    expect(readCreationLaunchPreset({
      launchMode: "general", launchMethod: "independent", launchContentType: "image",
      launchSourceUrl: "https://example.com/a",
    })?.source).toBeUndefined();
  });
});

describe("legacyManualCreationRoute", () => {
  it("sends only an empty article draft to the neutral workspace without creating a task", () => {
    expect(legacyManualCreationRoute({ sourceType: "manual", workspaceId: "12" })).toEqual({
      path: "/creation",
      query: {
        workspaceId: "12", launchMode: "general", launchMethod: "independent",
        launchContentType: "article",
      },
      replace: true,
    });
    expect(readCreationLaunchPreset(legacyManualCreationRoute({ sourceType: "manual" })!.query))
      .toMatchObject({ mode: "general", method: "independent", contentType: "article" });
  });

  it("does not discard a title, historical work, unresolved task or unknown value", () => {
    for (const query of [
      { sourceType: "manual", title: "保留用户标题" },
      { sourceType: "manual", contentItemId: "34" },
      { sourceType: "manual", taskId: "34" },
      { sourceType: "manual", commandId: "34" },
      { sourceType: "manual", workspaceId: "0" },
      { sourceType: "manual", unknown: "value" },
    ]) expect(legacyManualCreationRoute(query)).toBeNull();
  });
});

describe("legacyHotspotCreationRoute", () => {
  it.each(["article", "image"] as const)("prefills a verifiable %s hotspot without adopting it", (contentType) => {
    const route = legacyHotspotCreationRoute({
      workspaceId: "12", sourceType: "hotspot", hotspotId: "9223372036854775807",
    }, contentType);
    expect(route).toEqual({
      path: "/creation",
      query: {
        workspaceId: "12", launchMode: "general", launchMethod: "inspiration",
        launchContentType: contentType, launchHotspotItemId: "9223372036854775807",
      },
      replace: true,
    });
    expect(readCreationLaunchPreset(route!.query)).toMatchObject({
      mode: "general", method: "inspiration", contentType, hotspotItemId: "9223372036854775807",
    });
  });

  it("preserves displayed source and user title as unverified notes", () => {
    const route = legacyHotspotCreationRoute({
      sourceType: "hotspot", hotspotId: "12",
      hotspot: "用户看到的来源标题", title: "我拟的文章标题",
    }, "article");
    expect(readCreationLaunchPreset(route!.query)).toMatchObject({
      mode: "general", method: "inspiration", hotspotItemId: "12",
      notes: "旧链接来源标题（待核对）：用户看到的来源标题\n原自拟标题：我拟的文章标题",
    });
    expect(route?.query).not.toHaveProperty("launchHotspotAngle");
    expect(legacyHotspotCreationRoute({
      sourceType: "hotspot", hotspotId: "12", hotspot: "图片来源",
    }, "image")?.query).toMatchObject({
      launchContentType: "image", launchNotes: "旧链接来源标题（待核对）：图片来源",
    });
    expect(legacyHotspotCreationRoute({
      sourceType: "hotspot", hotspotId: "12", title: "旧贴图页没有消费的标题",
    }, "image")).toBeNull();
  });

  it("keeps unresolved tasks and ambiguous source data in the old flow", () => {
    for (const query of [
      { sourceType: "hotspot_expansion", hotspotItemId: "12", coreViewpoint: "方向" },
      { sourceType: "hotspot", hotspotId: "12", contentItemId: "34" },
      { sourceType: "hotspot", hotspotId: "12", sourceContentItemId: "34" },
      { sourceType: "hotspot", hotspotId: "12", commandId: "34" },
      { sourceType: "hotspot", hotspotId: "12", taskId: "34" },
      { sourceType: "hotspot", hotspotId: "12", summary: "用户补充" },
      { sourceType: "hotspot", hotspotId: "9223372036854775808" },
      { sourceType: "hotspot", hotspotId: ["12", "13"] },
      { sourceType: "hotspot", hotspotId: "仅有标题" },
      { sourceType: "hotspot", hotspotId: "12", workspaceId: "0" },
      { sourceType: "hotspot", hotspotId: "12", hotspot: ["甲", "乙"] },
      { sourceType: "hotspot", hotspotId: "12", title: ["甲", "乙"] },
      { sourceType: "hotspot", hotspotId: "12", hotspot: "a".repeat(257) },
      { sourceType: "hotspot", hotspotId: "12", title: "a".repeat(257) },
    ]) expect(legacyHotspotCreationRoute(query, "article")).toBeNull();
    expect(legacyHotspotCreationRoute({ sourceType: "hotspot", hotspotId: "12" }, "image")?.query)
      .not.toHaveProperty("workspaceId");
  });

  it("ignores hotspot launch data for non-inspiration presets", () => {
    for (const [mode, method] of [["social", "replica"], ["general", "replica"]] as const) {
      expect(readCreationLaunchPreset({
        launchMode: mode, launchMethod: method, launchContentType: "image", launchHotspotItemId: "12",
      })?.hotspotItemId).toBeUndefined();
    }
    expect(readCreationLaunchPreset({
      launchMode: "social", launchMethod: "inspiration", launchContentType: "image",
      launchAccountId: "56", launchHotspotItemId: "12",
    })).toMatchObject({ accountId: "56", hotspotItemId: "12" });
    expect(readCreationLaunchPreset({
      launchMode: "general", launchMethod: "inspiration", launchContentType: "article",
      launchHotspotItemId: "9223372036854775808",
    })?.hotspotItemId).toBeUndefined();
  });
});

describe("legacyExpandedHotspotCreationRoute", () => {
  it("prefills an editable direction and all old hints without claiming adoption", () => {
    const route = legacyExpandedHotspotCreationRoute({
      workspaceId: "12",
      sourceType: "hotspot_expansion",
      hotspotItemId: "34",
      title: "旧热点标题",
      contentForm: "公众号长文",
      coreViewpoint: "原方向",
      outline: '["现象","影响"]',
      referenceLinks: "https://example.com/a",
      riskTips: "核对事实",
      targetPlatformKey: "wechat_mp",
    });
    expect(route).toMatchObject({
      path: "/creation",
      replace: true,
      query: {
        workspaceId: "12",
        launchMode: "general",
        launchMethod: "inspiration",
        launchContentType: "article",
        launchHotspotItemId: "34",
        launchHotspotAngle: "原方向",
      },
    });
    const preset = readCreationLaunchPreset(route!.query);
    expect(preset).toMatchObject({
      mode: "general",
      method: "inspiration",
      contentType: "article",
      hotspotItemId: "34",
      hotspotAngle: "原方向",
    });
    expect(preset?.notes).toContain("旧链接来源标题（待核对）：旧热点标题");
    expect(preset?.notes).toContain('原提纲：["现象","影响"]');
    expect(preset?.notes).toContain("原参考链接：https://example.com/a");
    expect(preset?.notes).toContain("原风险提示：核对事实");
    expect(preset?.notes).toContain("原目标平台提示（未校验）：wechat_mp");
    expect(route?.query).not.toHaveProperty("candidateId");
  });

  it("prefills a social account as an unverified selection while retaining requirements", () => {
    const route = legacyExpandedHotspotCreationRoute({
      sourceType: "hotspot_expansion",
      hotspotId: "34",
      hotspotItemId: "34",
      hotspot: "旧标题别名",
      coreViewpoint: "我的角度",
      targetAccountId: "56",
      outline: "先讲事实",
    });
    expect(route?.query).toMatchObject({
      launchMode: "social",
      launchAccountId: "56",
      launchHotspotItemId: "34",
      launchHotspotAngle: "我的角度",
      launchNotes: "旧链接来源标题（待核对）：旧标题别名\n原提纲：先讲事实",
    });
    expect(readCreationLaunchPreset(route!.query)).toMatchObject({
      mode: "social",
      accountId: "56",
      method: "inspiration",
      contentType: "article",
      hotspotItemId: "34",
      hotspotAngle: "我的角度",
      notes: "旧链接来源标题（待核对）：旧标题别名\n原提纲：先讲事实",
    });
  });

  it("keeps ambiguous, lossy and unresolved input on the original route", () => {
    const base = { sourceType: "hotspot_expansion", hotspotItemId: "34", coreViewpoint: "方向" };
    for (const query of [
      { ...base, hotspotId: "35" },
      { ...base, hotspotItemId: ["34", "34"] },
      { ...base, hotspotItemId: "9223372036854775808" },
      { ...base, coreViewpoint: ["方向一", "方向二"] },
      { ...base, coreViewpoint: " " },
      { ...base, coreViewpoint: "a".repeat(4001) },
      { ...base, outline: ["先讲事实", "再讲观点"] },
      { ...base, title: "甲", hotspot: "乙" },
      { ...base, targetAccountId: ["56", "57"] },
      { ...base, targetAccountId: "0" },
      { ...base, workspaceId: "0" },
      { ...base, workspaceId: ["12", "13"] },
      { ...base, commandId: "78" },
      { ...base, taskId: "78" },
      { ...base, contentItemId: "78" },
      { ...base, unknown: "保留" },
      { ...base, outline: "a".repeat(4001) },
      { ...base, referenceLinks: "a".repeat(4001) },
      { ...base, riskTips: "a".repeat(4001) },
      { ...base, targetPlatformKey: "a".repeat(257) },
      { ...base, title: "a".repeat(257) },
    ]) expect(legacyExpandedHotspotCreationRoute(query)).toBeNull();
    expect(legacyExpandedHotspotCreationRoute({
      ...base, title: "相同", hotspot: "相同",
    })?.query).toMatchObject({ launchHotspotItemId: "34" });
  });

  it("rejects notes exceeding the launch limit even when each source field is individually valid", () => {
    expect(legacyExpandedHotspotCreationRoute({
      sourceType: "hotspot_expansion",
      hotspotItemId: "34",
      coreViewpoint: "方向",
      outline: "a".repeat(4000),
      referenceLinks: "b".repeat(4000),
    })).toBeNull();
  });
});
