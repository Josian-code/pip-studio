<script setup lang="ts">
import { computed } from "vue";
import { Check, ChevronLeft, ChevronRight, RefreshCw, Search, X } from "lucide-vue-next";
import { PlatformLogo } from "@/entities/platform";
import { destinationLabel } from "@/shared/config/publishDestinations";
import { platformDirectoryEntry } from "@/features/account";
import { AppAlert, AppButton, AppInput } from "@/shared/ui";
import { deliveryLabel } from "../lib/publishChannels";
import type { SelectedTarget, PublishAccount } from "../lib/publishChannels";
import type { usePublishChannels } from "../model/runtime/usePublishChannels";
import { SCENE_PAGE_SIZE } from "../model/runtime/usePublishChannels";

const props = defineProps<{
  directory: ReturnType<typeof usePublishChannels>;
  targets: SelectedTarget[];
  disabled: boolean;
}>();
const emit = defineEmits<{ choose: [account: PublishAccount]; remove: [platformKey: string] }>();
const { channels, directoryError, directoryLoading, morePlatforms, platformFilter, platformQuery,
  accountLoading, accountPage, accountTotal, pageSize, accountQuery, accounts, checks, accountError } = props.directory;
const selected = computed(() => new Map(props.targets.map((value) => [value.account.platformKey, value])));
const accountRows = computed(() => accounts.value.map((account) => {
  const check = checks.value[account.id];
  const target = selected.value.get(account.platformKey);
  const choice = target?.account.id === account.id;
  const disabled = !check || (!check.scenes.length && check.total <= SCENE_PAGE_SIZE);
  const scene = check?.scenes[0];
  const label = !check ? "正在检查…" : disabled ? check.blocker : check.total > SCENE_PAGE_SIZE
    || check.scenes.length > 1 ? "选择发布方式" : scene ? destinationLabel(account.platformKey) || deliveryLabel(scene.deliveryAction) : "选择发布方式";
  const platform = channels.value.find((item) => item.platformKey === account.platformKey);
  const entry = platformDirectoryEntry(platform ?? { platformKey: account.platformKey, name: account.platformName });
  return { account, choice, disabled, label, entry, replacing: Boolean(target && !choice && !disabled) };
}).sort((left, right) => Number(left.disabled) - Number(right.disabled)));
</script>

