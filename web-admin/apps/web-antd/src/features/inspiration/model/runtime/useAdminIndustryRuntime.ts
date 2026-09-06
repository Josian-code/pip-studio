import { onBeforeUnmount, onMounted, ref } from 'vue';
import { listAdminIndustries, type AdminIndustry } from '../../api';

/** 行业目录独立分页，旧请求和离开页签后的响应不覆盖当前结果。 */
export function useAdminIndustryRuntime() {
  const rows = ref<AdminIndustry[]>([]);
  const total = ref(0);
  const keyword = ref('');
  const enabled = ref<'active' | 'disabled' | undefined>();
  const page = ref(1);
  const pageSize = ref(20);
  const loading = ref(false);
  const error = ref('');
  let sequence = 0;
  async function load() {
    const request = ++sequence;
    loading.value = true;
    error.value = '';
    try {
      const result = await listAdminIndustries({
        keyword: keyword.value.trim(),
        enabled: enabled.value == null ? undefined : enabled.value === 'active',
        page: page.value,
        pageSize: pageSize.value,
      });
      if (request !== sequence) return;
      rows.value = result.records;
      total.value = result.totalCount;
    } catch (reason) {
      if (request === sequence)
        error.value = reason instanceof Error ? reason.message : '行业目录加载失败';
    } finally {
      if (request === sequence) loading.value = false;
    }
  }
  function search() {
    page.value = 1;
    void load();
  }
  function paginate(current: number, size: number) {
    page.value = size === pageSize.value ? current : 1;
    pageSize.value = size;
    void load();
  }
  onMounted(load);
  onBeforeUnmount(() => sequence++);
  return { rows, total, keyword, enabled, page, pageSize, loading, error, load, search, paginate };
}
