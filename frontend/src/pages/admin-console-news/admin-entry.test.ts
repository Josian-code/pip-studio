import { describe, expect, it } from "vitest";

import { buildAdminConsoleEntry } from "./admin-entry";

describe("buildAdminConsoleEntry", () => {
  it("uses the same-origin Vben proxy during development", () => {
    expect(
      buildAdminConsoleEntry({
        adminDevBase: "/pip/admin-dev/",
        appBase: "/pip/",
        development: true,
        routeFullPath: "/admin/inspiration/news/channels?status=enabled",
      })
    ).toBe("/pip/admin-dev/#/admin/inspiration/news/channels?status=enabled");
  });

  it("uses the Spring static entry in production", () => {
    expect(
      buildAdminConsoleEntry({
        appBase: "/pip/",
        development: false,
        routeFullPath: "/admin/inspiration/news/overview",
      })
    ).toBe("/pip/admin/index.html#/admin/inspiration/news/overview");
  });

  it("rejects cross-origin development entries because they lose the shared login token", () => {
    expect(() =>
      buildAdminConsoleEntry({
        adminDevBase: "http://127.0.0.1:5666/pip/admin/",
        appBase: "/pip/",
        development: true,
        routeFullPath: "/admin/inspiration/news/overview",
      })
    ).toThrow("管理台开发入口必须使用同源路径");
  });
});
