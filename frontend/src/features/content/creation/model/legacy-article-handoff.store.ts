import { shallowRef } from "vue";
import { defineStore } from "pinia";

/** 当前打开页面的临时交接，不持久化正文、File 或身份到浏览器存储。 */
export interface LegacyArticleHandoff {
  id: string;
  workspaceId: string;
  operatorUserId: string;
  sourceContentItemId: string;
  title: string;
  summary: string;
  coverCleared: boolean;
  coverFile: File | null;
}

/** 仅保留一份原编辑页的本次字段，正式保存仍由版本 Owner 完成。 */
export const useLegacyArticleHandoffStore = defineStore("legacy-article-handoff", () => {
  const pending = shallowRef<LegacyArticleHandoff | null>(null);
  function stage(input: Omit<LegacyArticleHandoff, "id">) {
    if (![input.workspaceId, input.operatorUserId, input.sourceContentItemId]
      .every((value) => /^[1-9]\d{0,18}$/.test(value) && BigInt(value) <= 9223372036854775807n)) {
      throw new Error("原作品或工作空间定位无效，请刷新页面后重试");
    }
    const value = { ...input, id: crypto.randomUUID() };
    pending.value = value;
    return value.id;
  }
  function read(id: string, workspaceId: string, operatorUserId: string) {
    const value = pending.value;
    return value?.id === id && value.workspaceId === workspaceId && value.operatorUserId === operatorUserId
      ? value : null;
  }
  function discardForeign(workspaceId: string, operatorUserId: string) {
    if (pending.value && (pending.value.workspaceId !== workspaceId || pending.value.operatorUserId !== operatorUserId)) {
      pending.value = null;
    }
  }
  function discard(id: string) {
    if (pending.value?.id === id) pending.value = null;
  }
  return { stage, read, discard, discardForeign };
});
