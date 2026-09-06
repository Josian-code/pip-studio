<script setup lang="ts">
import { computed } from 'vue';
import { Segmented } from 'ant-design-vue';
import { AudioLines, FileText, Image, Radio, Video } from 'lucide-vue-next';
import type { AdminSourcePreview } from '#/features/inspiration/api';

const props = defineProps<{ preview: AdminSourcePreview; type: string }>();
const emit = defineEmits<{ 'update:type': [string] }>();
const types = [
  { value: 'article', label: '文章', icon: FileText },
  { value: 'social', label: '社交', icon: Radio },
  { value: 'image', label: '图片', icon: Image },
  { value: 'audio', label: '音频', icon: AudioLines },
  { value: 'video', label: '视频', icon: Video },
];
const mediaView = computed(() => ['image', 'video'].includes(props.type));
function imageUrl(sample: AdminSourcePreview['samples'][number]) {
  const url =
    sample.imageUrl ||
    sample.media?.find((media) => media.type === 'image')?.sourceUrl ||
    '';
  return /^https?:\/\//i.test(url) ? url : '';
}
</script>

<template>
  <section class="min-w-0 border-t pt-4">
    <h3 class="mb-3 break-words text-base font-semibold">
      {{ preview.suggestedName }}
    </h3>
    <Segmented
      :value="type"
      :options="types"
      block
      class="mb-4 w-full"
      @update:value="emit('update:type', String($event))"
    >
      <template #label="{ value }">
        <span class="flex items-center justify-center gap-1">
          <component
            :is="types.find((item) => item.value === value)?.icon"
            :size="14"
          />
          {{ types.find((item) => item.value === value)?.label }}
        </span>
      </template>
    </Segmented>
    <div
      v-if="!preview.samples.length"
      class="py-8 text-center text-muted-foreground"
    >
      来源有效，暂时没有内容
    </div>
    <div
      v-else
      class="max-h-80 overflow-auto"
      :class="mediaView ? 'grid grid-cols-2 gap-3' : 'divide-y'"
    >
      <article
        v-for="(sample, index) in preview.samples"
        :key="`${sample.url}:${index}`"
        class="min-w-0 py-3"
        :class="mediaView ? '' : 'flex gap-3'"
      >
        <img
          v-if="imageUrl(sample)"
          :src="imageUrl(sample)"
          :alt="sample.title"
          referrerpolicy="no-referrer"
          class="rounded object-cover"
          :class="mediaView ? 'mb-2 aspect-video w-full' : 'h-16 w-20 shrink-0'"
        />
        <div class="min-w-0">
          <strong class="block break-words text-sm">{{ sample.title }}</strong>
          <p
            v-if="sample.summary"
            class="my-1 line-clamp-3 break-words text-xs text-muted-foreground"
          >
            {{ sample.summary }}
          </p>
          <small class="break-words text-muted-foreground"
            >{{ sample.author }} {{ sample.publishedAt }}</small
          >
        </div>
      </article>
    </div>
  </section>
</template>
