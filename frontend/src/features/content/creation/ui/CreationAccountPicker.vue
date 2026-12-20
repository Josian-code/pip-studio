<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { refDebounced, useInfiniteScroll } from "@vueuse/core";
import { Layers3, Search } from "lucide-vue-next";
import { PlatformLogo } from "@/entities/platform";
import { AccountSummaryCard, platformDeliveryNotice, platformDirectoryEntry, type PlatformAccountSummary } from "@/features/account";
import { AppButton, AppInput, AppMenuItem } from "@/shared/ui";
import type { useCreationLauncherRuntime } from "../model/useCreationLauncherRuntime";

const props = defineProps<{
  runtime: ReturnType<typeof useCreationLauncherRuntime>;
  contextKey: string;
  disabled?: boolean;
  selectedAccountId?: string | null | undefined;
  selectionError?: string;
}>();
const emit = defineEmits<{ select: [account: PlatformAccountSummary]; manage: [] }>();
const runtime = props.runtime;
const platformSearch = ref("");
const searchText = ref("");
const debouncedPlatformSearch = refDebounced(platformSearch, 300);
const debouncedSearch = refDebounced(searchText, 300);
const platformViewport = ref<HTMLElement | null>(null);
const directoryViewport = ref<HTMLElement | null>(null);
const selectedPlatformNotice = computed(() => runtime.selectedPlatform.value ? platformDeliveryNotice(runtime.selectedPlatform.value) : "");
const platformTitle = computed(() => runtime.selectedPlatform.value?.name || "全部平台");
useInfiniteScroll(platformViewport, () => runtime.loadMorePlatforms(), {
  distance: 120,
  canLoadMore: () => runtime.hasMorePlatforms.value && !runtime.platformsLoading.value && !runtime.platformsError.value,
});
useInfiniteScroll(directoryViewport, () => runtime.loadMoreAccounts(), {
  distance: 120,
  canLoadMore: () => runtime.hasMoreAccounts.value && !runtime.accountsLoading.value && !runtime.accountsError.value,
});
watch(debouncedPlatformSearch, (query) => {
  runtime.platformQuery.value = query.trim();
  if (platformViewport.value) platformViewport.value.scrollTop = 0;
  void runtime.loadPlatforms();
});
watch(debouncedSearch, search);
watch(() => props.contextKey, () => {
  searchText.value = "";
  platformSearch.value = "";
  void runtime.loadAccounts();
}, { immediate: true, flush: "post" });
function search() {
  runtime.accountQuery.value = searchText.value.trim();
  if (directoryViewport.value) directoryViewport.value.scrollTop = 0;
  void runtime.loadAccounts();
}
function choosePlatform(key: string) {
  searchText.value = "";
  if (directoryViewport.value) directoryViewport.value.scrollTop = 0;
  runtime.choosePlatform(key);
}
</script>

<template>
        <section class="studio-creation-launcher-social" aria-label="社交媒体账号选择">
          <aside class="studio-creation-launcher-platform-menu studio-social-menu-panel" aria-label="平台筛选">
            <label class="studio-social-menu-search">
              <Search aria-hidden="true" />
              <AppInput v-model:value="platformSearch" type="search" :maxlength="100"
                placeholder="搜索平台" aria-label="搜索平台" />
            </label>
            <div ref="platformViewport" class="studio-social-menu-section studio-creation-launcher-platforms">
              <strong>社交媒体平台</strong>
              <AppMenuItem class="studio-social-menu-item" :class="{ active: !runtime.platformKey.value }"
                :aria-pressed="!runtime.platformKey.value" @click="choosePlatform('')">
                <span class="studio-social-menu-icon all" aria-hidden="true"><Layers3 /></span><span>全部平台</span>
              </AppMenuItem>
              <AppMenuItem v-for="platform in runtime.platforms.value" :key="platform.platformKey"
                class="studio-social-menu-item" :class="{ active: runtime.platformKey.value === platform.platformKey, 'record-only': platformDeliveryNotice(platform) }"
                :title="platformDeliveryNotice(platform) || platform.name"
                :aria-label="platform.name" :aria-pressed="runtime.platformKey.value === platform.platformKey"
                @click="choosePlatform(platform.platformKey)">
                <PlatformLogo :entry="platformDirectoryEntry(platform)" size="small" :show-badge="false" />
                <span>{{ platform.name }}</span><small>{{ platform.accountCount }}</small>
              </AppMenuItem>
              <p v-if="runtime.platformsLoading.value" class="studio-social-menu-empty" role="status">正在读取平台…</p>
              <div v-else-if="runtime.platformsError.value" class="studio-creation-launcher-load-error" role="status">
                <span>{{ runtime.platformsError.value }}</span>
                <AppButton @click="runtime.platforms.value.length ? runtime.loadMorePlatforms() : runtime.loadPlatforms()">重新读取平台</AppButton>
              </div>
              <p v-else-if="!runtime.platforms.value.length" class="studio-social-menu-empty">
                {{ platformSearch.trim() ? '没有匹配的平台' : '暂无社交媒体平台' }}
              </p>
            </div>
          </aside>
          <section class="studio-creation-launcher-account-panel" aria-label="账号列表">
            <header class="studio-creation-launcher-account-toolbar">
              <h3>{{ platformTitle }}</h3>
              <form class="studio-workspace-search-group" role="search" aria-label="搜索创作账号" @submit.prevent="search">
                <label class="studio-workspace-search">
                  <Search aria-hidden="true" />
                  <AppInput v-model:value="searchText" type="search" aria-label="搜索账号"
                    :placeholder="runtime.platformKey.value ? '搜索当前平台账号' : '搜索平台或账号名称'" />
                </label>
                <AppButton type="primary" html-type="submit">搜索</AppButton>
              </form>
            </header>
            <div ref="directoryViewport" class="studio-creation-launcher-account-results">
              <p v-if="selectedPlatformNotice" role="status">{{ selectedPlatformNotice }}，仍可按账号画像创作和保存作品。</p>
              <p v-if="selectionError" role="alert">{{ selectionError }}</p>
              <div class="studio-creation-launcher-accounts studio-creation-launcher-account-cards">
                <AccountSummaryCard v-for="account in runtime.accounts.value" :key="account.id"
                  class="studio-card-base--bordered" :account="account"
                  :platform-entry="platformDirectoryEntry(runtime.platforms.value.find((platform) => platform.platformKey === account.platformKey)
                    || { platformKey: account.platformKey, name: account.platformName })"
                  status-title="连接"
                  :status-label="account.authStatus === 'authorized' ? '已授权'
                    : account.catalogAvailable === false ? '平台待接入' : '发送前需核对连接'"
                  :disabled="disabled" :selected="selectedAccountId === account.id"
                  @activate="emit('select', account)" />
              </div>
              <p v-if="runtime.accountsLoading.value" role="status">正在读取账号…</p>
              <div v-else-if="runtime.accountsError.value" class="studio-creation-launcher-load-error" role="status">
                <span>{{ runtime.accountsError.value }}</span>
                <AppButton @click="runtime.accounts.value.length ? runtime.loadMoreAccounts() : runtime.loadAccounts()">重新读取账号</AppButton>
              </div>
              <div v-if="!runtime.accountsLoading.value && !runtime.accountsError.value && !runtime.accounts.value.length"
                class="studio-creation-launcher-platform-empty">
                <strong>{{ runtime.accountQuery.value ? '没有匹配的账号' : runtime.platformKey.value ? '这个平台还没有账号' : '还没有社交媒体账号' }}</strong>
                <template v-if="!runtime.accountQuery.value">
                  <span>先去社交媒体管理里新增账号，回来后就能继续定向创作。</span>
                  <AppButton type="primary" @click="emit('manage')">去新增账号</AppButton>
                </template>
              </div>
            </div>
          </section>
        </section>
