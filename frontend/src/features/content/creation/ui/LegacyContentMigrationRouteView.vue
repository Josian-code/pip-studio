<script setup lang="ts">
import { computed } from "vue";
import { Archive, ArrowLeft, Check, FileText, RefreshCw } from "lucide-vue-next";
import { AppAlert, AppButton, AppConfirmModal, AppTextarea } from "@/shared/ui";
import CreativeDocumentWorkspace from "./CreativeDocumentWorkspace.vue";
import { contentWorkspaceRegistry } from "../model/content-workspace-registry";
import { useLegacyContentMigrationRuntime } from "../model/useLegacyContentMigrationRuntime";

const runtime = useLegacyContentMigrationRuntime();
const {
  workspaceId,
  available,
  source,
  draft,
  originalText,
  adopted,
  loading,
  busy,
  error,
  locked,
  pending,
  imageCount,
  canArchive,
  archivePending,
  archiveComplete,
  archiveProgress,
  coverRequired,
  coverPending,
  coverComplete,
  canArchiveCover,
  handoff,
  interacting,
  confirmation,
} = runtime;
const article = computed(() => (draft.value?.contentType === "article" && contentWorkspaceRegistry.resolve(draft.value) ? draft.value : null));
const gallery = computed(() => (draft.value?.contentType === "image" && contentWorkspaceRegistry.resolve(draft.value) ? draft.value : null));
const adoptDescription = computed(() =>
  [
    "原作品保持不变，转换稿将保存为可继续编辑的新工作稿，不会冻结或发送。",
    imageCount.value ? `请核对原文 ${imageCount.value} 张图片的位置与当前所选图片。` : "",
    gallery.value ? "请核对原图顺序与配文，原标签请核对后补入配文。" : "",
  ]
    .filter(Boolean)
    .join(" ")
);
</script>

