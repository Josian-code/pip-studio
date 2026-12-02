import { describe, expect, it } from "vitest";
import type { InspirationFollow } from "../api";
import { subscriptionOpml } from "./subscription-opml";

describe("subscription OPML export", () => {
  it("round-trips signed URLs, folders and personal settings through native XML escaping", () => {
    const follow: InspirationFollow = {
      followId: 1,
      targetId: 1,
      targetType: "channel",
      followScene: "subscription",
      key: "example",
      name: 'A < B & "C"',
      inspirationType: "audio",
      pinned: false,
      sortWeight: 0,
      unreadCount: 0,
      category: "Work / Research",
      sourceUrl: "https://example.com:8443/rss/?signature=a%2Bb&x=1",
      isPrivate: true,
      hideFromTimeline: true,
      sourceKind: "rss",
    };
    const transform = "rsshub://rsshub/transform/html/https%3A%2F%2Fexample.com/item%3Darticle%26itemTitle%3Dh2";
    const xml = subscriptionOpml([follow, { ...follow, sourceKind: "html" }, { ...follow, sourceUrl: transform }]);
    const document = new DOMParser().parseFromString(xml, "text/xml");
    expect(document.querySelector("parsererror")).toBeNull();
    const entries = document.querySelectorAll('outline[type="rss"]');
    expect(entries).toHaveLength(2);
    expect(entries[1]?.getAttribute("xmlUrl")).toBe(transform);
    expect(entries[0]?.getAttribute("xmlUrl")).toBe(follow.sourceUrl);
    expect(entries[0]?.getAttribute("title")).toBe(follow.name);
    expect(entries[0]?.parentElement?.getAttribute("text")).toBe("Research");
    expect(entries[0]?.getAttributeNS("urn:pip-studio:subscription", "hideFromTimeline")).toBe("true");
  });
});