</template>

<style scoped>
.record-only :deep(.platform-logo-vue) { filter: grayscale(1); opacity: .68; }

.studio-creation-launcher-social {
  display: grid;
  grid-template-columns: 220px minmax(0, 1fr);
  min-width: 0;
  min-height: 0;
}

.studio-creation-launcher-platform-menu {
  grid-template-rows: auto minmax(0, 1fr);
  min-width: 0;
  padding: 30px 14px 0;
  border-inline: 1px solid var(--studio-ui-line);
  background: #fff;
}

.studio-creation-launcher-platforms {
  overscroll-behavior: contain;
}

.studio-creation-launcher-platforms .studio-social-menu-item {
  flex-shrink: 0;
}

.studio-creation-launcher-account-panel {
  display: grid;
  grid-template-rows: auto minmax(0, 1fr);
  min-width: 0;
  min-height: 0;
}

.studio-creation-launcher-account-toolbar {
  display: grid;
  gap: 24px;
  padding: 30px 54px 20px 28px;
}

.studio-creation-launcher-account-toolbar h3 {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  line-height: 24px;
}

.studio-creation-launcher-account-toolbar .studio-workspace-search-group {
  --studio-workspace-search-input-width: 100%;

  display: flex;
  min-width: 0;
}

.studio-creation-launcher-account-toolbar .studio-workspace-search {
  flex: 1;
  min-width: 0;
}

.studio-creation-launcher-account-results {
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow-y: auto;
  padding: 4px 28px 28px;
  overscroll-behavior: contain;
}

.studio-creation-launcher-account-results:has(.studio-creation-launcher-platform-empty) {
  padding-block: 0;
}

.studio-creation-launcher-platform-empty span {
  color: #6e6e73;
  font-size: 13px;
  line-height: 20px;
}

.studio-creation-launcher-platform-empty {
  display: grid;
  flex: 1;
  min-height: 180px;
  align-content: center;
  justify-items: center;
  gap: 10px;
  padding: 24px 20px;
  color: #6e6e73;
  text-align: center;
}

.studio-creation-launcher-platform-empty strong {
  color: #1d1d1f;
  font-size: 18px;
  line-height: 26px;
}

.studio-creation-launcher-load-error {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.studio-creation-launcher-load-error > span {
  font-size: 13px;
  color: #555;
}

.studio-creation-launcher-accounts {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 230px), 1fr));
  align-content: start;
  gap: 12px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.studio-creation-launcher-account-cards {
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 240px), 1fr));
  gap: 16px;
}

@media (width <= 720px) {
  .studio-creation-launcher-social {
    grid-template-columns: 148px minmax(0, 1fr);
  }

  .studio-creation-launcher-platform-menu {
    padding: 16px 8px 0;
  }

  .studio-creation-launcher-account-toolbar {
    gap: 16px;
    padding: 16px;
  }

  .studio-creation-launcher-account-results {
    padding: 4px 16px 16px;
  }

  .studio-creation-launcher-account-toolbar .studio-workspace-search-group {
    flex-wrap: wrap;
  }

}

</style>