<template>
  <div class="channel-picker">
    <div class="channel-toolbar">
      <h3>发布平台</h3>
      <form class="channel-search" role="search" aria-label="筛选发布平台" @submit.prevent="directory.loadPlatforms()">
        <AppInput v-model:value="platformQuery" placeholder="搜索平台" aria-label="搜索平台" />
        <AppButton html-type="submit" :icon="Search" aria-label="查询平台" :disabled="disabled || directoryLoading" />
      </form>
    </div>
    <AppAlert v-if="directoryError" type="warning" :message="directoryError" />
    <div class="channel-list" role="group" aria-label="发布平台">
      <AppButton type="text" class="channel-item" :aria-pressed="!platformFilter" :disabled="disabled"
        @click="directory.filterPlatform('')">全部账号</AppButton>
      <AppButton v-for="item in channels.filter(row => !row.blocker)" :key="item.platformKey"
        type="text" class="channel-item" :aria-pressed="platformFilter === item.platformKey" :disabled="disabled"
        @click="directory.filterPlatform(item.platformKey)">
        <PlatformLogo :entry="platformDirectoryEntry(item)" size="small" />
        <span>{{ item.name }} · {{ item.accountCount }}</span>
        <Check v-if="selected.has(item.platformKey)" aria-label="已选" />
      </AppButton>
    </div>
    <p v-if="!directoryLoading && channels.length && channels.every(row => row.blocker)" class="channel-hint">
      暂无可选平台。展开查看各平台原因，或在「社交媒体」中检查账号和授权。
    </p>
    <details v-if="channels.some(row => row.blocker)" :open="Boolean(platformQuery.trim())">
      <summary>暂不可用的平台（{{ channels.filter(row => row.blocker).length }}）</summary>
      <div class="channel-grid unavailable" role="group" aria-label="暂不可用的平台">
        <AppButton v-for="item in channels.filter(row => row.blocker)" :key="item.platformKey" type="text" disabled
          class="channel-row" :aria-label="`${item.name}，${item.blocker}`">
          <PlatformLogo :entry="platformDirectoryEntry(item)" size="small" />
          <span class="channel-copy"><strong>{{ item.name }}</strong>
            <span>{{ [destinationLabel(item.platformKey), item.blocker].filter(Boolean).join(" · ") }}</span>
          </span>
        </AppButton>
      </div>
    </details>
    <span v-if="directoryLoading" role="status">正在读取平台…</span>
    <span v-else-if="!channels.length && !directoryError">没有匹配的平台</span>
    <AppButton v-if="morePlatforms" type="link" :disabled="directoryLoading || disabled" @click="directory.nextPlatforms()">查看更多平台</AppButton>
    <div class="channel-toolbar">
      <h3>选择账号</h3>
      <form class="channel-search" role="search" aria-label="查找发布账号" @submit.prevent="directory.loadAccounts()">
        <AppInput v-model:value="accountQuery" aria-label="搜索账号" placeholder="搜索账号名称或方向" />
        <AppButton html-type="submit" :icon="Search" aria-label="查询账号" :disabled="disabled" />
      </form>
    </div>
    <span class="channel-hint">每个平台选一个账号。同平台改选会替换当前账号。</span>
    <AppAlert v-if="accountError" type="error" :message="accountError" />
    <div v-if="accounts.length" class="channel-grid" role="group" aria-label="发布账号">
      <AppButton v-for="row in accountRows" :key="row.account.id" class="channel-row" type="text"
        :aria-pressed="row.choice" :disabled="disabled || row.disabled"
        @click="row.choice ? emit('remove', row.account.platformKey) : emit('choose', row.account)">
        <PlatformLogo :entry="row.entry" size="small" />
        <span class="channel-copy">
          <strong>{{ row.account.name || "未命名账号" }}</strong>
          <span>{{ row.entry.label }} · {{ row.label }}</span>
          <span v-if="row.replacing">改用此账号</span>
        </span>
        <Check v-if="row.choice" class="channel-check" aria-label="已选" />
      </AppButton>
    </div>
    <span v-else-if="!accountLoading && !accountError" role="status">没有匹配的账号，可在「社交媒体」中添加。</span>
    <div class="channel-list">
      <AppButton v-if="accountTotal > pageSize" :icon="ChevronLeft" aria-label="上一页账号"
        :disabled="disabled || accountLoading || accountPage <= 1" @click="directory.loadAccounts(accountPage - 1)" />
      <span v-if="accountTotal > pageSize">第 {{ accountPage }} 页 · 共 {{ accountTotal }} 个账号</span>
      <AppButton v-if="accountTotal > pageSize" :icon="ChevronRight" aria-label="下一页账号"
        :disabled="disabled || accountLoading || accountPage * pageSize >= accountTotal" @click="directory.loadAccounts(accountPage + 1)" />
      <span v-if="accountLoading" role="status">正在核对账号与作品…</span>
      <AppButton v-else-if="accountError" :icon="RefreshCw" @click="directory.loadAccounts()">再试一次</AppButton>
      <AppButton v-if="platformFilter" type="link" :icon="X" :disabled="disabled" @click="directory.filterPlatform('')">取消平台筛选</AppButton>
    </div>
  </div>
</template>

<style scoped>
.unavailable { max-height: 280px; overflow-y: auto; }
.channel-picker { display: grid; gap: 12px; min-width: 0; }
.channel-toolbar, .channel-list, .channel-search { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; }
.channel-toolbar { justify-content: space-between; }
.channel-toolbar h3 { margin: 0; font-size: 16px; font-weight: 600; }
.channel-search { flex-wrap: nowrap; width: min(100%, 264px); }
.channel-search > :first-child { flex: 1; min-width: 0; }
.channel-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(100%, 244px), 1fr)); gap: 8px; }
.channel-list .channel-item, .channel-grid .channel-row {
  display: flex; height: auto; min-height: 40px; max-width: 100%; gap: 8px; padding: 8px 12px;
  text-align: left; white-space: normal; overflow-wrap: anywhere;
  border: 1px solid var(--studio-ui-border, hsl(var(--border))); border-radius: 12px;
}
.channel-grid .channel-row { justify-content: flex-start; min-height: 64px; }
.channel-grid .channel-row:disabled { opacity: 1; color: var(--studio-ui-text-secondary); background: hsl(var(--muted)); }
.channel-row:disabled :deep(.platform-logo-vue) { filter: grayscale(1); opacity: .65; }
.channel-grid .channel-row[aria-pressed="true"], .channel-list .channel-item[aria-pressed="true"] {
  background: var(--studio-ui-surface-muted, hsl(var(--muted))); border-color: var(--studio-ui-text);
}
.channel-copy { display: grid; gap: 2px; min-width: 0; }
.channel-copy strong { font-size: 14px; line-height: 20px; font-weight: 500; }
.channel-copy > span, .channel-hint, summary { font-size: 12px; line-height: 16px; color: var(--studio-ui-text-secondary); }
.channel-check { margin-left: auto; }
.unavailable { margin-top: 12px; }
summary { cursor: pointer; padding-block: 6px; }
</style>
