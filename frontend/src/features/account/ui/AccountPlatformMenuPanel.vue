<script setup lang="ts">
import { computed } from "vue";
import { Folder, Layers3, RefreshCw, Search } from "lucide-vue-next";
import { PlatformLogo } from "@/entities/platform";
import { AppButton, AppInput, AppMenuItem } from "@/shared/ui";
import { appendQuery } from "@/shared/lib/query";
import { accountPlatformKey, platformDeliveryNotice, platformDirectoryEntry } from "../lib/platformDirectory";
import { ACCOUNT_PLATFORM_PAGE_SIZE, useAccountPlatformPicker } from "../model/runtime/useAccountPlatformPicker";
import { useAccountDirectoryStore } from "../model/state/account-directory.store";

const props = defineProps<{
  workspaceId: string | number | null | undefined;
  routeQuery: Record<string, unknown>;
}>();
const emit = defineEmits<{ "nav-click": [path: string] }>();
const directory = useAccountDirectoryStore();
const { records, query, page, totalCount, accountCount, loading, error, load, goTo } = useAccountPlatformPicker(() => ({
  workspaceId: props.workspaceId, visible: true, onlyMine: true, revision: directory.revision, includeAccountCount: true,
}));
const activePlatformKey = computed(() => accountPlatformKey(props.routeQuery["platform"]) || "all");
const activeView = computed(() => String(props.routeQuery["view"] || "accounts"));
const pageCount = computed(() => Math.max(1, Math.ceil(totalCount.value / ACCOUNT_PLATFORM_PAGE_SIZE)));
function navigate(platformKey: string) {
  emit("nav-click", appendQuery("/settings", { section: "accounts", platform: platformKey, view: "accounts" }));
}
</script>

<template>
  <div class="studio-social-menu-panel" :aria-busy="loading">
    <label class="studio-social-menu-search">
      <Search aria-hidden="true" />
      <AppInput v-model:value="query" type="search" :maxlength="100" class="studio-social-menu-search-input"
        placeholder="搜索已配置平台" aria-label="搜索已配置平台" />
    </label>
    <section class="studio-social-menu-section" aria-label="已配置平台">
      <div class="account-platform-menu-head">
        <strong>已配置平台</strong>
        <AppButton type="text" size="icon" aria-label="刷新平台目录" :disabled="loading" @click="load"><RefreshCw :size="16" /></AppButton>
      </div>
      <AppMenuItem class="studio-social-menu-item" :class="{ active: activeView !== 'matrix' && activePlatformKey === 'all' }" @click="navigate('all')">
        <span class="studio-social-menu-icon all" aria-hidden="true"><Layers3 /></span>
        <span>全部平台</span><small v-if="accountCount !== null">{{ accountCount }}</small>
      </AppMenuItem>
      <p v-if="error" class="studio-social-menu-empty" role="status">{{ error }}</p>
      <p v-else-if="loading" class="studio-social-menu-empty" role="status">正在读取平台</p>
      <template v-else>
        <AppMenuItem v-for="platform in records" :key="platform.platformKey" class="studio-social-menu-item"
          :class="{ active: activeView !== 'matrix' && activePlatformKey === platform.platformKey, 'record-only': platformDeliveryNotice(platform) }"
          :title="platformDeliveryNotice(platform) ? platform.name + ' · ' + platformDeliveryNotice(platform) + '，已有账号仍可维护' : platform.name"
          @click="navigate(platform.platformKey)">
          <PlatformLogo :entry="platformDirectoryEntry(platform)" size="small" :show-badge="false" />
          <span>{{ platform.name }}<span v-if="platformDeliveryNotice(platform)" class="sr-only">，{{ platformDeliveryNotice(platform) }}</span></span><small>{{ platform.accountCount }}</small>
        </AppMenuItem>
        <p v-if="!records.length" class="studio-social-menu-empty">{{ query.trim() ? "没有匹配的平台" : "暂无已配置平台" }}</p>
      </template>
      <div v-if="totalCount > ACCOUNT_PLATFORM_PAGE_SIZE" class="account-platform-menu-pager">
        <AppButton size="small" type="text" :disabled="loading || page <= 1" @click="goTo(page - 1)">上一页</AppButton>
        <span>{{ page }}/{{ pageCount }}</span>
        <AppButton size="small" type="text" :disabled="loading || page >= pageCount" @click="goTo(page + 1)">下一页</AppButton>
      </div>
    </section>
    <section class="studio-social-menu-section studio-social-menu-groups" aria-label="矩阵">
      <strong>矩阵</strong>
      <AppMenuItem class="studio-social-menu-item is-disabled" disabled title="暂未开放">
        <span class="studio-social-menu-icon folder" aria-hidden="true"><Folder /></span>
        <span>全部矩阵</span><small>0</small>
      </AppMenuItem>
      <p class="studio-social-menu-empty">暂无矩阵</p>
    </section>
  </div>
</template>

<style scoped>
.record-only :deep(.platform-logo-vue) { filter: grayscale(1); opacity: .68; }
.account-platform-menu-head { display: flex; align-items: center; justify-content: space-between; color: #75808a; font-size: 12px; line-height: 16px; }
.account-platform-menu-pager { display: flex; align-items: center; justify-content: center; gap: 4px; color: #75808a; font-size: 12px; line-height: 16px; }
</style>
