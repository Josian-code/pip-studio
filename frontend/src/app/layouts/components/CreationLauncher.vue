<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { TaskReferenceLink } from "@/features/execution/task";
import { FileText, Images, Search, X } from "lucide-vue-next";

import { creationMenus, defaultCreationMenu } from "@/app/config/creation-launcher";
import type { CreationMenu, CreationMenuKey, CreationMenuItem } from "@/app/config/creation-launcher";
import type { ShellLayoutSession } from "@/app/layouts/types";
import { CreationAccountPicker, useCreationLauncherRuntime } from "@/features/content/creation";
import { AppButton, AppConfirmModal, AppInput, AppMenu, AppMenuItem, AppModal } from "@/shared/ui";

interface CreationLauncherProps {
  open?: boolean | undefined;
  session: ShellLayoutSession;
}

const props = withDefaults(defineProps<CreationLauncherProps>(), {
  open: false,
});

const emit = defineEmits<{
  "update:open": [open: boolean];
  "nav-click": [path: string];
}>();

const activeKey = ref<CreationMenuKey>("featured");
const searchText = ref("");
const activeMenu = computed(() => creationMenus.find((item) => item.key === activeKey.value) || defaultCreationMenu);
const isSocialPanel = computed(() => activeKey.value === "social");
const isRecentPanel = computed(() => activeKey.value === "recent");
const launcherOpen = computed({
  get: () => props.open,
  set: (value) => emit("update:open", value),
});
const runtime = useCreationLauncherRuntime({
  open: computed(() => Boolean(props.open)),
  workspaceId: computed(() => String(props.session.activeWorkspaceId ?? "")),
  userId: computed(() => String(props.session.user?.["id"] ?? "")),
  canWrite: computed(() => Boolean(props.session.permissions?.includes("content.write"))),
  authenticated: computed(() => Boolean(props.session.authenticated)),
});
const filteredItems = computed(() =>
  activeMenu.value.items.filter((item) => item.label.includes(searchText.value.trim()))
);
const filteredRecent = computed(() =>
  runtime.recent.value.filter((item) => item.label.includes(searchText.value.trim()))
);
const showLauncherSearch = computed(() => !isSocialPanel.value);

watch(
  () => props.open,
  (open) => {
    if (open) {
      activeKey.value = "featured";
      searchText.value = "";
    }
  }
);
watch(activeKey, (key) => {
  if (key === "social") searchText.value = "";
});

function openCreationItem(item: CreationMenuItem) {
  if (item.disabled || !item.preset || !props.session.activeWorkspaceId) return;
  emit("update:open", false);
  emit("nav-click", runtime.pathFor(item.preset));
}

function selectMenu(item: CreationMenu) {
  activeKey.value = item.key;
}

function openAccount(accountId: string) {
  if (!props.session.activeWorkspaceId) return;
  emit("update:open", false);
  emit("nav-click", runtime.pathFor({ mode: "social", accountId }));
}


function openRecord(record: (typeof runtime.recent.value)[number]) {
  emit("update:open", false);
  emit("nav-click", runtime.pathForRecord(record));
}


function manageAccounts() {
  emit("update:open", false);
  emit("nav-click", "/settings?section=accounts");
}
</script>

