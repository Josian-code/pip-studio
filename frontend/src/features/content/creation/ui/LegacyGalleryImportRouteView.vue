<script setup lang="ts">
import { Archive, ArrowLeft, Check, Image, RefreshCw } from "lucide-vue-next";
import { AppAlert, AppButton, AppConfirmModal, AppTextarea } from "@/shared/ui";
import CreativeGalleryDocument from "./CreativeGalleryDocument.vue";
import { useLegacyGalleryImportRuntime } from "../model/useLegacyGalleryImportRuntime";

const runtime = useLegacyGalleryImportRuntime();
const { workspaceId, available, document, snapshots, loading, busy, error, confirmation, complete,
  progress, canArchive, canAdopt, archivePending, itemPending, briefPending, handoff } = runtime;
</script>

<template>
  <main class="creative-workspace">
    <header class="creative-row creative-header">
      <h1><Image class="size-5" aria-hidden="true" />图片组审阅</h1>
      <div class="creative-row">
        <AppButton :icon="RefreshCw" :disabled="!available || busy || loading || itemPending || briefPending || archivePending"
          @click="runtime.reread">重新核对原件</AppButton>
        <AppButton :icon="ArrowLeft" :disabled="busy || loading" @click="runtime.back">返回编辑器</AppButton>
      </div>
    </header>
    <AppAlert v-if="!available" type="warning" message="请切回原工作空间和登录身份。" />
    <AppAlert v-if="error" type="error" :message="error" />
    <p v-if="loading" role="status">正在核对本次图片组…</p>
    <AppButton v-if="itemPending" :icon="RefreshCw" :loading="busy" :disabled="!available"
      @click="runtime.recoverItem">核对原采用结果</AppButton>
    <AppButton v-else-if="briefPending" :icon="RefreshCw" :loading="busy" :disabled="!available"
      @click="runtime.recoverBrief">核对原条件保存结果</AppButton>
    <section v-if="document && handoff" class="creative-input-section">
      <h2>{{ document.title || "未命名图片组" }}</h2>
      <label class="creative-field">
        <span>本次配文与标签</span>
        <AppTextarea :value="document.summary" :rows="6" readonly aria-label="本次配文与标签" />
      </label>
      <ol>
        <li v-for="(image, index) in snapshots" :key="`${index}:${image.assetId}`">
          {{ index + 1 }}. {{ handoff.images[index]?.name || image.fileName || "原图" }}
          · {{ image.image ? "不可变原件" : "待归档原件" }}
        </li>
      </ol>
      <AppButton v-if="!complete && !archivePending" :icon="Archive" :disabled="!canArchive"
        @click="runtime.askArchive">归档并迁入本次图片组</AppButton>
      <AppButton v-if="archivePending" :icon="RefreshCw" :loading="busy" :disabled="!canArchive"
        @click="runtime.archive">核对原归档并继续</AppButton>
      <p v-if="busy && archivePending" role="status">已核对 {{ progress }}/{{ snapshots.length }} 张原图</p>
      <CreativeGalleryDocument v-if="complete" :document="document" :workspace-id="workspaceId" read-only :saving="busy" />
      <AppButton :icon="Check" type="primary" :disabled="!canAdopt" @click="runtime.askAdopt">
        审阅并进入统一创作
      </AppButton>
    </section>
    <AppConfirmModal :open="confirmation === 'archive'" title="迁入本次图片组" tone="info"
      description="按当前图片顺序复制已登记原件，不修改旧文件。全部核对完成后迁入，不发送。"
      ok-text="归档原图" @confirm="runtime.archive" @cancel="runtime.cancelConfirmation" />
    <AppConfirmModal :open="confirmation === 'adopt'" title="采用本次完成稿" tone="info"
      description="保存标题、配文、标签和有序图片为统一创作工作稿。原稿保留，平台适配和最终发送仍需另行确认。"
      ok-text="采用到创作工作区" @confirm="runtime.adopt" @cancel="runtime.cancelConfirmation" />
    <AppConfirmModal :open="confirmation === 'leave'" title="离开图片组审阅" tone="info"
      description="未采用的交接不会保存为作品。原请求结果未知时请保留页面地址，不要重复采用。"
      ok-text="离开" @confirm="runtime.answerLeave(true)" @cancel="runtime.cancelConfirmation" />
  </main>
</template>

<style src="../styles/CreativeWorkspace.css"></style>
