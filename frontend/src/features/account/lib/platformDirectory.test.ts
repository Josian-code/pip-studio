import { existsSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";
import { accountPlatformKey, platformDirectoryEntry } from "./platformDirectory";

describe("账号目录平台 Logo", () => {
  it.each([
    "wechat_mp", "xiaohongshu", "douyin", "kuaishou", "wechat_channels", "bilibili",
    "tiktok", "youtube", "facebook", "instagram", "threads", "x", "pinterest", "linkedin",
  ])("has an existing local brand asset for %s", (platformKey) => {
    const entry = platformDirectoryEntry({ platformKey, name: platformKey });
    expect(entry.logoSrc).toBeTruthy();
    expect(existsSync(resolve("public/platform-logos", entry.logoSrc!))).toBe(true);
  });

  it("prefers the logo maintained in the platform catalog", () => {
    const logoUrl = "assets/images/platform-logos/custom-brand.svg";
    expect(platformDirectoryEntry({ platformKey: "linkedin", name: "LinkedIn", logoUrl }).logoSrc)
      .toBe(logoUrl);
  });
});

describe("账号平台请求标识", () => {
  it.each([
    ["wechat-official", "wechat_mp"], ["shipinhao", "wechat_channels"],
    ["wechat_channels", "wechat_channels"], ["douyin", "douyin"],
    ["wechat-sticker", "wechat_mp"], ["sohu-video", "sohu_video"],
    ["qq-video", "qq_video"], ["xiaohongshu-shop", "xiaohongshu_shop"],
    ["server_only", "server_only"], ["", ""],
  ])("resolves %s to %s", (input, expected) => {
    expect(accountPlatformKey(input)).toBe(expected);
  });
});
