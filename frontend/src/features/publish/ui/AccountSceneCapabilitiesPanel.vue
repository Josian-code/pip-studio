<script setup lang="ts">
import { computed } from "vue";
import { AppAlert, AppButton } from "@/shared/ui";
import { destinationFor, destinationLabel } from "@/shared/config/publishDestinations";
import PublisherGuide from "@/shared/ui/PublisherGuide.vue";
import { useAccountSceneCapabilities } from "../model/runtime/useAccountSceneCapabilities";
import type { PublishSceneCapability } from "../api/publish-capability.api";

const props = defineProps<{ workspaceId: string | number | null; accountId: string | number | null;
  revision: number; visible: boolean }>();
const target = computed(() => props.workspaceId && props.accountId
  ? { workspaceId: String(props.workspaceId), accountId: String(props.accountId), revision: props.revision, visible: props.visible } : null);
const { detail, loading, error, page, pageCount, reload } = useAccountSceneCapabilities(() => target.value);
/** 平台动作及回执含义，未知新值保留供核对。 */
const actionLabels: Record<string, string> = { saveDraft: "保存平台草稿", submit: "提交平台", handoff: "交接材料", export: "导出" };
const resultLabels: Record<string, string> = { draftSaved: "草稿已保存", accepted: "平台已受理", handedOff: "用户已报告交接", exported: "已导出" };
function gaps(scene: PublishSceneCapability) {
  return [...new Set([...scene.prepare.blockedReasons, ...scene.prepare.conditions,
    ...scene.submit.blockedReasons, ...scene.submit.conditions].map((reason) => reason.message))];
}
</script>

<template>
  <section class="space-y-4" aria-label="账号场景能力" :aria-busy="loading">
    <div class="flex items-center justify-between gap-3">
      <h3 class="text-[18px] font-semibold leading-[26px]">场景能力</h3>
      <AppButton v-if="accountId" size="small" :loading="loading" @click="reload">刷新场景</AppButton>
    </div>
    <p class="text-[14px] leading-5 text-studio-secondary">按当前账号、规则与已部署服务核验。成品、素材、声明和最终确认在发送前继续检查。</p>
    <p v-if="!accountId" class="text-[14px] leading-5 text-studio-secondary">保存账号后读取实际场景。</p>
    <p v-else-if="loading" role="status">正在读取场景能力</p>
    <AppAlert v-if="error" type="warning" :message="error" />
    <template v-if="detail">
      <div v-if="destinationFor(detail.platformKey)" class="flex flex-wrap items-center gap-3 text-[14px]">
        <PublisherGuide :platform-key="detail.platformKey" />
        <span>{{ destinationLabel(detail.platformKey) }} · 在平台登录后核对账号并提交，无需向工作台提供密码。</span>
      </div>
      <AppAlert v-for="reason in detail.directoryBlockers" :key="reason.code" type="info" :message="reason.message" />
      <p v-if="!detail.records.length" class="text-[14px] leading-5 text-studio-secondary">暂无已配置发送场景。账号资料和画像可保留，平台发送待接入。</p>
      <article v-for="scene in detail.records" :key="scene.sceneKey" class="rounded-lg border border-studio-line p-4">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <strong class="text-[16px] font-semibold leading-6">{{ scene.name }}</strong>
          <span class="text-[12px] leading-4">{{ scene.disabled ? "已暂停" : scene.canPrepare ? "可准备" : scene.prepare.status === "conditional" ? "需补齐条件" : "暂不可准备" }}</span>
        </div>
        <p class="mt-2 text-[14px] leading-5">{{ actionLabels[scene.deliveryAction] || scene.deliveryAction }} · 成功表示{{ resultLabels[scene.successMeaning] || scene.successMeaning }}</p>
        <p class="mt-1 text-[12px] leading-4 text-studio-secondary">{{ scene.ruleVersionNo ? `规则 v${scene.ruleVersionNo}` : "尚无生效规则" }} · {{ scene.canSubmit ? "本次检查可提交" : "提交条件尚需核验" }}</p>
        <ul v-if="gaps(scene).length" class="mt-3 list-disc space-y-1 pl-5 text-[14px] leading-5 text-studio-secondary">
          <li v-for="message in gaps(scene)" :key="message">{{ message }}</li>
        </ul>
      </article>
      <div v-if="pageCount > 1" class="flex items-center justify-center gap-3">
        <AppButton :disabled="loading || page <= 1" @click="page--">上一页</AppButton>
        <span>{{ page }} / {{ pageCount }}</span>
        <AppButton :disabled="loading || page >= pageCount" @click="page++">下一页</AppButton>
      </div>
    </template>
  </section>
</template>
