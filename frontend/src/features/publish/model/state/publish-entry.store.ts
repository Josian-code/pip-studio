import { defineStore } from "pinia";
import { shallowRef } from "vue";

type PublishEntry = { workspaceId: string; contentBodyId: string; bodyHash: string;
  creationAccountId: string | null; creationSceneKey: string | null };

/** 只有定稿页主动交接时可自动准备一次。刷新、粘贴链接和返回历史均只读。 */
export const usePublishEntryStore = defineStore("publishEntry", () => {
  const entry = shallowRef<PublishEntry | null>(null);
  function begin(value: PublishEntry) {
    entry.value = { workspaceId: value.workspaceId, contentBodyId: value.contentBodyId, bodyHash: value.bodyHash,
      creationAccountId: value.creationAccountId, creationSceneKey: value.creationSceneKey };
  }
  function take() {
    const value = entry.value;
    entry.value = null;
    return value;
  }
  return { begin, take };
});
