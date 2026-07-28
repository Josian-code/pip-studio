<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { Search, X } from "lucide-vue-next";

import { creationMenus, defaultCreationMenu } from "@/app/config/creation-launcher";
import type { CreationMenuKey, CreationMenuItem } from "@/app/config/creation-launcher";
import { PlatformGrid, platformEntries } from "@/entities/platform";
import type { PlatformEntry } from "@/entities/platform";
import { AppButton, AppInput, AppMenu, AppMenuItem, AppModal } from "@/shared/ui";

interface CreationLauncherProps {
  open?: boolean | undefined;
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
const launcherOpen = computed({
  get: () => props.open,
  set: (value) => emit("update:open", value),
});

watch(
  () => props.open,
  (open) => {
    if (open) activeKey.value = "featured";
  }
);

function openCreationItem(item: CreationMenuItem) {
  emit("update:open", false);
  emit("nav-click", item.path);
}

function openPlatformItem(item: PlatformEntry) {
  emit("update:open", false);
  emit("nav-click", item.mvpEnabled ? "/articles/new" : "/settings?tab=accounts");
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
            @click="activeKey = item.key"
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

      <section class="studio-creation-launcher-stage">
        <header class="studio-creation-launcher-search">
          <Search />
          <AppInput v-model:value="searchText" aria-label="搜索创作类型" placeholder="你想创作什么内容？" />
        </header>

        <section v-if="isSocialPanel" class="studio-creation-launcher-platforms" aria-label="社交媒体平台">
          <PlatformGrid
            class="studio-creation-launcher-platform-grid"
            :entries="platformEntries"
            @select="openPlatformItem"
          />
        </section>

        <div v-else class="studio-creation-launcher-content">
          <section class="studio-creation-launcher-quick" aria-label="快速操作">
            <strong class="studio-creation-launcher-section-title">快速操作</strong>
            <div class="studio-creation-launcher-quick-list">
              <AppButton
                v-for="item in activeMenu.items"
                :key="`quick-${activeMenu.key}-${item.label}`"
                type="text"
                @click="openCreationItem(item)"
              >
                <span
                  class="studio-creation-launcher-quick-icon"
                  :style="{ '--creation-icon-bg': activeMenu.iconBg, '--creation-icon-color': activeMenu.iconColor }"
                  aria-hidden="true"
                >
                  <component :is="activeMenu.icon" />
                </span>
                <span>{{ item.label }}</span>
              </AppButton>
            </div>
          </section>

          <section class="studio-creation-launcher-choice" aria-label="常用创作方式">
            <strong class="studio-creation-launcher-section-title">常用</strong>
            <div class="studio-creation-launcher-grid">
              <AppButton
                v-for="item in activeMenu.items"
                :key="`${activeMenu.key}-${item.label}`"
                type="text"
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
        </div>
      </section>
    </div>
  </AppModal>
</template>

<style scoped>
:global(.studio-creation-launcher-modal) {
  position: relative;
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
  grid-template-rows: 42px minmax(0, 1fr);
  gap: 26px;
  overflow: hidden;
  padding: 30px 88px 32px 18px;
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

.studio-creation-launcher-quick-list button {
  display: grid;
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

.studio-creation-launcher-platforms {
  display: grid;
  min-height: 0;
  align-content: start;
  justify-items: center;
  overflow-y: auto;
  overflow-x: hidden;
  padding: 4px 8px 22px 0;
  overscroll-behavior: contain;
  scrollbar-width: none;
}

.studio-creation-launcher-platforms::-webkit-scrollbar {
  display: none;
}

.studio-creation-launcher-platforms :deep(.platform-grid-vue) {
  --platform-grid-cell-size: clamp(80px, 6.2vw, 104px);
  --platform-grid-column-gap: clamp(22px, 2.15vw, 34px);
  --platform-grid-row-gap: clamp(22px, 2.5vh, 30px);
  --platform-grid-logo-radius: clamp(16px, 1vw, 18px);
  --platform-grid-logo-size: clamp(58px, 3.5vw, 68px);

  width: min(1120px, 100%);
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
  }

  .studio-creation-launcher-menu {
    grid-auto-flow: column;
    overflow-x: auto;
    padding: 18px;
  }

  .studio-creation-launcher-menu button {
    min-width: 132px;
  }

  .studio-creation-launcher-stage {
    grid-template-rows: 42px minmax(0, 1fr);
    overflow: hidden;
    padding: 22px;
  }

  .studio-creation-launcher-platforms {
    padding: 2px 0 18px;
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
