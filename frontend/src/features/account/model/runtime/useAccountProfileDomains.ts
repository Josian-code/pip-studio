import { computed, ref, watchEffect } from "vue";
import { getAccountContentDomains } from "../../api";
import type { AccountContentDomain } from "../../api/account-profile.api";

/** 只读取公共内容分类；失败允许手填，不以旧的静态列表冒充当前字典。 */
export function useAccountProfileDomains() {
  const domains = ref<AccountContentDomain[]>([]);
  const error = ref(false);
  const loading = ref(false);
  const revision = ref(0);
  watchEffect(async (onCleanup) => {
    void revision.value;
    const controller = new AbortController();
    onCleanup(() => controller.abort());
    loading.value = true;
    error.value = false;
    try {
      const values = await getAccountContentDomains(controller.signal);
      if (!controller.signal.aborted) domains.value = values.filter((value) => value.enabled);
    } catch {
      if (!controller.signal.aborted) error.value = true;
    } finally {
      if (!controller.signal.aborted) loading.value = false;
    }
  });
  return {
    options: computed(() => domains.value.map(({ label }) => ({ label, value: label }))),
    error, loading, reload: () => revision.value++,
  };
}
