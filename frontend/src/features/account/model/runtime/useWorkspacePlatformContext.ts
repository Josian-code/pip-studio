import { onScopeDispose, ref, watch } from "vue";
import { pageWorkspacePlatforms } from "../../api/account-directory.api";
import type { WorkspacePlatformSummary } from "../../api/account-directory.api";
import { accountPlatformKey } from "../../lib/platformDirectory";

/** 精确解析当前平台名称和门禁，不借用激活账号或模糊查询的首条结果。 */
export function useWorkspacePlatformContext(target: () => {
  workspaceId: string | number | null | undefined;
  platformKey: string;
  visible: boolean;
  revision?: number;
}) {
  const platform = ref<WorkspacePlatformSummary | null>(null);
  const loading = ref(false);
  const error = ref("");
  let request = 0;
  let controller: AbortController | null = null;
  let disposed = false;
  async function load() {
    const value = target();
    const key = accountPlatformKey(value.platformKey);
    const current = ++request;
    controller?.abort(); platform.value = null; error.value = ""; loading.value = false;
    if (!value.visible || !value.workspaceId || !key || disposed) return;
    controller = new AbortController();
    const signal = controller.signal;
    loading.value = true;
    try {
      const result = await pageWorkspacePlatforms({
        workspaceId: String(value.workspaceId), platformKey: key, onlyMine: false, page: 1, size: 1,
      }, signal);
      if (current !== request || disposed) return;
      platform.value = result.records.find((item) => item.platformKey === key) || null;
    } catch (cause) {
      if (current === request && !signal.aborted && !disposed) {
        error.value = cause instanceof Error ? cause.message : "读取平台信息失败";
      }
    } finally { if (current === request && !disposed) loading.value = false; }
  }
  watch(() => {
    const value = target();
    return JSON.stringify([value.workspaceId, value.platformKey, value.visible, value.revision]);
  }, () => { void load(); }, { immediate: true, flush: "sync" });
  onScopeDispose(() => { disposed = true; request += 1; controller?.abort(); });
  return { platform, loading, error, load };
}
