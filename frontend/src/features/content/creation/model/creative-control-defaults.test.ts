import { describe, expect, it } from "vitest";
import type { AccountProfileSnapshot } from "@/features/account";
import { creativeImageControlDefaults } from "./creative-control-defaults";

function snapshot(): AccountProfileSnapshot {
  return { workspaceId: "1", accountId: "7", identityVersion: 2, profileVersion: 3, schemaVersion: 3, source: "userConfirmed",
    profile: { positioning: "", audience: "", domain: "", languageTag: "", topics: [], writingPersona: "", writingStyle: "", visualStyle: "",
      constraints: { tone: "", notes: "", avoidTerms: [], mustPreserve: [] },
      contentDefaults: { image: { canvas: { mode: "ratio", ratioWidth: 3, ratioHeight: 4 }, imageCount: 3 } } } };
}

describe("创作控件显示继承默认值", () => {
  it("匹配账号比例并按冻结相同排序选择，保留继承且不改写输入", () => {
    const requirements = {};
    const options = [{ widthPx: 1024, heightPx: 1024 }, { widthPx: 1536, heightPx: 2048 }, { widthPx: 768, heightPx: 1024 }];
    const result = creativeImageControlDefaults(snapshot(), requirements, options);
    expect(result.selectedSize).toBe("768x1024");
    expect(result.imageCount).toBe(3);
    expect(requirements).toEqual({});
    expect(options[0]).toEqual({ widthPx: 1024, heightPx: 1024 });
  });
  it("本次尺寸和数量覆盖账号比例和数量", () => {
    const result = creativeImageControlDefaults(snapshot(), { widthPx: 1024, heightPx: 1024, imageCount: 7 }, []);
    expect(result.selectedSize).toBe("1024x1024");
    expect(result.imageCount).toBe(7);
    expect(result.inheritedCanvas).toBeNull();
    expect(result.explicitSize).toBe(true);
  });
  it("不匹配的比例不默选模型首个画布", () => {
    const result = creativeImageControlDefaults(snapshot(), {}, [{ widthPx: 1024, heightPx: 1024 }]);
    expect(result.selectedSize).toBe("");
    expect(result.inheritedLabel).toBe("3:4");
    expect(result.inheritedCanvas).toBeNull();
  });
  it("历史媒体比例及数量可以继承，v3明确清空后不复活", () => {
    const legacy = snapshot();
    legacy.schemaVersion = 2;
    delete legacy.profile.contentDefaults;
    legacy.profile.mediaPreferences = { image: { aspectRatio: "9:16", imageCount: 3 } };
    const options = [{ widthPx: 720, heightPx: 1280 }];
    expect(creativeImageControlDefaults(legacy, {}, options).selectedSize).toBe("720x1280");
    expect(creativeImageControlDefaults(legacy, {}, options).imageCount).toBe(3);
    legacy.schemaVersion = 3;
    legacy.profile.contentDefaults = {};
    const cleared = creativeImageControlDefaults(legacy, {}, options);
    expect(cleared.selectedSize).toBe("");
    expect(cleared.imageCount).toBe(1);
  });
  it("固定像素默认直接显示，本次清空覆写后回到账号默认", () => {
    const profile = snapshot();
    profile.profile.contentDefaults = { image: { canvas: { mode: "pixels", widthPx: 1280, heightPx: 720 } } };
    expect(creativeImageControlDefaults(profile, { widthPx: null, heightPx: null }, []).selectedSize).toBe("1280x720");
  });
  it("账号只覆盖数量时整组继承平台画布，平台更新不改账号覆盖", () => {
    const profile = snapshot();
    profile.profile.contentDefaults = { image: { imageCount: 3 } };
    profile.platformContentDefaults = { image: { canvas: { mode: "pixels", widthPx: 1280, heightPx: 720 }, imageCount: 6 } };
    const result = creativeImageControlDefaults(profile, {}, []);
    expect(result.selectedSize).toBe("1280x720");
    expect(result.imageCount).toBe(3);
    expect(result.canvasSource).toBe("platform");
    profile.platformContentDefaults.image!.canvas = { mode: "ratio", ratioWidth: 1, ratioHeight: 1 };
    const updated = creativeImageControlDefaults(profile, {}, [{ widthPx: 1024, heightPx: 1024 }]);
    expect(updated.selectedSize).toBe("1024x1024");
    expect(profile.profile.contentDefaults).toEqual({ image: { imageCount: 3 } });
  });
  it("本次缺失一个维度时不拼接默认画布", () => {
    const profile = snapshot();
    profile.platformContentDefaults = { image: { canvas: { mode: "pixels", widthPx: 1280, heightPx: 720 } } };
    const result = creativeImageControlDefaults(profile, { widthPx: 640 }, []);
    expect(result.selectedSize).toBe("");
    expect(result.inheritedCanvas).toBeNull();
    expect(result.explicitSize).toBe(true);
  });
});
