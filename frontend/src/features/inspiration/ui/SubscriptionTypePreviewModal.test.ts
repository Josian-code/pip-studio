import { createApp, h, nextTick, type App } from "vue";
import { afterEach, describe, expect, it, vi } from "vitest";

import type { InspirationSubscriptionItem } from "../api";
import SubscriptionTypePreviewModal from "./SubscriptionTypePreviewModal.vue";

describe("SubscriptionTypePreviewModal", () => {
  let app: App<Element> | undefined;

  afterEach(() => {
    app?.unmount();
    app = undefined;
    document.body.innerHTML = "";
  });

  it("keeps content covers primary and uses the platform logo only as fallback", async () => {
    const host = document.createElement("div");
    document.body.appendChild(host);
    app = createApp({
      render: () => h(SubscriptionTypePreviewModal, {
        open: true,
        selectedType: "video",
        recommendedType: "video",
        previewItems: [previewItem(1, "https://img.example.com/cover.jpg"), previewItem(2, "")],
      }),
    });
    app.mount(host);
    await nextTick();
    await vi.waitFor(() => {
      expect(document.body.querySelectorAll(".inspiration-preview-cover")).toHaveLength(2);
    });

    const covers = document.body.querySelectorAll<HTMLElement>(".inspiration-preview-cover");
    expect(covers[0]?.classList.contains("is-platform-fallback")).toBe(false);
    expect(covers[0]?.querySelector<HTMLImageElement>(":scope > img")?.src)
      .toBe("https://img.example.com/cover.jpg");
    expect(covers[1]?.classList.contains("is-platform-fallback")).toBe(true);
    expect(covers[1]?.querySelector<HTMLImageElement>(".hotspot-cover__platform-logo")?.src)
      .toContain("/assets/images/platform-logos/twitter.svg");
  });

  it("renders only the first five entries without truncating the subscription batch", async () => {
    const items = Array.from({ length: 30 }, (_, index) => previewItem(index + 1, ""));
    const host = document.createElement("div");
    document.body.appendChild(host);
    app = createApp({
      render: () => h(SubscriptionTypePreviewModal, { open: true, selectedType: "article", previewItems: items }),
    });
    app.mount(host);
    await vi.waitFor(() => {
      const titles = document.body.querySelectorAll(".inspiration-preview-article-list article strong");
      expect(Array.from(titles, title => title.textContent)).toEqual(items.slice(0, 5).map(item => item.title));
    });
    expect(items).toHaveLength(30);
  });
});

function previewItem(itemId: number, coverSourceUrl: string): InspirationSubscriptionItem {
  return {
    channelId: 10,
    channelKey: "twitter-preview",
    channelName: "Twitter",
    coverSourceUrl,
    inspirationType: "video",
    itemId,
    platformLogoSourceUrl: "assets/images/platform-logos/twitter.svg",
    platformName: "Twitter",
    title: `预览 ${itemId}`,
  };
}