<template>
  <AppModal
    v-model:open="launcherOpen"
    centered
    :closable="false"
    :footer="null"
    :width="'min(1440px, calc(100vw - 112px))'"
    class="studio-creation-launcher-modal"
  >
    <div class="studio-creation-launcher">
      <AppButton
        class="studio-creation-launcher-close"
        type="text"
        size="icon"
        aria-label="关闭创作弹框"
        @click="emit('update:open', false)"
      >
        <X />
      </AppButton>
      <aside class="studio-creation-launcher-menu">
        <h2>创建内容</h2>
        <AppMenu aria-label="创作菜单">
          <AppMenuItem
            v-for="item in creationMenus"
            :key="item.key"
            :class="{ active: activeKey === item.key }"
            @click="selectMenu(item)"
          >
            <span
              class="studio-creation-launcher-menu-icon"
              :style="{ '--creation-icon-bg': item.iconBg, '--creation-icon-color': item.iconColor }"
              aria-hidden="true"
            >
              <component :is="item.icon" />
            </span>
            <span>{{ item.label }}</span>
          </AppMenuItem>
        </AppMenu>
      </aside>

      <section class="studio-creation-launcher-stage"
        :class="{ 'studio-creation-launcher-stage--with-search': showLauncherSearch, 'studio-creation-launcher-stage--social': isSocialPanel }">
        <header v-if="showLauncherSearch" class="studio-creation-launcher-search">
          <Search />
          <AppInput v-model:value="searchText" aria-label="搜索创作方式或账号"
            placeholder="搜索创作方式或账号" />
        </header>

        <CreationAccountPicker v-if="isSocialPanel" :runtime="runtime"
          :context-key="`${session.activeWorkspaceId}:${session.authenticated}:${session.user?.['id']}`"
          @select="openAccount($event.id)" @manage="manageAccounts" />

        <section v-else-if="isRecentPanel" class="studio-creation-launcher-content" aria-label="最近创作">
          <div class="flex items-center justify-between gap-4">
            <strong class="studio-creation-launcher-section-title">最近创作</strong>
            <AppButton v-if="runtime.recent.value.length" type="text" danger
              :loading="runtime.collectingDeletes.value" :disabled="!runtime.canDeleteRecent.value"
              @click="runtime.askDeleteAllRecent">全部删除</AppButton>
          </div>
          <p v-if="runtime.recentLoading.value" role="status">正在读取最近创作…</p>
          <p v-if="runtime.recentError.value" role="status">{{ runtime.recentError.value }}</p>
          <ul class="studio-creation-launcher-accounts">
            <li v-for="record in filteredRecent" :key="record.recordId" class="studio-creation-launcher-recent-item">
              <button type="button" class="studio-creation-launcher-recent-open" @click="openRecord(record)">
                <strong>{{ record.label || "未命名创作" }}</strong>
                <span>{{ record.contentType === "image" ? "图片" : "图文" }} · {{
                  record.hasFrozenBody ? "已保存定稿" : record.hasWorkingBody ? "继续编辑" : "继续补充条件"
                }}</span>
              </button>
              <TaskReferenceLink :item-id="record.contentItemId" :command-id="record.commandId"
                class="ml-2" @open="emit('update:open', false)" />
              <AppButton
                class="studio-creation-launcher-recent-remove"
                type="text"
                size="icon"
                :icon="X"
                :disabled="!runtime.canDeleteRecent.value"
                :aria-label="`删除${record.label || '未命名创作'}`"
                title="删除对应作品或草稿"
                @click.stop="runtime.askDeleteRecent(record)"
              />
            </li>
          </ul>
          <p v-if="!runtime.recentLoading.value && !runtime.recentError.value && !filteredRecent.length">
            暂无最近创作，开始 AI 创作后会显示在这里。
          </p>
        </section>
        <div v-else class="studio-creation-launcher-content">
          <section
            v-if="activeKey === 'featured' && (runtime.recentLoading.value || runtime.recentError.value || filteredRecent.length)"
            class="studio-creation-launcher-quick"
            aria-label="最近创作"
          >
            <div class="flex items-center justify-between gap-4">
              <strong class="studio-creation-launcher-section-title">最近创作</strong>
              <AppButton v-if="runtime.recent.value.length" type="text" danger
                :loading="runtime.collectingDeletes.value" :disabled="!runtime.canDeleteRecent.value"
                @click="runtime.askDeleteAllRecent">全部删除</AppButton>
            </div>
            <p v-if="runtime.recentLoading.value" role="status">正在读取最近创作…</p>
            <p v-if="runtime.recentError.value" role="status">{{ runtime.recentError.value }}</p>
            <div class="studio-creation-launcher-quick-list">
              <div
                v-for="record in filteredRecent.slice(0, 4)"
                :key="`quick-${record.recordId}`"
                class="studio-creation-launcher-quick-item"
              >
                <AppButton type="text" class="studio-creation-launcher-quick-open" @click="openRecord(record)">
                  <span
                    class="studio-creation-launcher-quick-icon"
                    :style="{ '--creation-icon-bg': activeMenu.iconBg, '--creation-icon-color': activeMenu.iconColor }"
                    aria-hidden="true"
                  >
                    <component :is="record.contentType === 'image' ? Images : FileText" />
                  </span>
                  <span class="studio-creation-launcher-quick-label">{{ record.label || "未命名创作" }}</span>
                </AppButton>
                <AppButton
                  class="studio-creation-launcher-recent-remove"
                  type="text"
                  size="icon"
                  :icon="X"
                  :disabled="!runtime.canDeleteRecent.value"
                  :aria-label="`删除${record.label || '未命名创作'}`"
                  title="删除对应作品或草稿"
                  @click.stop="runtime.askDeleteRecent(record)"
                />
              </div>
            </div>
          </section>

          <section class="studio-creation-launcher-choice" aria-label="创作方式">
            <strong class="studio-creation-launcher-section-title">创作方式</strong>
            <div class="studio-creation-launcher-grid">
              <AppButton
                v-for="item in filteredItems"
                :key="`${activeMenu.key}-${item.label}`"
                type="text"
                :disabled="item.disabled"
                @click="openCreationItem(item)"
              >
                <span
                  class="studio-creation-launcher-card-media"
                  :style="{ '--creation-icon-bg': activeMenu.iconBg, '--creation-icon-color': activeMenu.iconColor }"
                  aria-hidden="true"
                >
                  <component :is="activeMenu.icon" />
                </span>
                <strong>{{ item.label }}</strong>
                <span>{{ activeMenu.body }}</span>
              </AppButton>
            </div>
          </section>
          <p v-if="!filteredItems.length && !(activeKey === 'featured' && filteredRecent.length)">
            没有匹配的创作方式。
          </p>
        </div>
      </section>
    </div>
  </AppModal>
  <AppConfirmModal
    v-model:open="runtime.deleteOpen.value"
    :title="runtime.deleteAll.value ? '删除全部最近创作' : '删除创作'"
    :description="runtime.deleteError.value || '将删除对应作品或草稿，删除后无法继续编辑。已有发布记录和引用的素材会保留。'"
    :target="runtime.deleteAll.value ? `当前空间共 ${runtime.deleteTargets.value.length} 条最近创作` : runtime.deleteTarget.value?.label || '未命名创作'"
    :confirm-loading="runtime.deleting.value"
    :ok-text="runtime.deleteAll.value ? '全部删除' : '删除'"
    @confirm="runtime.confirmDeleteRecent"
  />
