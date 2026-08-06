import { onMounted, ref } from "vue";

import type { AppDataTableColumn } from "@/shared/ui";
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

  const dependencyColumns: AppDataTableColumn[] = [
    { key: "dependencyName", title: "依赖", minWidth: 170 },
    { key: "enabled", title: "开关", width: 80 },
    { key: "status", title: "状态", width: 110 },
    { key: "probe", title: "探针", width: 120 },
    { key: "affectedCapability", title: "影响能力", minWidth: 180 },
    { key: "fallbackCapability", title: "降级路径", minWidth: 180 },
    { key: "checkedTime", title: "检查时间", width: 160 },
  ];
  const profileColumns: AppDataTableColumn[] = [
    { key: "configType", title: "配置类型", width: 130 },
    { key: "configVersion", title: "版本", width: 110 },
    { key: "status", title: "档案状态", width: 110 },
    { key: "runtimeStatus", title: "运行状态", width: 130 },
    { key: "title", title: "说明", minWidth: 230 },
    { key: "updateTime", title: "更新时间", width: 160 },
  ];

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
    dependencyColumns,
    profileColumns,
    load,
  };
}
