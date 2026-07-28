import { describe, expect, it } from "vitest";
import { readFileSync, readdirSync, statSync } from "node:fs";
import { join, resolve } from "node:path";

describe("account hotspot schedule boundary", () => {
  it("does not expose legacy account hotspot to draft scheduling UI", () => {
    const root = resolve(process.cwd(), "src/features/account");
    const files = collectSourceFiles(root).filter((file) => !file.endsWith("AccountHotspotScheduleBoundary.test.ts"));
    const forbidden = [
      "热点定时任务",
      "自动选热点",
      "随机选择热点",
      "送入微信草稿箱",
      "送入草稿箱",
      "发送贴图草稿",
      "草稿同步",
      "送草稿箱",
      "上次命中热点",
      "scheduleCount",
      "个定时任务",
    ];
    const matches = files.flatMap((file) => {
      const source = readFileSync(file, "utf8");
      return forbidden
        .filter((token) => source.includes(token))
        .map((token) => `${file}:${token}`);
    });

    expect(matches).toEqual([]);
  });
});

function collectSourceFiles(root: string): string[] {
  return readdirSync(root).flatMap((name) => {
    const path = join(root, name);
    if (statSync(path).isDirectory()) {
      return collectSourceFiles(path);
    }
    return path.endsWith(".vue") || path.endsWith(".ts") ? [path] : [];
  });
}
