<script setup lang="ts">
import { TaskMessageLink } from "@/features/execution/task";
import { BellFilledIcon, BellIcon } from "@/app/config/icons";
import { AppBadge, AppButton, AppPopover } from "@/shared/ui";
import type { ShellLayoutAlert } from "../types";

interface AlertCenterProps {
  alertCount?: number | undefined;
  alerts?: ShellLayoutAlert[] | undefined;
}

withDefaults(defineProps<AlertCenterProps>(), {
  alertCount: 0,
  alerts: () => [],
});

const emit = defineEmits<{
  dismiss: [item: ShellLayoutAlert];
  open: [item: ShellLayoutAlert];
}>();
</script>

<template>
  <AppPopover trigger="click" placement="rightBottom" overlay-class-name="studio-alert-popover">
    <template #default="{ open }">
      <AppButton
        class="studio-side-tool studio-alert-button"
        :class="{ open }"
        type="text"
        size="icon"
        aria-label="通知"
        data-tip="通知"
      >
        <span class="studio-side-icon-slot">
          <AppBadge
            class="studio-alert-badge"
            :count="alertCount"
            :offset="[-1, 3]"
            :number-style="{ backgroundColor: '#e5484d' }"
          >
            <BellIcon class="studio-rail-outline" />
            <BellFilledIcon class="studio-rail-solid" />
          </AppBadge>
        </span>
        <span>消息</span>
      </AppButton>
    </template>
    <template #content>
      <div class="studio-alert-panel">
        <div class="studio-alert-head">
          <strong>消息</strong>
          <span>{{ alertCount || 0 }} 件</span>
        </div>
        <TaskMessageLink />
        <div v-if="alerts.length" class="studio-alert-list">
          <article v-for="item in alerts" :key="item.id" class="studio-alert-item" :class="item.tone">
            <AppButton
              class="studio-alert-dismiss"
              type="text"
              size="small"
              aria-label="删除消息"
              @click.stop.prevent="emit('dismiss', item)"
            >
              ×
            </AppButton>
            <div>
              <div v-if="item.tags?.length" class="studio-alert-tags">
                <span v-for="tag in item.tags" :key="tag">{{ tag }}</span>
              </div>
              <strong>{{ item.title }}</strong>
              <p>{{ item.desc }}</p>
            </div>
            <AppButton class="studio-alert-action" type="text" size="small" @click="emit('open', item)">
              {{ item.actionLabel || "查看" }}
            </AppButton>
          </article>
        </div>
        <div v-else class="studio-alert-empty">暂无新消息</div>
      </div>
    </template>
  </AppPopover>
</template>
