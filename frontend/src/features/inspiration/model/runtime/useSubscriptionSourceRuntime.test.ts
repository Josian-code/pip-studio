import { createPinia, setActivePinia } from "pinia";
import { createApp, h, nextTick, type App } from "vue";
import type { Router } from "vue-router";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  importInspirationOpml,
  previewInspirationOpml,
  previewTemplateInspirationSubscription,
  recognizeInspirationSubscriptionSource,
} from "../../api";
import type { InspirationDiscoveryChannel, InspirationSourceRecognition } from "../../api";
import { useInspirationDiscoveryStore } from "../inspiration.discovery.store";
import { useInspirationFollowStore } from "../inspiration.follow.store";
import { useSubscriptionSourceRuntime } from "./useSubscriptionSourceRuntime";
import { getInspirationSubscriptionOptions } from "../../api/discovery.api";

vi.mock("../../api/discovery.api", () => ({ getInspirationSubscriptionOptions: vi.fn() }));

vi.mock("../../api", () => ({
  importInspirationOpml: vi.fn(),
  previewInspirationOpml: vi.fn(),
  previewTemplateInspirationSubscription: vi.fn(),
  recognizeInspirationSubscriptionSource: vi.fn(),
}));
vi.mock("@/features/execution", () => ({ getJobDetail: vi.fn() }));
vi.mock("@/shared/lib/notification", () => ({
  appMessage: { success: vi.fn(), error: vi.fn() },
}));

const preview: InspirationSourceRecognition = {
  status: "feed_ready",
  normalizedUrl: "rsshub://example/news",
  suggestedName: "Example",
  recommendedType: "audio",
  sampleCount: 0,
  samples: [],
  message: "",
};

