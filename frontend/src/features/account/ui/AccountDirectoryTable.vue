<script setup lang="ts">
import { Pencil, Trash2, UserRound } from "lucide-vue-next";
import { resolvePlatformLogoUrl } from "@/entities/platform";
import { AppButton, AppDataTable } from "@/shared/ui";
import type { PlatformAccountSummary } from "../api";
import { ACCOUNT_AUTHORIZATION_LABELS, ACCOUNT_CONTENT_TYPE_LABELS } from "../config/account-profile.constant";

defineProps<{ accounts: PlatformAccountSummary[]; deletingAccountId?: string | number | null | undefined; canManage?: boolean; busy?: boolean }>();
const emit = defineEmits<{ edit: [account: PlatformAccountSummary]; delete: [account: PlatformAccountSummary] }>();
/** 有界摘要列；完整画像和发送资格进入账号详情读取。 */
const columns = [
  { key: "identity", title: "账号", width: 200 },
  { key: "platform", title: "平台", width: 140 },
  { key: "positioning", title: "内容定位", minWidth: 220 },
  { key: "contentTypes", title: "支持形式", width: 160 },
  { key: "connection", title: "连接状态", width: 180 },
  { key: "actions", title: "操作", width: 200 },
];
function typesLabel(account: PlatformAccountSummary) {
  const selected = account.platformDeclaredContentTypes ?? [];
  return selected.map((type) => ACCOUNT_CONTENT_TYPE_LABELS[type] || type).join("、") || "平台暂未配置";
}
</script>

<template>
  <AppDataTable class="account-directory-table" :rows="accounts" :columns="columns" :min-width="1100">
    <template #cell-identity="{ record }">
      <div class="flex h-9 items-center gap-3">
        <img v-if="record.avatarUrl" :src="resolvePlatformLogoUrl(record.avatarUrl)" alt="账号头像" loading="lazy" referrerpolicy="no-referrer" class="h-9 w-9 shrink-0 rounded-full object-cover" />
        <span v-else class="flex h-9 w-9 shrink-0 items-center justify-center text-studio-secondary"><UserRound :size="24" aria-hidden="true" /></span>
        <div class="min-w-0 truncate">
          <AppButton type="link" class="!h-auto !max-w-full !p-0 truncate text-left" @click="emit('edit', record)">{{ record.name || "未命名账号" }}</AppButton>
        </div>
      </div>
    </template>
    <template #cell-platform="{ record }"><span class="block truncate" :title="record.platformName">{{ record.platformName }}</span></template>
    <template #cell-positioning="{ record }">
      <p class="max-w-80 truncate">{{ record.positioningSummary || record.topicPreview.join(" / ") || record.audienceSummary || "尚未配置" }}</p>
    </template>
    <template #cell-connection="{ record }">
      <span class="whitespace-nowrap">{{ ACCOUNT_AUTHORIZATION_LABELS[record.authStatus] || "状态待核实" }}</span>
    </template>
    <template #cell-contentTypes="{ record }">
      <span class="block truncate" :title="typesLabel(record)">{{ typesLabel(record) }}</span>
    </template>
    <template #cell-actions="{ record }">
      <div class="flex items-center gap-2 whitespace-nowrap">
        <AppButton size="small" :icon="Pencil" @click="emit('edit', record)">配置</AppButton>
        <AppButton v-if="canManage" size="small" danger :icon="Trash2" :disabled="busy || deletingAccountId === record.id" @click="emit('delete', record)">删除</AppButton>
      </div>
    </template>
  </AppDataTable>
</template>

<style scoped>
.account-directory-table :deep(td) {
  vertical-align: middle;
}
</style>
