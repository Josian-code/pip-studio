<script setup lang="ts">
import { Copy, RefreshCw } from "lucide-vue-next";
import { AppButton, AppModal } from "@/shared/ui";
import type { ContentDocument, ContentRevision } from "../api/content-revision.api";
import CreativeDocumentWorkspace from "./CreativeDocumentWorkspace.vue";

defineProps<{
  open: boolean;
  workspaceId: string;
  localDocument: ContentDocument;
  remoteRevision: ContentRevision | null;
  loaded: boolean;
  busy: boolean;
  canUseServer: boolean;
  canCopy: boolean;
  unresolvedSave: boolean;
}>();
const emit = defineEmits<{
  "update:open": [value: boolean];
  refresh: [];
  useServer: [];
  copyLocal: [];
}>();
</script>

<template>
  <AppModal
    :open="open"
    title="比较正文版本"
    size="fullscreen"
    body-class="creative-workspace"
    :closable="!busy"
    :mask-closable="!busy"
    @update:open="!busy && emit('update:open', $event)"
  >
    <div class="creative-comparison">
      <section class="creative-main-column">
        <h2>本地稿</h2>
        <CreativeDocumentWorkspace :workspace-id="workspaceId" :document="localDocument"
          read-only :saving="false" />
      </section>
      <section class="creative-main-column">
        <h2>服务器{{ remoteRevision?.status === "frozen" ? "定稿" : "工作稿" }}</h2>
        <p v-if="!loaded" role="status">{{ busy ? "正在读取服务器版本…" : "未能读取服务器版本，请重试。" }}</p>
        <CreativeDocumentWorkspace
          v-else-if="remoteRevision"
          :key="`${remoteRevision.contentBodyId}:${remoteRevision.bodyVersion}`"
          :workspace-id="workspaceId"
          :document="remoteRevision.document"
          read-only
          :saving="false"
        />
        <p v-else>服务器当前没有工作稿或定稿。</p>
      </section>
    </div>
    <p v-if="loaded && unresolvedSave && !canUseServer && !busy" role="status">
      原保存尚未确认，请先关闭比较并核对或重试原保存；也可以另存本地稿。
    </p>
    <template #footer>
      <div class="creative-row">
        <AppButton :icon="RefreshCw" :disabled="busy" @click="emit('refresh')">重新核对</AppButton>
        <AppButton :disabled="busy || !canUseServer" @click="emit('useServer')">使用服务器稿</AppButton>
        <AppButton :icon="Copy" :disabled="busy || !canCopy" @click="emit('copyLocal')">另存本地稿</AppButton>
        <AppButton :disabled="busy" @click="emit('update:open', false)">返回编辑</AppButton>
      </div>
    </template>
  </AppModal>
</template>
