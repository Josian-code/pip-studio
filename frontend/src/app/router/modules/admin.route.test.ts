import { describe, expect, it } from "vitest";

import { adminRoutes } from "./admin.route";

describe("admin routes", () => {
  it("enters inspiration news management by default", () => {
    expect(adminRoutes[0]).toMatchObject({
      path: "/admin",
      redirect: "/admin/inspiration/news",
    });
  });

  it("exposes inspiration news and platform detail routes", () => {
    expect(adminRoutes).toEqual(
      expect.arrayContaining([
        expect.objectContaining({
          name: "AdminInspirationNews",
          path: "/admin/inspiration/news",
          meta: expect.objectContaining({
            requiresAdmin: true,
            title: "资讯选题",
          }),
        }),
        expect.objectContaining({
          name: "AdminInspirationNewsPlatformDetail",
          path: "/admin/inspiration/news/platforms/:platformKey",
          meta: expect.objectContaining({
            requiresAdmin: true,
            title: "资讯平台详情",
          }),
        }),
      ]),
    );
  });

  it("does not expose legacy hotspot admin routes", () => {
    const legacyPrefix = ["/admin", "hotspot"].join("/");
    expect(adminRoutes.some((route) => String(route.path).startsWith(legacyPrefix))).toBe(false);
  });
});
