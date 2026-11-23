<script setup lang="ts">
import { AppButton, AppSelect } from "@/shared/ui";
import { useInspirationSourceDetail, type InspirationSourceProps } from "../model/useInspirationSourceDetail";
import InspirationContentDetailBody from "./content/InspirationContentDetailBody.vue";
const props = defineProps<InspirationSourceProps & { selectable?: boolean; disabled?: boolean }>();
const emit = defineEmits<{ select: [] }>();
const { preview, title, detail, loading, error, sourceId, sourceOptions, load } = useInspirationSourceDetail(props, true);
</script>

<template>
  <section class="inspiration-source-detail" aria-label="灵感详情">
    <div v-if="selectable || $slots['navigation']" class="inspiration-source-detail-toolbar">
      <slot name="navigation" />
      <AppButton v-if="selectable" type="primary" :disabled="disabled" @click="emit('select')">选用</AppButton>
    </div>
    <div class="inspiration-source-detail-body">
      <InspirationContentDetailBody :detail="detail" :loading="loading" :error="error">
        <template #before-content>
          <div v-if="sourceOptions.length > 1" class="mb-4">
            <AppSelect :value="sourceId" :options="sourceOptions" aria-label="热点详情来源"
              @change="load(true, String($event))" />
          </div>
          <AppButton v-if="error" class="mb-4" @click="load(true, sourceId)">重新加载详情</AppButton>
        </template>
        <template #after-heading>
          <p v-if="detail && !detail.contentBody" class="inspiration-reader-summary">
            {{ detail.summary || '该来源暂未提供正文，可查看原文。' }}
          </p>
        </template>
        <template #empty>
          <h2 class="text-lg font-semibold">{{ title }}</h2>
          <p class="mt-4 whitespace-pre-wrap">{{ preview?.summary || '该灵感暂未提供正文。' }}</p>
        </template>
      </InspirationContentDetailBody>
      <a v-if="detail?.canonicalUrl || detail?.sourceUrl" class="mt-4 inline-block underline"
        :href="detail.canonicalUrl || detail.sourceUrl || undefined" target="_blank" rel="noopener noreferrer">查看原文</a>
    </div>
  </section>
</template>