</template>

<style scoped>
:global(.studio-creation-launcher-modal) {
  overflow: hidden;
  padding: 0;
  border: 0;
  border-radius: 28px;
  box-shadow: 0 28px 90px rgb(29 29 31 / 24%);
}

.studio-creation-launcher {
  position: relative;
  display: grid;
  height: min(860px, calc(100dvh - 72px));
  min-height: 0;
  grid-template-columns: 254px minmax(0, 1fr);
  background: #fff;
}

.studio-creation-launcher-close {
  position: absolute;
  top: 18px;
  right: 18px;
  z-index: 2;
  display: grid;
  width: 34px;
  height: 34px;
  place-items: center;
  border: 0;
  border-radius: 999px;
  background: #fff;
  color: #1d1d1f;
  cursor: pointer;
  padding: 0;
}

.studio-creation-launcher-close:hover {
  background: #f2f2f4;
}

.studio-creation-launcher-close svg {
  width: 18px;
  height: 18px;
}

.studio-creation-launcher-menu {
  display: grid;
  align-content: start;
  gap: 6px;
  background: #fff;
  padding: 30px 14px 30px 28px;
}

.studio-creation-launcher-menu h2 {
  margin: 0 0 18px;
  color: #111;
  font-size: 26px;
  font-weight: 700;
  line-height: 1.1;
}

.studio-creation-launcher-menu button {
  display: grid;
  grid-template-columns: 30px minmax(0, 1fr);
  align-items: center;
  gap: 10px;
  border: 0;
  border-radius: 14px;
  background: transparent;
  color: #1d1d1f;
  cursor: pointer;
  font-size: 14px;
  line-height: 1.15;
  padding: 10px 12px 10px 10px;
  text-align: left;
}

