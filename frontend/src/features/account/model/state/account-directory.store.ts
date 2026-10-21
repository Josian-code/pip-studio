import { ref } from "vue";
import { defineStore } from "pinia";

/** 只协调目录刷新，不保存账号或平台全集。 */
export const useAccountDirectoryStore = defineStore("accountDirectory", () => {
  const revision = ref(0);
  /** 仅本人的当前页面选择，不修改 Workspace 默认。 */
  const selectedAccount = ref<{ workspaceId: string; accountId: string } | null>(null);
  function select(workspaceId: string, accountId: string) {
    selectedAccount.value = { workspaceId, accountId };
  }
  function refresh() { revision.value += 1; }
  return { revision, selectedAccount, select, refresh };
});
