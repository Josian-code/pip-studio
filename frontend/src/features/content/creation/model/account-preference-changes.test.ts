import { describe, expect, it } from "vitest";
import type { AccountProfile } from "@/features/account";
import { accountPreferenceChanges, applyAccountPreferenceChanges } from "./account-preference-changes";

function profile(): AccountProfile {
  return { positioning: "", domain: "", topics: ["生活"], audience: "大众", languageTag: "zh",
    writingPersona: "", writingStyle: "简洁", visualStyle: "",
    constraints: { tone: "", notes: "长期备注", avoidTerms: [], mustPreserve: ["保留来源"] } };
}

describe("explicit account preference changes", () => {
  it("ignores inherited values and production-only requirements", () => {
    expect(accountPreferenceChanges(profile(), { audience: null, writingStyle: "简洁",
      notes: "仅本次临时要求", widthPx: 1024, heightPx: 1024, imageCount: 5 })).toEqual([]);
  });

  it("shows explicit clearing of soft preferences but never removes preservation rules", () => {
    const changes = accountPreferenceChanges(profile(), { audience: "", mustPreserve: [] });
    expect(changes).toEqual([{ field: "audience", label: "目标受众", before: "大众", after: "" }]);
    const preservation = accountPreferenceChanges(profile(), { mustPreserve: ["新增声明"] });
    expect(preservation[0]?.after).toEqual(["保留来源", "新增声明"]);
  });

  it("applies only selected reviewed changes without mutating the original profile", () => {
    const original = profile();
    const changes = accountPreferenceChanges(original, { audience: "退休群体", topics: ["教育"], tone: "亲切" });
    const result = applyAccountPreferenceChanges(original, changes, ["audience", "tone"]);
    expect(result.audience).toBe("退休群体");
    expect(result.constraints.tone).toBe("亲切");
    expect(result.topics).toEqual(["生活"]);
    expect(result.constraints.notes).toBe("长期备注");
    expect(original).toEqual(profile());
  });
});
