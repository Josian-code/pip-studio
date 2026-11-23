<script setup lang="ts">
import { ref, watch } from "vue";
import { AppButton, AppModal } from "@/shared/ui";
import { formatInspirationFeedTime } from "../model/feed-presentation";
import { useInspirationSourceDetail, type InspirationSourceProps } from "../model/useInspirationSourceDetail";
import HotspotCover from "../hotspot/ui/HotspotCover.vue";
import InspirationSourceDetail from "./InspirationSourceDetail.vue";
const props = defineProps<InspirationSourceProps & {
  selectable?: boolean;
  disabled?: boolean;
  inspectExternally?: boolean;
}>();
const emit = defineEmits<{ select: []; inspect: [] }>();
const detailOpen = ref(false);
watch(() => [props.workspaceId, props.source.hotspotItemId, props.source.channelItemId], () => { detailOpen.value = false; });
const { preview, title, sourceLabel, error } = useInspirationSourceDetail(props);
</script>

<template>
  <article class="inspiration-picker-card studio-card-base studio-card-base--interactive">
    <button class="inspiration-picker-card-content" type="button"
      :aria-label="`查看灵感详情：${title}`" @click="inspectExternally ? emit('inspect') : detailOpen = true">
      <HotspotCover class="inspiration-picker-cover" :cover-url="preview?.coverUrl || undefined"
        :platform-logo-url="preview?.platformLogoUrl || undefined" :platform-name="sourceLabel" :title="title" />
      <span class="inspiration-picker-copy">
        <strong>{{ title }}</strong>
        <span v-if="preview?.summary" class="inspiration-picker-summary">{{ preview.summary }}</span>
        <span class="inspiration-picker-meta"><span>{{ sourceLabel }}</span>
          <time v-if="preview?.publishedTime">{{ formatInspirationFeedTime(preview.publishedTime) }}</time>
          <span v-if="error && !detailOpen">详情暂不可用，点击重试</span>
        </span>
      </span>
    </button>
    <div v-if="selectable || $slots['actions']" class="inspiration-picker-card-actions">
      <AppButton v-if="selectable" type="primary" size="small" :disabled="disabled" @click="emit('select')">选用</AppButton>
      <slot name="actions" />
    </div>
    <AppModal v-model:open="detailOpen" title="灵感详情" :width="1100" :footer="null">
      <InspirationSourceDetail v-if="detailOpen" :workspace-id="workspaceId" :source="source"
        :preview="preview || undefined" :selectable="selectable" :disabled="disabled" @select="emit('select')" />
    </AppModal>
  </article>
</template>

<style src="./InspirationPicker.css"></style>
<style src="./InspirationWorkspaceView.css"></style>
