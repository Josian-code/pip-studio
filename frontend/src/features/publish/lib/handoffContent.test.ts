import { describe, expect, it } from "vitest";
import { destinationFor, handoffDestination, publishDestinations } from "@/shared/config/publishDestinations";
import type { PublishHandoffArtifact } from "../api/publish-plan.api";
import { handoffContent, requireHandoffTarget, type HandoffTarget } from "./handoffContent";

const target = { targetId: "42", deliveryAction: "handoff", accountId: "65", platformKey: "juejin",
  sceneKey: "juejin.article.handoff", attemptId: "123", jobId: "456" } as HandoffTarget;
function artifact(content: string, media: PublishHandoffArtifact["media"] = []): PublishHandoffArtifact {
  return { workspaceId: "7", planId: "12", planTargetId: target.targetId, jobId: "456", attemptId: "123", accountId: "65",
    sceneKey: target.sceneKey, platformKey: target.platformKey, artifactId: "89", packageVersionId: "90",
    artifactHash: "a".repeat(64), providerVerified: false, fields: [{ key: "title", value: "定稿" }, { key: "content", value: content }], media };
}
const inline = { assetId: "987654321012345678", role: "inlineImages", position: 0, checksum: "e".repeat(64),
  contentType: "image/png", sizeBytes: 200, width: 20, height: 10 };

describe("统一发布助手", () => {
  it("网页路径使用固定 HTTPS 源，移动端提供官方安装入口，未知平台和错配场景拒绝", () => {
    const rows = Object.entries(publishDestinations);
    expect(rows.filter(([, row]) => row.editor !== "app")).toHaveLength(44);
    for (const [key, row] of rows) {
      expect(row.article || row.image).toBeTruthy();
      if (row.editor === "app") expect(row.download).toMatch(/^https:/);
      for (const kind of ["article", "image"] as const) {
        const dest = handoffDestination(key, key + "." + kind + ".handoff");
        if (!row[kind]) expect(dest).toBeNull();
        else expect(new URL(dest!.url).protocol).toBe("https:");
      }
    }
    expect(destinationFor("constructor")).toBeUndefined();
    expect(handoffDestination("zhihu", "juejin.article.handoff")).toBeNull();
    expect(handoffDestination("telegram", "telegram.image.submit")).toBeNull();
  });

  it("无图文章可交接，不能替换空间、账号、尝试、媒体证据或给空图集放行", () => {
    const data = artifact("<p>正文</p>");
    const verify = (value: PublishHandoffArtifact) => requireHandoffTarget(value, "7", "12", target);
    verify(data);
    for (const changed of [{ workspaceId: "8" }, { planId: "31" }, { accountId: "66" }, { attemptId: "400" },
      { artifactHash: "" }, { media: [{ ...inline, position: 1 }] }, { media: [{ ...inline, role: "images" }] }]) {
      expect(() => verify({ ...data, ...changed })).toThrow();
    }
    const gallery = { platformKey: "douyin", sceneKey: "douyin.image.handoff" };
    expect(() => requireHandoffTarget({ ...data, ...gallery }, "7", "12", { ...target, ...gallery })).toThrow();
  });

  it("按平台输出纯文字或 Markdown，保留插图顺序且不泄露内部素材引用", () => {
    const data = artifact('<h2>原题</h2><p><strong>图</strong><img src="pip-image:987654321012345678"></p>'
      + '<p><a href="https://example.org/">链接</a></p><script>alert(1)</script>', [inline]);
    expect(handoffContent(data)).toBe("## 原题\n\n**图**【插图 1】\n\n[链接](https://example.org/)");
    const plain = { ...data, platformKey: "zhihu", sceneKey: "zhihu.article.handoff" };
    expect(handoffContent(plain)).toBe("原题\n\n图【插图 1】\n\n链接（https://example.org/）");
    expect(() => handoffContent({ ...data, media: [] })).toThrow(/插图/);
    expect(() => handoffContent({ ...data, media: [{ ...inline, assetId: "999" }] })).toThrow(/顺序/);
  });
});
