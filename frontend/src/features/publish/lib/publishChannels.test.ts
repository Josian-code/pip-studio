import { describe, expect, it } from "vitest";
import type { WorkspacePlatformSummary } from "@/features/account";
import type { ContentRevision } from "@/features/content/creation";
import type { PlatformMediaPolicy, PublishCapabilityDetail, PublishSceneCapability } from "../api/publish-capability.api";
import { channelChoice, platformBlocker, sceneBlocker } from "./publishChannels";

const platform: WorkspacePlatformSummary = {
  platformKey: "douyin", name: "抖音", accountCount: 14, catalogAvailable: true, status: "active",
  declaredContentTypes: ["image"], allowPrepare: false, allowSubmit: false, allowAddAccount: true,
};
const account = { id: "21", name: "账号", platformName: "抖音", platformKey: "douyin", audienceSummary: "" };
const revision = {
  workspaceId: "12", contentBodyId: "33", document: { contentType: "image", presentationSubtype: "imageGallery",
    media: [{ assetId: "91" }, { assetId: "92" }] },
} as ContentRevision;
const ready = { status: "ready", conditions: [], blockedReasons: [] } as const;
const scene = {
  sceneKey: "douyin.image.handoff", sceneVersion: "0", deliveryMode: "clientHandoff", deliveryAction: "handoff",
  contentType: "image", presentationSubtype: "imageGallery", prepare: ready, submit: ready,
  adapter: { preparationIntegrated: true, submissionIntegrated: true },
} as unknown as PublishSceneCapability;
const detail: PublishCapabilityDetail = {
  workspaceId: "12", platformKey: "douyin", accountId: "21", identityVersion: 2, directoryBlockers: [],
  platformVersion: "0", accountVersion: "0", authVersion: 1, credentialVersion: null, evaluatedAt: "", creationForms: [],
  content: { contentBodyId: "33", contentItemId: "32", contentType: "image", itemVersion: "1",
    bodyVersion: "2", versionNo: 3 }, records: [scene], totalCount: 1,
};

describe("可发布渠道", () => {
  it("可建档与发布资格分开，灰度账号无需在当前页才能筛选", () => {
    expect(platformBlocker(platform, "image")).toContain("暂未开放");
    expect(platformBlocker({ ...platform, canaryCandidate: true }, "image")).toBe("");
    expect(platformBlocker({ ...platform, canaryCandidate: true }, "article")).toContain("不支持");
    expect(platformBlocker({ ...platform, status: "disabled", canaryCandidate: true }, "image")).toContain("停用");
    expect(platformBlocker({ ...platform, allowSubmit: true, allowPrepare: true, accountCount: 0 }, "image")).toContain("添加账号");
  });

  it("按平台图片策略逐张检查，包含上下边界，提示首个不合格的原图序号", () => {
    const original = structuredClone(revision);
    const image = { schemaVersion: 1, contentType: "image/png", width: 300, height: 600, sizeBytes: 500, checksum: "a".repeat(64) } as const;
    original.document.media[0]!.image = image;
    original.document.media[1]!.image = { ...image, contentType: "image/jpeg", width: 600, height: 300, sizeBytes: 700 };
    const policy = { role: "images", mimeTypesJson: '["image/png","image/jpeg"]', minCount: 2, maxCount: 2,
      minWidthPx: 300, maxWidthPx: 600, minHeightPx: 300, maxHeightPx: 600, maxBytes: 700 } as PlatformMediaPolicy;
    const check = (override: Partial<PlatformMediaPolicy>) => sceneBlocker({
      ...scene, disabled: true, mediaPolicies: [{ ...policy, ...override }],
    }, original);
    expect(check({})).toBe("");
    expect(check({ maxBytes: 699 })).toContain("第 2 张图片超过");
    expect(check({ minHeightPx: 301 })).toContain("第 2 张图片高度不足");
    expect(check({ minWidthPx: 301 })).toContain("第 1 张图片宽度不足");
    expect(check({ maxWidthPx: 599 })).toContain("第 2 张图片宽度超过");
    expect(check({ maxHeightPx: 599 })).toContain("第 1 张图片高度超过");
    expect(check({ maxCount: 1 })).toContain("最多支持 1 张");
    expect(check({ mimeTypesJson: '["image/png"]' })).toContain("第 2 张图片的格式");
    expect(check({ mimeTypesJson: "{" })).toContain("配置异常");
  });

  it("同一篇文章逐平台匹配，带图、富文本和 Markdown 内嵌图均不可作为纯文字发送", () => {
    const text = { ...scene, sceneKey: "telegram.article.submit", contentType: "article", presentationSubtype: "richArticle",
      deliveryMode: "serverApi", deliveryAction: "submit", adapter: { ...scene.adapter!, adapterKey: "telegram_article_adapter" } } as const;
    const html = { ...text, sceneKey: "wechat_mp.article.saveDraft", deliveryAction: "saveDraft",
      adapter: { ...scene.adapter!, adapterKey: "wechat", articleHtmlPreviewSupported: true } } as const;
    const article = (fields: object) => ({ ...revision, document: { contentType: "article",
      presentationSubtype: "richArticle", title: "标题", summary: "", media: [], schemaVersion: 1, markdown: "普通段落", ...fields } }) as ContentRevision;
    expect(sceneBlocker(text, article({}))).toBe("");
    for (const input of [{ media: [{ assetId: "1" }] }, { markdown: "![示例](asset.png)" },
      { markdown: "<img src='asset.png'>" }, { schemaVersion: 2, richText: { content: [{ type: "table" }] } },
      { schemaVersion: 3, richText: { content: [{ type: "paragraph", content: [{ type: "text", marks: [{ type: "bold" }] }] }] } }]) {
      expect(sceneBlocker(text, article(input))).toMatch(/不支持|只支持/);
      expect(sceneBlocker(html, article(input))).toBe("");
    }
  });

  it("账号、空间或定稿不匹配时拒绝能力，未知条件不能绕过", () => {
    expect(channelChoice(detail, account, revision).scenes).toHaveLength(1);
    for (const mismatch of [{ workspaceId: "99" }, { accountId: "99" }, { platformKey: "wechat_mp" }, { identityVersion: 0 }]) {
      expect(() => channelChoice({ ...detail, ...mismatch }, account, revision)).toThrow();
    }
    expect(sceneBlocker({ ...scene, submit: {
      status: "conditional", conditions: [{ code: "authorizationRequired", message: "需要授权" }], blockedReasons: [],
    } }, revision)).toBe("需要授权");
    expect(sceneBlocker({ ...scene, adapter: null }, revision)).toContain("尚未接入");
    expect(sceneBlocker({ ...scene, deliveryMode: "serverApi" }, revision)).toContain("暂不支持");
  });
});
