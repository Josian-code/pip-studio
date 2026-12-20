<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from "vue";
import { ListChecks } from "lucide-vue-next";
import { readImmutableImage } from "@/features/material";
import { AppButton } from "@/shared/ui";
import { handoffDestination } from "@/shared/config/publishDestinations";
import { getPublishHandoffArtifact, type PublishPlanResult } from "../api/publish-plan.api";
import { handoffContent, requireHandoffTarget } from "../lib/handoffContent";

const props = defineProps<{ result: PublishPlanResult; workspaceId: string; disabled: boolean }>();
const targets = computed(() => props.result.targets.filter(row => {
  const dest = handoffDestination(row.platformKey, row.sceneKey);
  return row.resultStatus === "handoffReady" && row.attemptId && row.deliveryAction === "handoff"
    && dest && dest.editor !== "app";
}));
const items = ref<Array<{ id: string; platform: string; kind: string; account: string; title: string;
  body: string; media: string }>>([]);
const pending = ref(false);
const errors = ref<string[]>([]);
let controller = new AbortController();
const urls = new Map<string, string>();

function clear() {
  controller.abort();
  controller = new AbortController();
  urls.forEach(url => URL.revokeObjectURL(url));
  urls.clear();
  pending.value = false;
  items.value = [];
  errors.value = [];
}

watch(() => JSON.stringify([props.workspaceId, props.result.planId, props.disabled,
  targets.value.map(row => [row.targetId, row.accountId, row.attemptId, row.sceneKey])]), clear, { flush: "sync" });
onBeforeUnmount(clear);

async function prepare() {
  if (pending.value || props.disabled) return;
  clear();
  const { signal } = controller;
  const workspaceId = props.workspaceId;
  const planId = props.result.planId;
  pending.value = true;
  for (const target of targets.value) {
    if (!target.attemptId || signal.aborted) continue;
    try {
      const data = await getPublishHandoffArtifact({ workspaceId, planId, planTargetId: target.targetId,
        attemptId: target.attemptId }, signal);
      if (signal.aborted) return;
      requireHandoffTarget(data, workspaceId, planId, target);
      const channel = handoffDestination(data.platformKey, data.sceneKey);
      const title = data.fields.find(field => field.key === "title")?.value;
      if (!channel || !title?.trim()) throw new Error("标题或交接方式不可用");
      const body = handoffContent(data);
      const media = [];
      for (const image of data.media) {
        if (image.contentType !== "image/jpeg" && image.contentType !== "image/png") throw new Error("图片类型不支持");
        const cacheKey = [image.assetId, image.checksum, image.contentType, image.sizeBytes, image.width, image.height].join("/");
        if (!urls.has(cacheKey)) {
          const blob = await readImmutableImage({ ...image, contentType: image.contentType, workspaceId, schemaVersion: 1 }, signal);
          if (signal.aborted) return;
          const url = URL.createObjectURL(blob);
          try {
            const preview = new Image();
            preview.src = url;
            await preview.decode();
            if (signal.aborted || preview.naturalWidth !== image.width || preview.naturalHeight !== image.height)
              throw new Error("原图尺寸不符");
          } catch (error) {
            URL.revokeObjectURL(url);
            throw error;
          }
          urls.set(cacheKey, url);
        }
        media.push({ url: urls.get(cacheKey), type: image.contentType, role: image.role, position: image.position });
      }
      items.value.push({ id: crypto.randomUUID(), platform: data.platformKey, kind: channel.kind,
        account: target.accountName, title, body, media: JSON.stringify(media) });
    } catch {
      if (!signal.aborted) errors.value.push(target.platformName);
    }
  }
  if (!signal.aborted) pending.value = false;
}
</script>

<template>
  <div v-if="targets.length" class="web-queue">
    <div class="flex flex-wrap items-center gap-2">
      <AppButton v-if="!items.length || pending" :icon="ListChecks" :loading="pending"
        :disabled="disabled || pending" @click="prepare">准备网页助手（{{ targets.length }}）</AppButton>
      <template v-else>
        <strong>已准备 {{ items.length }} 个网页目标</strong>
        <AppButton v-if="errors.length" size="small" @click="prepare">重新准备</AppButton>
        <AppButton type="text" size="small" @click="clear">清空助手</AppButton>
      </template>
    </div>
    <p v-if="items.length && !pending" role="status">
      保持本页打开，点击浏览器工具栏的「Pip 发布助手」选择平台。在目标编辑器再点一次助手填入内容。
    </p>
    <p v-else>一次读取已确认的交接材料，在各平台核对后提交。也可单独查看材料，手动复制或下载。</p>
    <p v-if="errors.length" role="alert">{{ errors.join("、") }} 读取失败，请查看对应交接材料。</p>
    <!-- 明确操作完成后才提供临时数据。页面关闭、身份或批次变化时撤销所有引用。 -->
    <div v-if="!pending && !disabled" hidden>
      <div v-for="item in items" :key="item.id" :data-pip-draft="item.id" :data-platform="item.platform"
        :data-kind="item.kind" :data-account="item.account" :data-title="item.title"
        :data-body="item.body" :data-media="item.media" />
    </div>
  </div>
</template>

<style scoped>
.web-queue { display: grid; gap: 8px; border-radius: 12px; padding: 14px; background: hsl(var(--muted)); }
.web-queue p { color: var(--studio-ui-text-secondary); font-size: 13px; margin: 0; line-height: 1.6; }
</style>
