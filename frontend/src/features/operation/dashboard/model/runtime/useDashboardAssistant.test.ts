import { describe, expect, it } from "vitest";

import { actionPath } from "./useDashboardAssistant";

describe("assistant creation links", () => {
  it("keeps the suggested title without treating the assistant intent as a generation command", () => {
    expect(actionPath({
      actionKey: "createArticleFromTitle", title: "生活记录", commandId: "42",
    })).toBe("/creation?launchMode=general&launchMethod=independent&launchContentType=article&launchIntent=%E7%94%9F%E6%B4%BB%E8%AE%B0%E5%BD%95");
    expect(actionPath({
      actionKey: "createStickerFromTitle", title: "教育", commandId: "43",
    })).toBe("/creation?launchMode=general&launchMethod=independent&launchContentType=image&launchIntent=%E6%95%99%E8%82%B2");
  });

  it("requires a fresh hotspot choice rather than forwarding an unverified assistant command", () => {
    expect(actionPath({ actionKey: "createArticleFromHotspot", commandId: "44" }))
      .toBe("/creation?launchMode=general&launchMethod=inspiration&launchContentType=article");
  });
});
