import { onMounted, ref } from "vue";

import {
  getAdminBatchPolicy,
  getAdminCatalogStatus,
  getAdminRetention,
  listAdminDependencies,
  listAdminProfiles,
  type AdminBatchPolicy,
  type AdminCatalogStatus,
  type AdminDependency,
  type AdminProfile,
  type AdminRetention,
} from "../../api";

export function useAdminSettingsRuntime() {
  const dependencies = ref<AdminDependency[]>([]);
  const retention = ref<AdminRetention[]>([]);
  const profiles = ref<AdminProfile[]>([]);
  const catalog = ref<AdminCatalogStatus | null>(null);
  const batchPolicy = ref<AdminBatchPolicy | null>(null);
  const loading = ref(true);
  const error = ref("");

  async function load() {
    loading.value = true;
    error.value = "";
    try {
      const [dependencyResult, retentionResult, profileResult, catalogResult, batchPolicyResult] =
        await Promise.all([
          listAdminDependencies(),
          getAdminRetention(),
          listAdminProfiles(),
          getAdminCatalogStatus(),
          getAdminBatchPolicy(),
        ]);
      dependencies.value = dependencyResult || [];
      retention.value = retentionResult || [];
      profiles.value = profileResult || [];
      catalog.value = catalogResult;
      batchPolicy.value = batchPolicyResult;
    } catch (reason) {
      error.value = reason instanceof Error ? reason.message : "系统配置加载失败";
    } finally {
      loading.value = false;
    }
  }

  onMounted(load);

  return {
    dependencies,
    retention,
    profiles,
    catalog,
    batchPolicy,
    loading,
    error,
    load,
  };
}