.studio-creation-launcher-menu button:hover,
.studio-creation-launcher-menu button.active {
  background: var(--studio-shell-popover-hover-bg);
}

.studio-creation-launcher-menu button:hover .studio-creation-launcher-menu-icon,
.studio-creation-launcher-menu button.active .studio-creation-launcher-menu-icon {
  transform: scale(1.03);
}

.studio-creation-launcher-menu-icon {
  display: inline-grid;
  width: 24px;
  height: 24px;
  place-items: center;
  border-radius: 8px;
  background: var(--creation-icon-bg);
  color: var(--creation-icon-color);
  transition: transform 180ms ease;
}

.studio-creation-launcher-menu-icon svg,
.studio-creation-launcher-quick-icon svg,
.studio-creation-launcher-card-media svg {
  display: block;
  width: 15px;
  height: 15px;
  stroke-width: 2.15;
}

.studio-creation-launcher-stage {
  display: grid;
  min-height: 0;
  grid-template-rows: minmax(0, 1fr);
  gap: 26px;
  overflow: hidden;
  padding: 30px 88px 32px 18px;
}

.studio-creation-launcher-stage--with-search {
  grid-template-rows: 42px minmax(0, 1fr);
}

.studio-creation-launcher-search {
  display: flex;
  height: 42px;
  align-items: center;
  gap: 10px;
  border: 1px solid rgb(29 29 31 / 12%);
  border-radius: 12px;
  background: rgb(255 255 255 / 72%);
  padding: 0 14px;
}

.studio-creation-launcher-search:focus-within {
  border-color: rgb(29 29 31 / 16%);
  background: rgb(255 255 255 / 88%);
}

.studio-creation-launcher-search svg {
  width: 18px;
  height: 18px;
  color: #1d1d1f;
}

.studio-creation-launcher-search input {
  min-width: 0;
  flex: 1;
  border: 0;
  background: transparent;
  color: #1d1d1f;
  font-size: 14px;
  line-height: 20px;
  outline: 0;
  box-shadow: none;
}

.studio-creation-launcher-search :deep(.app-input) {
  min-width: 0;
  flex: 1;
  border: 0;
  background: transparent;
  box-shadow: none;
  color: #1d1d1f;
  font-size: 14px;
  line-height: 20px;
  outline: 0;
  padding-right: 0;
  padding-left: 0;
}

.studio-creation-launcher-search :deep(.app-input:focus),
.studio-creation-launcher-search :deep(.app-input:focus-visible) {
  box-shadow: none;
}

.studio-creation-launcher-stage strong {
  color: #111;
}

.studio-creation-launcher-content {
  display: grid;
  min-height: 0;
  align-content: start;
  gap: 32px;
  overflow-y: auto;
  overflow-x: hidden;
  padding-right: 4px;
  overscroll-behavior: contain;
  scrollbar-width: none;
}

.studio-creation-launcher-content::-webkit-scrollbar {
  display: none;
}

.studio-creation-launcher-quick,
.studio-creation-launcher-choice {
  display: grid;
  gap: 16px;
}

.studio-creation-launcher-section-title {
  font-size: 16px;
  line-height: 1.2;
}

.studio-creation-launcher-quick-list {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 108px));
  gap: 20px;
}

.studio-creation-launcher-quick-open {
  display: grid;
  width: 100%;
  height: auto;
  min-width: 0;
  justify-items: center;
  gap: 10px;
  border: 0;
  background: transparent;
  color: #1d1d1f;
  cursor: pointer;
  font-size: 12px;
  line-height: 1.2;
}

.studio-creation-launcher-quick-item,
.studio-creation-launcher-recent-item {
  position: relative;
  min-width: 0;
}

