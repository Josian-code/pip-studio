<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from "vue";
import { Alert, Button, Tag } from "ant-design-vue";
import { probePlatformConnectivity } from "../api/social-platform.api";
import type { PlatformConnectivityResult } from "../api/social-platform.api";
const props = defineProps<{ platformKey: string }>();
const result = ref<PlatformConnectivityResult>();
const loading = ref(false);
const error = ref("");
let controller: AbortController | undefined;
const labels = { reachable: "网络可达", limited: "服务受限", failed: "连接失败", unsupported: "暂不支持" };
watch(
  () => props.platformKey,
  () => {
    controller?.abort();
    result.value = undefined;
    error.value = "";
    loading.value = false;
  }
);
onBeforeUnmount(() => controller?.abort());
async function probe() {
  if (loading.value) return;
  const current = new AbortController();
  controller = current;
  result.value = undefined;
  error.value = "";
  loading.value = true;
  try {
    const value = await probePlatformConnectivity(props.platformKey, current.signal);
    if (!current.signal.aborted) result.value = value;
  } catch (cause) {
    if (!current.signal.aborted) error.value = cause instanceof Error ? cause.message : "检测失败，请重试。";
  } finally {
    if (!current.signal.aborted) loading.value = false;
  }
}
</script>
<template>
  <section class="space-y-2 border-b border-border pb-4" aria-label="平台网络检测" aria-live="polite">
    <div class="flex flex-wrap items-center gap-3">
      <span class="text-sm font-medium">平台网络</span>
      <span class="text-xs text-muted-foreground">服务器到平台接口的网络连接</span>
      <Tag v-if="result" :color="result.status === 'reachable' ? 'green' : result.status === 'failed' ? 'red' : 'orange'">{{ labels[result.status] }}</Tag>
      <span v-if="result?.httpStatus" class="text-xs text-muted-foreground">HTTP {{ result.httpStatus }} · {{ result.elapsedMs }} ms</span>
      <Button size="small" :loading="loading" @click="probe">{{ result ? '重新检测' : '检测网络' }}</Button>
    </div>
    <p v-if="result" class="m-0 break-all text-xs text-muted-foreground">{{ result.endpoint || result.message }}<span v-if="result.status !== 'reachable' && result.endpoint"> · {{ result.message }}</span></p>
    <Alert v-if="error" type="error" show-icon :message="error" />
  </section>
</template>
