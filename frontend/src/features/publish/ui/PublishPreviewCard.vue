<script setup lang="ts">
import { AppCard, AppPhonePreview } from "@/shared/ui";

interface PublishPreviewCardProps {
  publishPreviewDoc?: string | undefined;
}

withDefaults(defineProps<PublishPreviewCardProps>(), {
  publishPreviewDoc: "",
});
</script>

<template>
  <AppCard class="page-panel publish-preview-card-vue" :bordered="false" title="排版预览">
    <AppPhonePreview body-class="publish-phone-preview-body">
      <iframe class="editor-preview-frame" :srcdoc="publishPreviewDoc"></iframe>
    </AppPhonePreview>
  </AppCard>
</template>