<template>
  <main class="creative-workspace">
    <header class="creative-row creative-header">
      <h1><FileText class="size-5" aria-hidden="true" />历史作品审阅</h1>
      <div class="creative-row">
        <AppButton
          :icon="RefreshCw"
          :disabled="!available || busy || pending || archivePending || coverPending || loading"
          @click="runtime.reload"
          >重新读取原稿</AppButton
        >
        <RouterLink class="creative-row" :to="{ path: '/drafts' }"
          ><ArrowLeft class="size-4" aria-hidden="true" />返回作品</RouterLink
        >
      </div>
    </header>
    <AppAlert v-if="!available" type="warning" message="当前账号或空间与原作品不一致，请切回原工作空间。" />
    <AppAlert v-if="error" type="error" :message="error" />
    <p v-if="loading" role="status">正在读取历史正文…</p>
    <div v-if="pending" class="creative-input-section">
      <p>原采用结果待核对，当前转换稿已停止修改。</p>
      <AppButton :icon="RefreshCw" :loading="busy" :disabled="!available" @click="runtime.recover"
        >核对原采用结果</AppButton
      >
    </div>
    <AppButton v-if="adopted" :icon="Check" :disabled="!available || busy" @click="runtime.openAdopted"
      >进入已采用作品</AppButton
    >
    <template v-if="source && draft">
      <section class="creative-input-section">
        <h2>原作品 · {{ source.title || "未命名" }}</h2>
        <label class="creative-field">
          <span>{{ source.contentType === "article" ? "原始正文" : "原配文与标签" }}</span>
          <AppTextarea :value="originalText" :rows="8" readonly aria-label="原始正文" />
        </label>
        <p v-if="source.html">平台排版将重新适配。请核对转换稿，原文图片不会自动下载。</p>
        <AppAlert
          v-if="imageCount && !archiveComplete"
          type="warning"
          :message="`原文 ${imageCount} 张图片尚未迁入，转换稿中保留了原图位置。`"
        />
        <AppAlert
          v-if="article?.schemaVersion === 3 && !source.html && source.conversionHtml"
          type="warning"
          message="Markdown 已转换为待审阅富文本，原文仍保留，请核对段落、表格和图片位置。"
        />
        <template v-if="source.images.length">
          <p>原图 · {{ source.images.length }} 张</p>
          <ol>
            <li v-for="image in source.images" :key="`${source.contentBodyId}:${image.position}`">
              {{ image.position + 1 }}. {{ image.fileName || "原图" }}
              <span v-if="image.issue"> · {{ image.issue }}</span>
            </li>
          </ol>
          <AppButton
            v-if="!archiveComplete && !archivePending"
            :icon="Archive"
            :disabled="!canArchive"
            @click="runtime.askArchive"
            >归档并迁入原图</AppButton
          >
          <AppButton
            v-if="archivePending"
            :icon="RefreshCw"
            :loading="busy"
            :disabled="!canArchive"
            @click="runtime.archiveImages"
            >核对归档并继续</AppButton
          >
          <p v-if="busy && archivePending" role="status">
            已核对 {{ archiveProgress }}/{{ source.images.length }} 张原图
          </p>
          <p v-if="archiveComplete">原图已归档，请核对下方图片与位置。</p>
        </template>
        <AppAlert
          v-if="gallery && !source.images.length"
          type="warning"
          message="原稿没有完成的图片组，图片规划不会转换为原图，请选择真实图片并核对原标签。"
        />
        <template v-if="article && (coverRequired || coverPending || coverComplete)">
          <h2>封面</h2>
          <p>{{ handoff?.coverFile?.name || source.cover?.fileName || "原封面" }}</p>
          <AppAlert
            v-if="!handoff?.coverFile && source.cover?.issue && !coverComplete"
            type="warning"
            :message="source.cover.issue"
          />
          <AppButton
            v-if="!coverComplete && !coverPending"
            :icon="Archive"
            :disabled="!canArchiveCover"
            @click="runtime.askCover"
            >{{ handoff?.coverFile ? "保存并迁入本次封面" : "归档并迁入原封面" }}</AppButton
          >
          <AppButton
            v-if="coverPending"
            :icon="RefreshCw"
            :loading="busy"
            :disabled="!canArchiveCover"
            @click="runtime.archiveCover"
            >核对原封面处理结果</AppButton
          >
          <p v-if="coverComplete">封面已迁入，请核对下方转换稿。</p>
          <p v-else>采用前请迁入封面，或在转换稿中重新选择封面。</p>
        </template>
      </section>
      <section class="creative-input-section">
        <h2>转换稿</h2>
        <CreativeDocumentWorkspace
          v-if="draft"
          :key="source.contentBodyId"
          :document="draft"
          :workspace-id="workspaceId"
          :read-only="locked || Boolean(confirmation)"
          :saving="busy"
          :save-disabled="locked || coverRequired"
          @change="runtime.change"
          @save="runtime.askAdopt"
          @interaction-change="interacting = $event"
        />
        <AppButton :icon="Check" type="primary" :disabled="locked || coverRequired || interacting" @click="runtime.askAdopt"
          >审阅并采用</AppButton
        >
      </section>
    </template>
    <AppButton v-else-if="available && !loading && !pending && !adopted" :icon="RefreshCw" @click="runtime.restore"
      >重新读取</AppButton
    >
    <AppConfirmModal
      :open="confirmation === 'cover'"
      title="迁入封面"
      tone="info"
      :description="handoff?.coverFile
        ? '将本次选择或裁切的封面保存为不可变素材并迁入转换稿，不发送。采用前请核对图片。'
        : '将已核对的原封面复制为不可变素材并迁入转换稿，不覆盖原文件、不发送。'"
      ok-text="迁入封面"
      @confirm="runtime.archiveCover"
      @cancel="runtime.cancelConfirmation"
    />
    <AppConfirmModal
      :open="confirmation === 'archive'"
      title="归档并迁入历史原图"
      tone="info"
      description="原图复制为不可变素材，不修改旧文件。全部成功后按原稿位置迁入转换稿，不保存作品或发送。"
      ok-text="归档原图"
      @confirm="runtime.archiveImages"
      @cancel="runtime.cancelConfirmation"
    />
    <AppConfirmModal
      :open="confirmation === 'adopt'"
      title="采用审阅后的转换稿"
      tone="info"
      :description="adoptDescription"
      ok-text="采用到创作工作区"
      @confirm="runtime.adopt"
      @cancel="runtime.cancelConfirmation"
    />
    <AppConfirmModal
      :open="confirmation === 'leave'"
      title="离开历史作品审阅"
      tone="info"
      description="尚未采用的本地修改不会保存。若采用结果待核对，请保留原请求页面地址，不要重复采用。"
      ok-text="离开"
      @confirm="runtime.answerLeave(true)"
      @cancel="runtime.cancelConfirmation"
    />
  </main>
</template>

<style src="../styles/CreativeWorkspace.css"></style>
