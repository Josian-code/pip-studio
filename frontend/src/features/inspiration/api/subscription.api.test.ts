import { beforeEach, describe, expect, it, vi } from "vitest";

import { apiGet, apiPostForm, apiPostJson } from "@/shared/api/request";

import { createInspirationFollow, getInspirationSubscriptionDetail } from "./subscription.api";
import {
  createHtmlInspirationSubscription,
  createTemplateInspirationSubscription,
  importInspirationOpml,
  listInspirationDiscoveryChannels,
  listInspirationDiscoveryPlatforms,
  listPopularInspirationDiscoveryChannels,
  previewInspirationDiscoveryChannel,
  previewHtmlInspirationSubscription,
  previewInspirationOpml,
  recognizeInspirationSubscriptionSource,
} from "./discovery.api";

vi.mock("@/shared/api/request", () => ({
  apiGet: vi.fn(),
  apiPostForm: vi.fn(),
  apiPostJson: vi.fn(),
}));

const getMock = vi.mocked(apiGet);
const postFormMock = vi.mocked(apiPostForm);
const postMock = vi.mocked(apiPostJson);

describe("inspiration subscription api", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("queries RSS platforms and channels with real pagination", async () => {
    getMock.mockResolvedValue({
      hasMore: false,
      items: [],
      pageNo: 2,
      pageSize: 20,
      total: 0,
    });

    await listInspirationDiscoveryPlatforms({
      pageNo: 2,
      pageSize: 20,
      subscriptionTypeKey: "design",
    });
    await listInspirationDiscoveryChannels({
      pageNo: 1,
      pageSize: 20,
      platformId: 101,
    });
    await listPopularInspirationDiscoveryChannels({
      inspirationType: "video",
      pageNo: 1,
      pageSize: 20,
    });

    expect(getMock).toHaveBeenNthCalledWith(1, "/inspiration/subscription/discovery/platform", {
      query: {
        pageNo: 2,
        pageSize: 20,
        subscriptionTypeKey: "design",
      },
    });
    expect(getMock).toHaveBeenNthCalledWith(2, "/inspiration/subscription/discovery/channel", {
      query: {
        pageNo: 1,
        pageSize: 20,
        platformId: 101,
      },
    });
    expect(getMock).toHaveBeenNthCalledWith(3, "/inspiration/subscription/discovery/popular", {
      query: {
        inspirationType: "video",
        pageNo: 1,
        pageSize: 20,
      },
    });
  });

  it("loads recent channel items for the subscribe preview", async () => {
    getMock.mockResolvedValue([]);

    await previewInspirationDiscoveryChannel(501, 6);

    expect(getMock).toHaveBeenCalledWith("/inspiration/subscription/discovery/channel/preview", {
      query: { channelId: 501, limit: 6 },
      timeoutMs: 120_000,
    });
  });

  it("sends the user-selected inspiration type when subscribing to RSS", async () => {
    postMock.mockResolvedValue({});

    await createInspirationFollow({
      followScene: "subscription",
      inspirationType: "image",
      targetId: 501,
      targetType: "channel",
    });

    expect(postMock).toHaveBeenCalledWith("/inspiration/follow/create", {
      followScene: "subscription",
      inspirationType: "image",
      targetId: 501,
      targetType: "channel",
    });
  });

  it("submits template parameters and the selected inspiration type", async () => {
    postMock.mockResolvedValue({});

    await createTemplateInspirationSubscription({
      inspirationType: "video",
      parameters: { channelId: "UC123" },
      templateChannelId: 3203,
    });

    expect(postMock).toHaveBeenCalledWith(
      "/inspiration/subscription/template/create",
      {
        inspirationType: "video",
        parameters: { channelId: "UC123" },
        templateChannelId: 3203,
      },
      { timeoutMs: 120_000 }
    );
  });

  it("loads subscription body by item id without widening the list query", async () => {
    getMock.mockResolvedValue({
      contentBody: "<p>正文</p>",
      contentFormat: "html",
      contentSizeBytes: 13,
      itemId: 501,
    });

    await getInspirationSubscriptionDetail(501);

    expect(getMock).toHaveBeenCalledWith("/inspiration/subscription/item/detail", {
      query: { itemId: 501 },
    });
  });

  it("uses the unified source recognition and HTML recipe endpoints", async () => {
    postMock.mockResolvedValue({});
    const payload = {
      inspirationType: "article" as const,
      name: "Example",
      url: "https://example.com/news",
    };

    await recognizeInspirationSubscriptionSource(payload);
    await previewHtmlInspirationSubscription({
      ...payload,
      itemSelector: "article",
      linkSelector: "a",
      titleSelector: "h2",
    });
    await createHtmlInspirationSubscription({
      ...payload,
      itemSelector: "article",
      linkSelector: "a",
      titleSelector: "h2",
    });

    expect(postMock).toHaveBeenNthCalledWith(1, "/inspiration/subscription/source/recognize", payload, {
      timeoutMs: 120_000,
    });
    expect(postMock).toHaveBeenNthCalledWith(
      2,
      "/inspiration/subscription/html/preview",
      {
        ...payload,
        itemSelector: "article",
        linkSelector: "a",
        titleSelector: "h2",
      },
      { timeoutMs: 120_000 }
    );
    expect(postMock).toHaveBeenNthCalledWith(
      3,
      "/inspiration/subscription/html/create",
      {
        ...payload,
        itemSelector: "article",
        linkSelector: "a",
        titleSelector: "h2",
      },
      { timeoutMs: 120_000 }
    );
  });

  it("uploads OPML as multipart and submits the selected import entries", async () => {
    postFormMock.mockResolvedValue({});
    postMock.mockResolvedValue({});
    const file = new File(["<opml/>"], "subscriptions.opml", { type: "text/xml" });

    await previewInspirationOpml(file);
    await importInspirationOpml({
      inspirationType: "article",
      previewToken: "previewtoken1234567890",
      selectedKeys: ["item-1"],
    });

    expect(postFormMock).toHaveBeenCalledTimes(1);
    const [path, body, options] = postFormMock.mock.calls[0]!;
    expect(path).toBe("/inspiration/subscription/opml/preview");
    expect(body).toBeInstanceOf(FormData);
    expect((body as FormData).get("file")).toBe(file);
    expect(options).toEqual({ timeoutMs: 60_000 });
    expect(postMock).toHaveBeenCalledWith("/inspiration/subscription/opml/import", {
      inspirationType: "article",
      previewToken: "previewtoken1234567890",
      selectedKeys: ["item-1"],
    });
  });
});
