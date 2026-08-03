import { describe, expect, it } from "vitest";

import { inspirationAdminRoutes } from "./inspiration-admin.route";

describe("inspiration admin routes", () => {
  it("exposes the four document-23 menus and protected detail routes", () => {
    const parent = inspirationAdminRoutes[0];
    const children = (parent?.children || []) as Array<{ path?: string; name?: string }>;
    expect(parent?.path).toBe("/admin/inspiration/news");
    expect(children.map((route) => route.name)).toEqual([
      undefined,
      "InspirationNewsAdminOverview",
      "InspirationNewsAdminPlatforms",
      "InspirationNewsAdminPlatformDetail",
      "InspirationNewsAdminChannels",
      "InspirationNewsAdminChannelDetail",
      "InspirationNewsAdminChannelItemDetail",
      "InspirationNewsAdminBatchDetail",
      "InspirationNewsAdminRunDetail",
      "InspirationNewsAdminHotspotDetail",
      "InspirationNewsAdminSettings",
    ]);
    expect(parent?.meta).toMatchObject({ requiresAdmin: true });
  });
});
