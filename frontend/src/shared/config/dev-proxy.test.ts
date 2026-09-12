// @vitest-environment node
import { describe, expect, it } from "vitest";
import type { UserConfigFnObject } from "vite";
import viteConfig from "../../../vite.config";

describe("development API proxy boundaries", () => {
  it("proxies API routes without intercepting public logo directories", () => {
    const config = (viteConfig as UserConfigFnObject)({ command: "serve", mode: "development" });
    const keys = Object.keys(config.server!.proxy!);
    const isProxied = (url: string) =>
      keys.some((key) => key.startsWith("^") ? new RegExp(key).test(url) : url.startsWith(key));
    const base = config.base!.replace(/\/$/, "");

    for (const prefix of ["", base]) {
      for (const route of ["/account", "/account/profile", "/account?view=profile", "/ai/models"]) {
        expect(isProxied(`${prefix}${route}`), route).toBe(true);
      }
      for (const resource of ["/account-assets/wechat.png", "/account-assets/qq.png", "/ai-tool-logos/catalog/01Agent.png"]) {
        expect(isProxied(`${prefix}${resource}`), resource).toBe(false);
      }
    }
  });
});
