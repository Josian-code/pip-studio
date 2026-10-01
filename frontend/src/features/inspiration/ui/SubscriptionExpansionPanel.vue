<script setup lang="ts">
import { computed } from "vue";
import { RefreshCw, Sparkles } from "lucide-vue-next";
import { AppAlert, AppButton, AppSelect } from "@/shared/ui";
import type { useSubscriptionExpansionRuntime } from "../model/runtime/useSubscriptionExpansionRuntime";

const props = defineProps<{
  runtime: ReturnType<typeof useSubscriptionExpansionRuntime>;
  locked?: boolean;
  sourceLabel?: string;
}>();
const {
  snapshot, busy, error, requestId, selectedCandidateId, candidate, canPrepare, recoveredMissing, statusLabel,
} = props.runtime;
const directionOptions = computed(() => [
  { label: "直接用原灵感", value: "" },
  ...(snapshot.value?.candidates ?? []).map((item) => ({
    label: item.angleTitle, value: String(item.candidateId),
  })),
]);
</script>

<template>
  <section class="space-y-3" :aria-label="`${sourceLabel || '订阅'}创作方向`">
    <div class="flex flex-wrap items-center gap-2">
      <AppButton :loading="busy" :disabled="locked || !canPrepare" @click="runtime.prepare">
        <Sparkles aria-hidden="true" />
        {{ snapshot ? "新一轮方向" : "AI 给我几个方向" }}
      </AppButton>
      <AppButton v-if="requestId" :disabled="busy || locked" @click="runtime.recover">
        <RefreshCw aria-hidden="true" />
        恢复原任务
      </AppButton>
      <AppButton v-if="requestId && recoveredMissing" :disabled="busy || locked"
        @click="runtime.retryOriginalPrepare">
        重试原准备
      </AppButton>
      <AppButton v-if="requestId && recoveredMissing" :disabled="busy || locked"
        @click="runtime.discardMissingPrepare">
        放弃原准备
      </AppButton>
    </div>
    <AppAlert v-if="error" type="error" :message="error" show-icon />
    <template v-if="snapshot">
      <strong>{{ statusLabel }}</strong>
      <p>
        {{ snapshot.creationMode === "social" ? "社交媒体" : "通用创作" }} ·
        {{ snapshot.contentType === "image" ? "图片" : "图文" }}
        <span v-if="snapshot.accountId"> · 账号 {{ snapshot.accountId }}</span>
      </p>
      <p v-if="snapshot.userRequirements">{{ snapshot.userRequirements }}</p>
      <AppAlert v-if="snapshot.sourceIncomplete" type="warning"
        message="当前仅有部分来源材料，事实和授权仍需核对" show-icon />
      <AppButton v-if="snapshot.status === 'prepared'" type="primary" :loading="busy"
        :disabled="locked" @click="runtime.start">
        确认生成，最多 {{ snapshot.maximumQuotaUnits }} 额度
      </AppButton>
      <label v-if="snapshot.status === 'completed'" class="grid gap-2">
        <span>选择方向</span>
        <AppSelect v-model:value="selectedCandidateId" :options="directionOptions" :disabled="locked" />
      </label>
      <section v-if="candidate" class="space-y-2">
        <p>{{ candidate.coreViewpoint }}</p>
        <p>{{ candidate.audienceHint }} · {{ candidate.approach }}</p>
        <ul class="list-inside list-disc">
          <li v-for="(point, index) in candidate.outline" :key="index">{{ point }}</li>
        </ul>
        <AppAlert v-if="candidate.riskNotes.length" type="warning"
          :message="candidate.riskNotes.join('；')" show-icon />
      </section>
    </template>
  </section>
</template>