describe("subscription source confirmation", () => {
  let app: App;
  let runtime: ReturnType<typeof useSubscriptionSourceRuntime>;

  beforeEach(() => {
    vi.resetAllMocks();
    vi.mocked(getInspirationSubscriptionOptions).mockResolvedValue({
      webTransformEnabled: true,
      sourceCreationEnabled: true,
      opmlImportEnabled: true,
      opmlMaxFeeds: 100,
    });
    setActivePinia(createPinia());
    app = createApp({
      setup() {
        runtime = useSubscriptionSourceRuntime({
          defaultContentType: () => "article",
          discoveryStore: useInspirationDiscoveryStore(),
          followStore: useInspirationFollowStore(),
          router: { push: vi.fn() } as unknown as Router,
        });
        return () => h("div");
      },
    });
    app.mount(document.createElement("div"));
    runtime.openCustomModal();
  });

  afterEach(() => app.unmount());

  it("asks for a feed before preview and respects the deployment switch", async () => {
    await nextTick();
    runtime.sourceOptions.value = { sourceCreationEnabled: true, opmlImportEnabled: true, opmlMaxFeeds: 100, webTransformEnabled: false };
    runtime.openTransformStep();
    expect(runtime.addRssStep.value).toBe("source");
    const feedChoices = ["https://example.org/news", "https://example.org/music"];
    vi.mocked(recognizeInspirationSubscriptionSource)
      .mockResolvedValueOnce({ ...preview, status: "choose_feed", feedChoices })
      .mockResolvedValueOnce(preview);
    runtime.addRssUrl.value = "https://example.org";
    await runtime.recognizeSource();
    expect(runtime.addRssStep.value).toBe("source");
    await runtime.chooseFeed(feedChoices[1]!);
    expect(recognizeInspirationSubscriptionSource).toHaveBeenLastCalledWith(expect.objectContaining({ url: feedChoices[1] }));
    expect(runtime.addRssStep.value).toBe("feed");
  });

  it("previews an encoded RSSHub HTML route and preserves the rules on Back", async () => {
    await nextTick();
    runtime.addRssUrl.value = "https://example.com/posts?cat=1&sort=new";
    runtime.openTransformStep();
    expect(runtime.transformPage.value).toBe(runtime.addRssUrl.value);
    await runtime.recognizeSource();
    expect(recognizeInspirationSubscriptionSource).not.toHaveBeenCalled();
    runtime.transformRules.value = { item: "article > a[href]", title: "A & B" };
    vi.mocked(recognizeInspirationSubscriptionSource).mockImplementation(async (data) => ({
      ...preview,
      normalizedUrl: data.url,
    }));
    await runtime.recognizeSource();
    const parts = runtime.addRssUrl.value.split("/");
    expect(runtime.addRssStep.value).toBe("feed");
    expect(decodeURIComponent(parts.at(-2)!)).toBe(runtime.transformPage.value);
    const rules = new URLSearchParams(decodeURIComponent(parts.at(-1)!));
    expect(rules.get("item")).toBe("article > a[href]");
    expect(rules.get("title")).toBe("A & B");
    runtime.returnToAddRssSource();
    expect(runtime.addRssStep.value).toBe("transform");
    expect(runtime.transformRules.value["title"]).toBe("A & B");
  });

  it("fails closed on an options error and allows retry without reopening", async () => {
    vi.mocked(getInspirationSubscriptionOptions).mockRejectedValueOnce(new Error("offline"));
    runtime.reloadSourceOptions();
    runtime.addRssUrl.value = "https://example.com/feed.xml";
    await runtime.recognizeSource();
    expect(runtime.sourceOptions.value).toBeNull();
    expect(recognizeInspirationSubscriptionSource).not.toHaveBeenCalled();
    runtime.reloadSourceOptions();
    vi.mocked(recognizeInspirationSubscriptionSource).mockResolvedValue(preview);
    await runtime.recognizeSource();
    expect(runtime.addRssStep.value).toBe("feed");
  });

  it("does not submit after closing while the options request is pending", async () => {
    let resolve!: (value: Awaited<ReturnType<typeof getInspirationSubscriptionOptions>>) => void;
    vi.mocked(getInspirationSubscriptionOptions).mockReturnValueOnce(
      new Promise((done) => {
        resolve = done;
      })
    );
    runtime.reloadSourceOptions();
    runtime.addRssUrl.value = "https://example.com/feed.xml";
    const pending = runtime.recognizeSource();
    runtime.addRssModalOpen.value = false;
    resolve({ sourceCreationEnabled: true, opmlImportEnabled: true, opmlMaxFeeds: 100 });
    await pending;
    expect(recognizeInspirationSubscriptionSource).not.toHaveBeenCalled();
    expect(runtime.sourceOptions.value).toBeNull();
  });

  it("blocks every new-source action when the master switch is closed", async () => {
    runtime.sourceOptions.value = {
      sourceCreationEnabled: false,
      opmlImportEnabled: false,
      opmlMaxFeeds: 100,
    };
    await nextTick();
    runtime.sourceOptions.value = {
      sourceCreationEnabled: false,
      opmlImportEnabled: false,
      opmlMaxFeeds: 100,
    };
    runtime.addRssUrl.value = "https://example.com/feed.xml";
    await runtime.recognizeSource();
    await runtime.createTemplateFeed();
    await runtime.previewOpmlFile();
    await runtime.submitOpmlImport();
    runtime.openOpmlStep();
    expect(runtime.addRssStep.value).toBe("source");
    expect(runtime.addRssError.value).toContain("暂停新增渠道");
    expect(recognizeInspirationSubscriptionSource).not.toHaveBeenCalled();
    expect(previewTemplateInspirationSubscription).not.toHaveBeenCalled();
    expect(previewInspirationOpml).not.toHaveBeenCalled();
  });

  it("does not allow OPML import when only its switch is closed", async () => {
    await nextTick();
    runtime.sourceOptions.value = {
      sourceCreationEnabled: true,
      opmlImportEnabled: false,
      opmlMaxFeeds: 100,
    };
    runtime.openOpmlStep();
    await runtime.previewOpmlFile();
    expect(runtime.addRssStep.value).toBe("source");
    expect(runtime.addRssError.value).toContain("暂停 OPML");
    expect(previewInspirationOpml).not.toHaveBeenCalled();
  });

  it("uses current server options and prevents disabled HTML entry", async () => {
    vi.mocked(getInspirationSubscriptionOptions).mockResolvedValue({
      sourceCreationEnabled: true,
      opmlImportEnabled: true,
      opmlMaxFeeds: 25,
    });
    runtime.addRssModalOpen.value = false;
    await nextTick();
    runtime.openCustomModal();
    await nextTick();
    await Promise.resolve();
    expect(runtime.sourceOptions.value).toEqual({
      sourceCreationEnabled: true,
      opmlImportEnabled: true,
      opmlMaxFeeds: 25,
    });
    expect(runtime.addRssStep.value).toBe("source");
  });

  it.each(["close", "url", "workspace"])("discards old recognition after %s changes", async (change) => {
    let resolve!: (value: InspirationSourceRecognition) => void;
    vi.mocked(recognizeInspirationSubscriptionSource).mockReturnValue(
      new Promise((done) => {
        resolve = done;
      })
    );
    runtime.addRssUrl.value = "https://example.com";
    const pending = runtime.recognizeSource();
    await vi.waitFor(() => expect(recognizeInspirationSubscriptionSource).toHaveBeenCalled());
    if (change === "close") runtime.addRssModalOpen.value = false;
    if (change === "url") runtime.addRssUrl.value = "https://other.example.com";
    if (change === "workspace") useInspirationFollowStore().activateWorkspace("other");
    resolve(preview);
    await pending;
    expect(runtime.sourceRecognition.value).toBeNull();
    expect(runtime.addRssLoading.value).toBe(false);
    expect(runtime.addRssStep.value).toBe("source");
  });

  it("previews a template without creating a subscription", async () => {
    const store = useInspirationDiscoveryStore();
    const create = vi.spyOn(store, "createTemplateSubscription");
    const template = {
      channelId: 1,
      subscriptionAvailable: true,
      templateSchemaJson: '{"properties":{}}',
    } as InspirationDiscoveryChannel;
    vi.mocked(previewTemplateInspirationSubscription).mockResolvedValue(preview);
    runtime.openTemplateModal(template);
    await runtime.createTemplateFeed();
    expect(create).not.toHaveBeenCalled();
    expect(runtime.addRssStep.value).toBe("feed");
    expect(runtime.addRssType.value).toBe("audio");
    expect(runtime.addRssUrl.value).toBe(preview.normalizedUrl);
    expect(runtime.templateCreating.value).toBe(false);
  });

  it("keeps existing personal settings when recognizing an already subscribed URL", async () => {
    useInspirationFollowStore().replaceFollows([
      {
        followId: 1,
        targetId: 10,
        channelId: 10,
        targetType: "channel",
        followScene: "subscription",
        sourceUrl: preview.normalizedUrl,
        key: "example",
        name: "Alias",
        pinned: false,
        sortWeight: 0,
        unreadCount: 0,
        inspirationType: "social",
        customTitle: "Alias",
        category: "Work",
        isPrivate: true,
        hideFromTimeline: true,
      },
    ]);
    vi.mocked(recognizeInspirationSubscriptionSource).mockResolvedValue(preview);
    runtime.addRssUrl.value = preview.normalizedUrl;
    await runtime.recognizeSource();
    expect(runtime.subscriptionSettings.value).toEqual({
      customTitle: "Alias",
      category: "Work",
      isPrivate: true,
      hideFromTimeline: true,
    });
    expect(runtime.addRssType.value).toBe("social");
  });

  it("selects only valid filtered OPML rows and clears per-file choices", async () => {
    runtime.opmlFile.value = new File([""], "one.opml");
    vi.mocked(previewInspirationOpml).mockResolvedValue({
      previewToken: "token",
      totalCount: 3,
      importableCount: 1,
      existingCount: 1,
      duplicateCount: 0,
      invalidCount: 1,
      expiresInSeconds: 60,
      items: [
        { itemKey: "a", title: "Alpha", feedUrl: "https://a.example/rss", status: "ready", inspirationType: "audio" },
        { itemKey: "b", title: "Beta", feedUrl: "https://b.example/rss", status: "existing" },
        { itemKey: "c", title: "Invalid", feedUrl: "ftp://c.example/rss", status: "invalid" },
      ],
    });
    await runtime.previewOpmlFile();
    expect(runtime.opmlSelectedKeys.value).toEqual(["a", "b"]);
    expect(runtime.opmlFallbackCount.value).toBe(1);
    runtime.toggleOpmlItem("b");
    expect(runtime.opmlFallbackCount.value).toBe(0);
    runtime.toggleOpmlItem("b");
    runtime.addRssType.value = "video";
    runtime.opmlTypeOverrides.value["b"] = "image";
    expect(runtime.opmlFallbackCount.value).toBe(0);
    vi.mocked(importInspirationOpml).mockRejectedValueOnce(new Error("offline"));
    await runtime.submitOpmlImport();
    expect(importInspirationOpml).toHaveBeenCalledWith({
      inspirationType: "video", previewToken: "token", selectedKeys: ["a", "b"], typeOverrides: { b: "image" },
    });
    runtime.opmlKeyword.value = "Alpha";
    runtime.selectFilteredOpml(false);
    expect(runtime.opmlSelectedKeys.value).toEqual(["b"]);
    runtime.selectFilteredOpml(true);
    expect(runtime.opmlSelectedKeys.value).toEqual(["b", "a"]);
    const input = { files: [new File([""], "two.opml")], value: "" };
    runtime.onOpmlFileChange({ target: input } as unknown as Event);
    expect(runtime.opmlTypeOverrides.value).toEqual({});
    expect(runtime.opmlSelectedKeys.value).toEqual([]);
    expect(runtime.opmlPreview.value).toBeNull();
  });
});
