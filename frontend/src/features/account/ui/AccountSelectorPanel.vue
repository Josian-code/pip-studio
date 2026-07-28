<script setup lang="ts">
import { Plus } from "lucide-vue-next";

import { AppCard, AppTag } from "@/shared/ui";

type AccountId = string | number;

type AccountItem = {
  id?: AccountId | undefined;
  name?: string | undefined;
  active?: boolean | undefined;
  topics?: string[] | undefined;
  wechatAuthor?: string | undefined;
};

interface AccountSelectorPanelProps {
  accounts?: AccountItem[] | undefined;
  selectedAccountId?: AccountId | null | undefined;
  creating?: boolean | undefined;
}

withDefaults(defineProps<AccountSelectorPanelProps>(), {
  accounts: () => [],
  selectedAccountId: null,
  creating: false,
});

const emit = defineEmits<{
  select: [id: AccountId];
  create: [];
}>();

function selectAccount(id: AccountItem["id"]) {
  if (id !== undefined) {
    emit("select", id);
  }
}
</script>

<template>
  <AppCard class="page-panel" :bordered="false" title="公众号列表">
    <div class="account-selector-panel-grid">
      <button
        v-for="item in accounts"
        :key="item.id"
        type="button"
        class="account-selector-panel-card"
        :class="{ active: !creating && selectedAccountId === item.id }"
        @click="selectAccount(item.id)"
      >
        <div class="account-selector-panel-head">
          <strong>{{ item.name }}</strong>
          <div class="account-selector-panel-tags">
            <AppTag v-if="item.active" color="green">当前</AppTag>
          </div>
        </div>
        <span>{{ item.topics?.length ? item.topics.slice(0, 3).join(" / ") : "还没设置主题方向" }}</span>
        <small>{{ item.wechatAuthor || "未填写作者" }}</small>
      </button>

      <button type="button" class="account-selector-panel-card add-card" @click="emit('create')">
        <Plus />
        <strong>新增公众号</strong>
        <small>创建新的独立工作区</small>
      </button>
    </div>

    <div v-if="!accounts.length" class="account-selector-panel-empty">
      还没有公众号，直接点上面的加号方框创建第一个。
    </div>
  </AppCard>
</template>

<style scoped src="../styles/AccountSelectorPanel.css"></style>
