import { describe, expect, it } from "vitest";
import { legacyCreationReturnLocation, legacyRecoveryLocation } from "./legacy-creation-recovery";

describe("旧任务只读入口", () => {
  it("保留旧 Command、来源和原文字段", () => {
    const original = { sourceType: "title", title: "个人故事", commandId: "9007199254740993" };
    const recovery = legacyRecoveryLocation(original, "article");
    expect(recovery).toEqual({
      path: "/creation/legacy-recovery", query: { ...original, legacyOrigin: "article" },
    });
    expect(legacyCreationReturnLocation(recovery!.query))
      .toEqual({ path: "/articles/new", query: original });
  });

  it("Job ID 与 Command ID 不互相转换，图片入口可原样返回", () => {
    const original = { sourceType: "link", sourceUrl: "https://example.com", taskId: "18", commandId: "19" };
    const recovery = legacyRecoveryLocation(original, "image");
    expect(recovery?.query).toEqual({ ...original, legacyOrigin: "image" });
    expect(legacyCreationReturnLocation(recovery!.query!)).toEqual({ path: "/stickers/new", query: original });
  });

  it("没有有效原键时不提供核对链接", () => {
    expect(legacyRecoveryLocation({ commandId: ["1", "2"] }, "article")).toBeNull();
    expect(legacyRecoveryLocation({ taskId: "0" }, "image")).toBeNull();
    expect(legacyCreationReturnLocation({ legacyOrigin: "other" })).toBeNull();
  });
});