.studio-creation-launcher-recent-remove {
  position: absolute;
  top: 4px;
  right: 4px;
  width: 24px;
  height: 24px;
  min-height: 0;
  padding: 4px;
  border: 1px solid var(--studio-border);
  border-radius: 999px;
  background: var(--studio-card-surface, #fff);
  color: var(--studio-text-secondary, #6e6e73);
}

.studio-creation-launcher-quick-item .studio-creation-launcher-recent-remove {
  top: 0;
  right: calc(50% - 36px);
}

.studio-creation-launcher-recent-remove:hover {
  background: var(--studio-shell-popover-hover-bg);
  color: var(--studio-text, #1d1d1f);
}

.studio-creation-launcher-quick-label {
  display: -webkit-box;
  max-width: 100%;
  overflow: hidden;
  overflow-wrap: anywhere;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

.studio-creation-launcher-quick-icon {
  display: inline-grid;
  width: 48px;
  height: 48px;
  place-items: center;
  border-radius: 15px;
  background: var(--creation-icon-bg);
  color: var(--creation-icon-color);
  box-shadow: inset 0 1px 0 rgb(255 255 255 / 62%);
  transition: transform 180ms ease;
}

.studio-creation-launcher-quick-icon svg {
  width: 24px;
  height: 24px;
}

.studio-creation-launcher-quick-list button:hover .studio-creation-launcher-quick-icon {
  transform: translateY(-1px);
}

.studio-creation-launcher-stage--social {
  padding: 0;
}

.studio-creation-launcher-accounts {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 230px), 1fr));
  gap: 12px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.studio-creation-launcher-recent-open {
  display: grid;
  width: 100%;
  min-width: 0;
  min-height: 110px;
  align-content: start;
  gap: 8px;
  border: 1px solid #e0e0e4;
  border-radius: 8px;
  background: #fff;
  padding: 14px 36px 14px 14px;
  color: #1d1d1f;
  text-align: left;
  cursor: pointer;
}

.studio-creation-launcher-recent-open:hover {
  border-color: #777;
}

.studio-creation-launcher-recent-open:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.studio-creation-launcher-recent-open > * {
  min-width: 0;
  overflow-wrap: anywhere;
}

.studio-creation-launcher-recent-open span {
  font-size: 12px;
  color: #555;
}

.studio-creation-launcher-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 18px;
}

.studio-creation-launcher-grid button {
  display: grid;
  height: auto;
  gap: 12px;
  min-height: 214px;
  align-content: start;
  border: 0;
  border-radius: 16px;
  background: #f5f5f7;
  color: #1d1d1f;
  cursor: pointer;
  padding: 22px;
  text-align: left;
}

.studio-creation-launcher-grid button:hover {
  background: #f0f0f3;
}

.studio-creation-launcher-grid button > span:last-child {
  color: #6e6e73;
  font-size: 12px;
  line-height: 1.45;
}

.studio-creation-launcher-card-media {
  display: inline-grid;
  width: 68px;
  height: 68px;
  place-items: center;
  border-radius: 20px;
  background: var(--creation-icon-bg);
  color: var(--creation-icon-color);
  box-shadow:
    inset 0 1px 0 rgb(255 255 255 / 72%),
    0 12px 24px rgb(35 35 54 / 8%);
  transition: transform 180ms ease;
}

.studio-creation-launcher-card-media svg {
  width: 31px;
  height: 31px;
}

.studio-creation-launcher-grid button:hover .studio-creation-launcher-card-media {
  transform: translateY(-2px);
}

@media (width <= 720px) {
  :global(.studio-creation-launcher-modal) {
    width: calc(100vw - 32px) !important;
  }

  .studio-creation-launcher {
    height: min(760px, calc(100vh - 48px));
    min-height: 0;
    grid-template-columns: 1fr;
    grid-template-rows: auto minmax(0, 1fr);
  }

  .studio-creation-launcher-menu {
    display: block;
    overflow-x: auto;
    padding: 18px 54px 8px 18px;
  }

  .studio-creation-launcher-menu h2 {
    margin-bottom: 8px;
    font-size: 20px;
    line-height: 28px;
  }

  .studio-creation-launcher-menu :deep(.app-menu) {
    flex-direction: row;
    gap: 4px;
  }

  .studio-creation-launcher-menu button {
    min-width: 112px;
    white-space: nowrap;
  }

  .studio-creation-launcher-stage {
    overflow: hidden;
    padding: 22px;
  }

  .studio-creation-launcher-stage--social {
    padding: 0;
  }

  .studio-creation-launcher-quick-list,
  .studio-creation-launcher-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .studio-creation-launcher-grid button {
    min-height: 180px;
  }
}
</style>
