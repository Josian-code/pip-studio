<script setup lang="ts">
import { computed, watch } from "vue";
import { useRoute } from "vue-router";
import { useTaskFeedStore } from "@/features/execution/task";
import { Check, ChevronLeft, ChevronRight, Copy, Download, Share2, Plus, RefreshCw, RotateCcw, Send, ThumbsDown, X } from "lucide-vue-next";
import { AppAlert, AppButton, AppConfirmModal, AppInput, AppModal, AppSelect, AppTextarea } from "@/shared/ui";
import PublisherGuide from "@/shared/ui/PublisherGuide.vue";
import { handoffDestination } from "@/shared/config/publishDestinations";
import PublishWebQueue from "./PublishWebQueue.vue";
import PublishChannelPicker from "./PublishChannelPicker.vue";
import { deliveryLabel as actionLabel } from "../lib/publishChannels";
import { usePublishPlanRuntime } from "../model/runtime/usePublishPlanRuntime";

const runtime = usePublishPlanRuntime();
const taskFeed = useTaskFeedStore();
const route = useRoute();
const {
  workspaceId, canWrite, bodyId, busy, loading, error, uncertain, revision, plan, result, preview, review,
  reviewed, selectedTargets, singleWechatDraft, activeTarget, previewDoc, coverUrl, galleryUrls, mediaUrls,
  packageRecoveryAvailable,
  directory, recommendations, recommendationError,
  recommendationFeedbackCount, feedbackBusy, recommendationNotice,
  creationAccount, creationAccountNotice, creationAccountChanged,
  selectedAccount, selectedScene, scenes, scenePage, sceneTotal,
  editableValues, fieldLengths, confirmOpen, excludeOpen, readyToConfirm, canReviewCurrent, canExcludeCurrent, canReprepareCurrent,
  reconciliationOpen, reconciliationConfirmOpen, reconciliationTarget, reconciliationOutcome,
  reconciliationEvidence, reconciliationReference, reconciliationNote, reconciliationPending, retryingTarget,
  handoffOpen, handoffTarget, handoffMaterialsOpen, handoffLoading, handoffError,
  handoffArtifact, handoffMediaUrls, canReportHandoff, canShareHandoff, handoffSharing, handoffHint, telegramLength, telegramLimit, telegramText,
  testGrantId, prepareFailures,
} = runtime;
const destination = computed(() => handoffArtifact.value
  ? handoffDestination(handoffArtifact.value.platformKey, handoffArtifact.value.sceneKey) : null);
// 仅在从任务进入或选择新目标时定位，进度更新不打断阅读和核对。
watch(() => {
  const id = route.query["targetId"];
  return !loading.value && typeof id === "string" && result.value?.targets.some((item) => item.targetId === id)
    ? id : "";
}, (id) => {
  if (id) document.getElementById("publish-task-" + id)?.scrollIntoView({ block: "center" });
}, { flush: "post" });
const deliveryNotice = computed(() => {
  const targets = plan.value?.targets ?? [];
  const actions = [];
  if (targets.some((item) => item.platformKey === "telegram" && item.deliveryAction === "submit")) actions.push("Telegram 会向所选频道实际发送消息，订阅者可能立即看到。");
  if (targets.some((item) => item.deliveryAction === "saveDraft")) actions.push("草稿只会存入对应账号的草稿箱。");
  if (targets.some((item) => item.deliveryAction === "handoff")) actions.push("交接目标会生成材料，你可使用网页助手或客户端，在平台核对账号后提交。");
  return actions.join("") || "请核对每个账号的最终内容和对应操作。";
});
const planStateLabel = (status: string) => ({
  preparing: "准备中", awaitingConfirmation: "待确认", running: "执行中",
  partial: "部分完成", completed: "交付完成", needsAttention: "需要处理",
})[status] ?? "请核对各目标状态";
const resultLabel = (status: string) => ({
  pending: "等待执行", handoffReady: "交接材料已就绪", draftSaved: "平台草稿已保存",
  accepted: "平台已受理", handedOff: "用户报告已交接",
  underReview: "平台审核中", public: "平台已公开", rejected: "审核未通过", withdrawn: "平台已撤回",
  exported: "材料已导出", effectConfirmed: "人工核对存在平台效果",
  succeeded: "平台动作已完成", failed: "处理失败", unknown: "结果待核对",
  needsAttention: "回执与执行结果不一致",
})[status] ?? status;
/** 结果中心只解释当前事实，未知或失败都不自动产生新的平台动作。 */
const resultNextStep = (status: string) => ({
  pending: "任务仍在处理，请稍后重新读取结果。",
  handoffReady: "请在平台核对账号、正文和图片，完成操作后再报告交接。",
  draftSaved: "请到平台草稿箱核对；保存草稿不代表公开发布。",
  accepted: "平台已接收投稿，仍需等待审核或查询结果；不能视为公开。",
  underReview: "平台反馈正在审核；此时内容仍未公开。",
  public: "平台已反馈公开，请到对应账号核对展示效果。",
  rejected: "平台审核未通过；修改内容后需重新准备并确认。",
  withdrawn: "平台反馈内容已撤回；历史投稿记录仍保留。",
  handedOff: "此记录来自用户报告，不能证明平台账号、审核或公开状态。",
  exported: "请核对下载内容；导出不代表平台已收到。",
  effectConfirmed: "这是人工核对结论，非平台验证的公开回执。",
  succeeded: "查看平台回执；平台动作完成不代表公开发布。",
  failed: "请核对任务和平台侧结果；此处不会自动重发。",
  unknown: "先按尝试编号及平台引用核对平台结果；未证明无效果前不要重新发送。",
  needsAttention: "请联系管理员核对平台回执与执行记录；不要重新发送。",
})[status] ?? "请重新读取该目标的最新结果。";
const confirmActionLabel = (targets: Array<{ deliveryAction: string }>) => {
  const actions = [...new Set(targets.map((target) => target.deliveryAction))];
  if (actions.length === 1) {
    const action = actions[0];
    return ({
      saveDraft: "确认保存草稿",
      submit: "确认提交平台",
      handoff: "确认生成交接材料",
      export: "确认导出发布包",
    } as Record<string, string>)[action ?? ""] ?? "确认执行";
  }
  return "确认执行发布计划";
};
const wechatDraftPlan = computed(() => plan.value?.targets.length === 1
  && plan.value.targets[0]?.platformKey === "wechat_mp" && plan.value.targets[0].deliveryAction === "saveDraft");
function reviewFieldLabel(key: string) {
  const value = review.value;
  if (!value) return key;
  if (value.platformKey === "wechat_mp" || value.articleHtmlPreview || revision.value?.document.contentType === "image") {
    const labels: Record<string, string> = {
      title: "标题", author: "署名", digest: "摘要", content: value.articleHtmlPreview ? "正文" : "配文",
    };
    if (labels[key]) return labels[key];
  }
  return value.editableFields.find((field) => field.key === key)?.label || key;
}
</script>

<template>
  <main class="publish-plan" :aria-busy="busy || loading">
    <header class="publish-plan-heading">
      <div>
        <h1>发布准备</h1>
      </div>
      <div class="flex flex-wrap gap-2">
        <PublisherGuide />
        <AppButton :icon="RefreshCw" :disabled="busy || loading" @click="runtime.load()">重新读取</AppButton>
      </div>
    </header>
    <AppAlert v-if="error" type="error" show-icon :message="error" />
    <AppAlert v-if="uncertain" type="warning" show-icon :message="uncertain" />
    <AppButton v-if="uncertain && packageRecoveryAvailable" :icon="RefreshCw"
      :disabled="busy || loading" @click="runtime.recoverPackageRequest()">
      查询原发布包请求
    </AppButton>
    <p v-if="loading" role="status">正在读取发布准备信息…</p>
    <p v-if="!workspaceId">请先进入工作空间。</p>
    <template v-else-if="revision && !plan">
      <section class="publish-plan-section">
        <h2>定稿内容</h2>
        <strong>{{ revision.document.title }}</strong>
        <p>{{ revision.document.summary }}</p>
        <p>{{ revision.document.contentType === "image" ? "图片" : "图文" }}定稿</p>
        <details>
          <summary>技术详情</summary>
          <span>正文编号：{{ revision.contentBodyId }}</span>
        </details>
      </section>
      <section class="publish-plan-section">
        <h2>{{ retryingTarget ? "重新准备失败目标" : "发布到" }}</h2>
        <p v-if="creationAccount" role="status">
          原创作账号：{{ creationAccount.name || "未命名账号" }} · {{ creationAccount.platformName }}。
          {{ creationAccountChanged ? "本次已改选发布账号，请核对新目标。" : "仍需核对发布包并最终确认。" }}
        </p>
        <AppAlert v-if="creationAccountNotice && (!selectedScene || !creationAccount)" type="warning" show-icon
          :message="creationAccountNotice" />
        <p v-if="retryingTarget" role="status">
          只重新准备原批次中的失败目标；原成功目标保持不动。新发布包仍需逐项核对和再次确认。
        </p>
        <AppAlert v-if="testGrantId" type="warning" message="本次仅准备联调授权指定的账号和场景。提交前请核对实际操作，联调也可能发送真实内容。" />
        <PublishChannelPicker v-if="!retryingTarget && !testGrantId" :directory="directory" :targets="selectedTargets"
          :disabled="loading || busy || !canWrite || Boolean(uncertain)" @choose="runtime.chooseAccount($event, true)"
          @remove="runtime.removeTarget" />
        <div v-if="recommendations.length || recommendationFeedbackCount" class="publish-plan-actions">
          <h3>适合这份定稿的账号</h3>
          <AppButton v-if="recommendationFeedbackCount" :icon="RotateCcw"
            :disabled="loading || busy || feedbackBusy || !canWrite"
            @click="runtime.clearFeedback()">重置本稿反馈（{{ recommendationFeedbackCount }}）</AppButton>
        </div>
        <template v-if="recommendations.length">
          <div class="publish-plan-accounts" role="group" aria-label="推荐账号">
            <div v-for="item in recommendations" :key="item.platformKey" class="publish-plan-recommendation-row">
              <button type="button"
                :disabled="loading || busy || feedbackBusy || !canWrite || item.needsAttention"
                :aria-pressed="selectedTargets.some(target => target.account.id === item.accountId)"
                @click="runtime.chooseRecommendation(item)">
                <strong>{{ item.accountName || "未命名账号" }} · {{ item.platformName }}</strong>
                <span>{{ item.sceneName }} · {{ item.reasons.join("；") }}</span>
                <span v-if="item.needsAttention">需处理：{{ item.blockers.join("；") }}</span>
              </button>
              <AppButton size="icon" :icon="ThumbsDown" :disabled="loading || busy || feedbackBusy || !canWrite"
                :aria-label="`本稿不适合：${item.accountName || '未命名账号'} · ${item.platformName}`"
                title="本稿不适合" @click="runtime.markRecommendation(item)" />
            </div>
          </div>
        </template>
        <p v-if="!loading && recommendationNotice" role="status">{{ recommendationNotice }}</p>
        <p v-if="recommendationError" role="status">{{ recommendationError }}</p>
        <template v-if="selectedAccount && !testGrantId && !retryingTarget && (scenes.length > 1 || sceneTotal > 50 || !selectedScene && scenes.length)">
          <h3>{{ selectedAccount.name || "未命名账号" }}可用场景</h3>
          <div class="publish-plan-accounts" role="group" aria-label="选择交付场景">
            <button v-for="scene in scenes" :key="scene.sceneKey" type="button"
              :aria-pressed="selectedScene?.sceneKey === scene.sceneKey" :disabled="busy || loading || !canWrite"
              @click="runtime.selectedScene.value = scene">
              <strong>{{ scene.name }}</strong>
              <span>{{ actionLabel(scene.deliveryAction) }}</span>
            </button>
          </div>
          <div v-if="sceneTotal > 50" class="publish-plan-actions">
            <AppButton :icon="ChevronLeft" aria-label="上一页场景" :disabled="loading || scenePage <= 1"
              @click="runtime.loadScenes(scenePage - 1)" />
            <span>第 {{ scenePage }} 页</span>
            <AppButton :icon="ChevronRight" aria-label="下一页场景"
              :disabled="loading || scenePage * 50 >= sceneTotal" @click="runtime.loadScenes(scenePage + 1)" />
          </div>
          <AppButton :icon="Plus" :disabled="busy || loading || !selectedScene || !canWrite"
            @click="runtime.addTarget()">添加目标</AppButton>
        </template>
        <div v-if="selectedTargets.length" class="publish-plan-selected">
          <h3>本次目标（{{ selectedTargets.length }}）</h3>
          <div v-for="item in selectedTargets" :key="item.account.platformKey" class="publish-plan-target-row">
            <span>{{ item.account.platformName }} · {{ item.account.name || "未命名账号" }}
              · {{ actionLabel(item.scene.deliveryAction) }}</span>
            <AppButton v-if="!retryingTarget && !testGrantId" :icon="X" :aria-label="`移除${item.account.platformName}目标`" :disabled="busy" @click="runtime.removeTarget(item.account.platformKey)" />
          </div>
          <AppButton type="primary" :disabled="busy || loading || !canWrite || Boolean(uncertain)" @click="runtime.preparePlan()">
            {{ singleWechatDraft ? "准备微信预览" : `预览 ${selectedTargets.length} 个平台的发布内容` }}
          </AppButton>
        </div>
      </section>
    </template>
    <template v-else-if="plan">
      <section class="publish-plan-section">
        <h2>发布目标</h2>
        <p v-if="plan.status === 'preparing'">共 {{ plan.targets.length }} 个平台，已核对 {{ Object.keys(reviewed).length }} 项</p>
        <p v-if="runtime.preparingLabel.value" role="status">{{ runtime.preparingLabel.value }}</p>
        <details>
          <summary>技术详情</summary>
          <span>计划编号：{{ plan.planId }}</span>
          <span>正文编号：{{ plan.contentBodyId }}</span>
        </details>
        <div class="publish-plan-accounts" role="group" aria-label="发布计划目标">
          <div v-for="target in plan.targets" :key="target.targetId" class="publish-plan-target-option">
            <button type="button"
              :aria-pressed="activeTarget?.targetId === target.targetId" :disabled="busy || loading || runtime.pendingFieldChange.value || Boolean(uncertain)"
              @click="runtime.selectPlanTarget(target.targetId)">
              <strong>{{ target.platformName }} · {{ target.accountName }}</strong>
              <span>{{ actionLabel(target.deliveryAction) }} ·
                {{ result ? resultLabel(result.targets.find(item => item.targetId === target.targetId)?.resultStatus || "pending")
                    : reviewed[target.targetId] ? "已核对" : target.publishPackageId ? "待核对" : "待准备" }}</span>
              <span v-if="prepareFailures[target.targetId]">{{ prepareFailures[target.targetId] }}</span>
            </button>
            <details>
              <summary>技术详情</summary>
              <span>目标编号：{{ target.targetId }} · 场景：{{ target.sceneKey }}</span>
              <span>平台键：{{ target.platformKey }} · 账号编号：{{ target.accountId }}</span>
            </details>
          </div>
        </div>
        <AppButton v-if="plan.status === 'preparing' && plan.targets.length > 1 && plan.targets.some(target => !target.publishPackageId)"
          :disabled="busy || loading || Boolean(uncertain) || !canWrite || runtime.pendingFieldChange.value"
          @click="runtime.prepareRemaining()">继续准备剩余发布包</AppButton>
        <AppButton v-if="plan.status === 'preparing' && plan.targets.length > 1" :icon="X"
          :disabled="!canExcludeCurrent" @click="excludeOpen = true">
          移出当前目标
        </AppButton>
      </section>
      <section v-if="plan.status === 'preparing' && activeTarget && !activeTarget.publishPackageId" class="publish-plan-section">
        <h2>准备 {{ activeTarget.platformName }} · {{ activeTarget.accountName }} 的发布包</h2>
        <AppButton type="primary" :disabled="busy || Boolean(uncertain) || !canWrite" @click="runtime.preparePackage()">
          准备此目标的冻结发布包
        </AppButton>
      </section>
      <section v-if="review" class="publish-plan-section">
        <h2>{{ review.deliveryAction === "saveDraft" ? "核对草稿" : "核对发布内容" }}</h2>
        <p>{{ review.accountName }} · {{ review.identityBinding }} · {{ actionLabel(review.deliveryAction) }}</p>
        <p v-if="review.status !== 'ready' || !review.fieldsAccepted" role="status">
          还有内容需要补充，请检查下方字段和图片。
        </p>
        <template v-if="telegramText">
          <p>以下内容将作为一条纯文字消息发送，保留换行，Markdown 符号按原文显示。</p>
          <div class="publish-plan-field-value" aria-label="频道文字预览">{{ telegramText }}</div>
        </template>
        <p v-else-if="!preview && previewDoc" role="status">
          请核对冻结正文、字段和图片；平台最终排版以实际客户端为准。
        </p>
        <p v-else-if="!preview && revision?.document.contentType === 'image'" role="status">
          请逐项核对冻结字段与全部图片；平台排版以实际客户端为准。
        </p>
        <p v-else-if="!preview" role="status">
          此场景尚无完整的平台内容预览；以下仅是冻结字段和素材清单，暂不能确认提交。
        </p>
        <p v-if="review.missingRequiredFields.length">缺少字段：{{ review.missingRequiredFields.map(reviewFieldLabel).join("、") }}</p>
        <template v-if="plan.status === 'preparing'">
          <label v-for="field in review.editableFields" :key="field.key" class="publish-plan-field">
            <span>{{ field.label }}<template v-if="review.missingRequiredFields.includes(field.key)">（待补全）</template>
              <template v-if="fieldLengths[field.key] != null && !field.options.length">
                · {{ fieldLengths[field.key] }} / {{ field.maxLength }} 字
                <strong v-if="(fieldLengths[field.key] ?? 0) > field.maxLength">
                  请缩短 {{ (fieldLengths[field.key] ?? 0) - field.maxLength }} 字
                </strong>
              </template>
            </span>
            <AppSelect v-if="field.options.length" v-model:value="editableValues[field.key]"
              :options="field.options.map(value => ({ label: value, value }))"
              :placeholder="`请选择${field.label}`"
              :disabled="busy || loading || Boolean(uncertain) || !canWrite" />
            <AppTextarea v-else-if="field.maxLength > 200" v-model:value="editableValues[field.key]"
              :maxlength="fieldLengths[field.key] == null ? field.maxLength : undefined" :rows="4"
              :disabled="busy || loading || Boolean(uncertain) || !canWrite" />
            <AppInput v-else v-model:value="editableValues[field.key]" :maxlength="fieldLengths[field.key] == null ? field.maxLength : undefined"
              :disabled="busy || loading || Boolean(uncertain) || !canWrite" />
          </label>
        </template>
        <p v-if="telegramLength !== null" role="status">
          Telegram 标题和{{ telegramLimit === 4096 ? "正文" : "配文" }}合计 {{ telegramLength }} / {{ telegramLimit }} 字，含中间的空行。
          <strong v-if="telegramLength > telegramLimit">请缩短 {{ telegramLength - telegramLimit }} 字后更新预览。</strong>
        </p>
        <AppButton v-if="plan.status === 'preparing' && review.editableFields.length"
          :icon="RefreshCw" :disabled="!canReprepareCurrent" @click="runtime.repreparePackage()">
          更新预览
        </AppButton>
        <dl v-if="!telegramText" class="publish-plan-fields">
          <template v-for="field in review.fields" :key="field.key">
            <dt>{{ reviewFieldLabel(field.key) }}</dt>
            <dd v-if="field.key === 'content' && previewDoc">见下方文章预览</dd>
            <dd v-else class="publish-plan-field-value">{{ field.value || (field.key === 'author' ? '不署名' : '未填写') }}</dd>
          </template>
        </dl>
        <p v-if="review.deliveryMode === 'clientHandoff'">
          定稿《{{ revision?.document.title }}》。{{ handoffDestination(review.platformKey, review.sceneKey)?.hint }}
          <template v-if="review.articleHtmlPreview">网页助手按编辑器提供文字或 Markdown。正文插图会保留位置标记，请手动插图并核对排版。</template>
        </p>
        <details v-if="runtime.webPreviewText.value">
          <summary>查看网页助手将填入的正文</summary>
          <div class="publish-plan-field-value">{{ runtime.webPreviewText.value }}</div>
        </details>
        <img v-if="coverUrl" :src="coverUrl" class="publish-plan-cover" alt="冻结封面" />
        <ol v-if="galleryUrls.length" class="publish-plan-gallery">
          <li v-for="(url, index) in galleryUrls" :key="`${index}:${review.images[index]?.assetId}`">
            <img :src="url" :alt="`冻结图片 ${index + 1}`" />
            <span>{{ index === 0 ? "首图" : `第 ${index + 1} 张` }}</span>
          </li>
        </ol>
        <iframe
          v-if="previewDoc" :key="review.packageVersionId" class="publish-plan-frame"
          :srcdoc="previewDoc" sandbox="allow-same-origin" title="冻结图文内容预览"
        />
        <ol v-if="!preview && mediaUrls.length && !galleryUrls.length" class="publish-plan-gallery">
          <li v-for="(url, index) in mediaUrls" :key="`${index}:${review.images[index]?.assetId}`">
            <img :src="url" :alt="`${review.images[index]?.role} 第 ${index + 1} 张`" />
            <span>{{ review.images[index]?.role }} · {{ review.images[index]?.position }}</span>
            <a v-if="review.deliveryMode === 'clientHandoff'" :href="url"
              :download="`image-${index + 1}.${review.images[index]?.contentType === 'image/png' ? 'png' : 'jpg'}`">下载冻结图片</a>
          </li>
        </ol>
        <div v-if="plan.status === 'preparing'" class="publish-plan-actions">
          <span v-if="runtime.pendingFieldChange.value">请先更新预览，核对修改后的内容。</span>
          <AppButton v-if="plan.targets.length > 1" :icon="Check" :disabled="!canReviewCurrent || !canWrite" @click="runtime.markReviewed()">
            {{ activeTarget && reviewed[activeTarget.targetId] ? "已审阅" : "已核对此目标" }}
          </AppButton>
        </div>
      </section>
      <section v-if="plan.status === 'preparing'" class="publish-plan-section">
        <h2>最终确认</h2>
        <p v-if="wechatDraftPlan">确认后存入「{{ activeTarget?.accountName }}」的微信草稿箱，不会公开发布。</p>
        <p v-else>{{ deliveryNotice }}</p>
        <p v-if="plan.targets.length > 1">已核对 {{ Object.keys(reviewed).length }} / {{ plan.targets.length }} 个目标。请逐项核对后统一确认。</p>
        <AppButton :icon="Send" type="primary" :disabled="busy || loading || !readyToConfirm"
          @click="runtime.openConfirmation()">
          {{ wechatDraftPlan ? "存入微信草稿箱" : plan.targets.length === 1 ? confirmActionLabel(plan.targets) : `确认执行 ${plan.targets.length} 项` }}
        </AppButton>
      </section>
      <section v-if="result" class="publish-plan-section">
        <h2>任务结果</h2>
        <PublishWebQueue v-if="canWrite && plan.planId === result.planId && plan.workspaceId === workspaceId && !uncertain"
          :result="result" :workspace-id="workspaceId" :disabled="busy || loading || Boolean(runtime.resultRefreshError.value)" />
        <p>计划状态：{{ planStateLabel(result.planStatus) }}</p>
        <p v-if="runtime.resultRefreshError.value" role="status">{{ runtime.resultRefreshError.value }}</p>
        <div v-for="target in result.targets" :key="target.targetId" class="publish-plan-result"
          :id="'publish-task-' + target.targetId" :class="{ 'task-selected': route.query['targetId'] === target.targetId }">
          <strong>{{ target.platformName }} · {{ target.accountName }} · {{ actionLabel(target.deliveryAction) }}</strong>
          <button v-if="target.jobId" type="button" class="w-fit text-left text-studio-ai hover:underline"
            @click="taskFeed.showPanel(target.jobId)">
            {{ target.resultStatus === 'pending' && target.jobStatus === 'completed' ? '正在确认结果' : resultLabel(target.resultStatus) }}
            · 查看任务
          </button>
          <span v-else>{{ resultLabel(target.resultStatus) }}</span>
          <span v-if="target.startedTime">开始：{{ target.startedTime }}<template v-if="target.finishedTime"> · 结束：{{ target.finishedTime }}</template></span>
          <span v-if="target.platformKey === 'telegram' && target.resultStatus === 'accepted'">频道已接收消息，请到对应频道核对显示内容。</span>
          <span v-else>{{ resultNextStep(target.resultStatus) }}</span>
          <details v-if="target.jobId || target.attemptId || target.receiptId || target.providerReceiptId || target.externalRefId">
            <summary>技术详情</summary>
            <span v-if="target.jobId">任务编号：{{ target.jobId }}</span>
            <span v-if="target.attemptId">尝试编号：{{ target.attemptId }}<template v-if="target.attemptStep"> · 阶段：{{ target.attemptStep }}</template></span>
            <span v-if="target.receiptId">回执编号：{{ target.receiptId }}<template v-if="target.receiptType"> · {{ target.receiptType }}</template></span>
            <span v-if="target.providerReceiptId">平台审核回执：{{ target.providerReceiptId }}</span>
            <span v-if="target.externalRefId">平台引用：{{ target.externalRefId }}</span>
            <span>场景：{{ target.sceneKey }}</span>
          </details>
          <AppButton v-if="['handoffReady', 'handedOff'].includes(target.resultStatus)" :icon="Download"
            :disabled="busy || loading || handoffLoading" @click="runtime.loadHandoff(target.targetId)">
            查看交接材料
          </AppButton>
          <AppButton v-if="runtime.canRetryFailedTarget(target.targetId)" :icon="RefreshCw"
            :disabled="busy || loading || Boolean(uncertain)"
            @click="runtime.retryFailedTarget(target.targetId)">
            重新准备此失败目标
          </AppButton>
          <AppButton v-if="target.resultStatus === 'unknown' && target.attemptId && target.claimVersion && canWrite"
            :disabled="busy || loading || Boolean(uncertain) || Boolean(reconciliationPending && reconciliationTarget?.targetId !== target.targetId)"
            @click="runtime.openReconciliation(target.targetId)">
            {{ reconciliationPending?.publishAttemptId === target.attemptId ? "继续核对" : "记录核对结果" }}
          </AppButton>
        </div>
      </section>
    </template>
    <p v-else-if="!bodyId && !loading && !uncertain">请从图文或图片定稿进入发布准备。</p>
    <AppModal
      v-model:open="confirmOpen" size="sm" :title="wechatDraftPlan ? '确认存入微信草稿箱' : '确认提交发布计划'"
      :description="wechatDraftPlan ? '请核对目标账号和最新预览。此操作只保存草稿。' : deliveryNotice"
      :mask-closable="!busy" :closable="!busy" :footer="null"
    >
      <ul class="publish-confirm-targets" aria-label="本次确认的账号和操作">
        <li v-for="target in plan?.targets" :key="target.targetId">
          <strong>{{ target.platformName }} · {{ target.accountName }}</strong>
          <span>{{ target.platformKey === 'telegram' && target.deliveryAction === 'submit' ? '发送到频道' : actionLabel(target.deliveryAction) }}</span>
        </li>
      </ul>
      <template #footer>
        <AppButton :disabled="busy" @click="confirmOpen = false">取消</AppButton>
        <AppButton type="primary" :disabled="!readyToConfirm" :loading="busy" @click="runtime.confirm()">
          {{ wechatDraftPlan ? "确认存入微信草稿箱" : confirmActionLabel(plan?.targets ?? []) }}
        </AppButton>
      </template>
    </AppModal>
    <AppConfirmModal
      v-model:open="excludeOpen" title="移出本次发布目标"
      :target="activeTarget ? `${activeTarget.platformName} · ${activeTarget.accountName}` : ''"
      description="该目标不会进入本次发送；已准备的发布包保留历史。剩余目标需要重新核对后才能提交。"
      ok-text="确认移出" tone="warning" :confirm-loading="busy"
      @confirm="runtime.excludeTarget()"
    />
    <AppModal v-model:open="reconciliationOpen" title="记录平台核对结果" size="md" :footer="null">
      <div class="publish-plan-reconciliation">
        <p>仅在已核实该账号的平台结果后填写。人工记录不等于平台回调，也不会重新发送内容。</p>
        <p v-if="reconciliationTarget">{{ reconciliationTarget.platformName }} · {{ reconciliationTarget.accountName }}</p>
        <details v-if="reconciliationTarget?.attemptId">
          <summary>技术详情</summary>
          <span>尝试编号：{{ reconciliationTarget.attemptId }}</span>
        </details>
        <label class="publish-plan-field">
          <span>核对结论</span>
          <AppSelect v-model:value="reconciliationOutcome" :options="[
            { label: '平台存在目标效果', value: 'effectConfirmed' },
            { label: '平台不存在目标效果', value: 'noEffectConfirmed' },
          ]" aria-label="核对结论" />
        </label>
        <label class="publish-plan-field">
          <span>证据来源</span>
          <AppSelect v-model:value="reconciliationEvidence" :options="[
            { label: '平台管理后台', value: 'platformConsole' },
            { label: '平台客服或工单', value: 'platformSupport' },
            { label: '其他人工证据', value: 'otherManual' },
          ]" aria-label="证据来源" />
        </label>
        <label class="publish-plan-field">
          <span>工单或平台引用（可选）</span>
          <AppInput v-model:value="reconciliationReference" :maxlength="256" aria-label="工单或平台引用" />
        </label>
        <label class="publish-plan-field">
          <span>核对摘要（可选）</span>
          <AppTextarea v-model:value="reconciliationNote" :maxlength="500" :rows="3" aria-label="核对摘要" />
        </label>
        <p>以上两项至少填写一项，不要录入凭据、正文或隐私原文。</p>
        <div class="publish-plan-actions">
          <AppButton :disabled="busy" @click="reconciliationOpen = false">返回结果</AppButton>
          <AppButton type="primary" :disabled="busy || (!reconciliationReference.trim() && !reconciliationNote.trim())"
            @click="runtime.prepareReconciliation()">继续确认</AppButton>
        </div>
      </div>
    </AppModal>
    <AppModal v-model:open="handoffMaterialsOpen" title="原交接材料" size="lg" :footer="null">
      <div class="publish-plan-reconciliation">
        <p v-if="handoffLoading" role="status">正在读取原材料…</p>
        <AppAlert v-if="handoffError" type="warning" :message="handoffError" />
        <template v-if="handoffArtifact">
          <p>{{ handoffTarget?.platformName || "平台" }} ·
            {{ handoffTarget?.accountName || "目标账号" }}</p>
          <template v-if="destination">
            <p>{{ destination.hint }}</p>
            <p v-if="destination.kind === 'article' && handoffArtifact.media.length">请按标记插入原图，删除相应标记，并单独设置封面。</p>
            <div class="publish-plan-actions">
              <a v-if="destination.editor !== 'app'" :href="destination.url" target="_blank" rel="noopener noreferrer"
                class="underline">打开{{ destination.name }}编辑入口</a>
              <a v-if="destination.download" :href="destination.download" target="_blank" rel="noopener noreferrer"
                class="underline">前往官方下载安装</a>
            </div>
          </template>
          <details>
            <summary>技术详情</summary>
            <span>平台键：{{ handoffArtifact.platformKey }} · 账号编号：{{ handoffArtifact.accountId }}</span>
            <span>尝试编号：{{ handoffArtifact.attemptId }} · 任务编号：{{ handoffArtifact.jobId }}</span>
          </details>
          <dl class="publish-plan-fields">
            <template v-for="field in handoffArtifact.fields" :key="field.key">
              <dt>{{ field.key === "title" ? "标题" : field.key === "content" ? (destination?.kind === "article" ? "正文" : "配文") : field.key }}</dt>
              <dd class="publish-plan-field-value">{{ field.key === "content" ? runtime.handoffBody.value : field.value }}</dd>
            </template>
          </dl>
          <p v-if="handoffHint" role="status">{{ handoffHint }}</p>
          <p v-else-if="handoffMediaUrls.length">请在客户端选择正确的账号并核对文案和图片顺序。分享或下载后仍需手动报告交接。</p>
          <ul v-if="handoffMediaUrls.length" class="publish-plan-gallery">
            <li v-for="(image, index) in handoffArtifact.media" :key="`${image.role}-${image.position}`">
              <img :src="handoffMediaUrls[index]" :alt="`原交接图片 ${index + 1}`" />
              <a :href="handoffMediaUrls[index]"
                :download="`handoff-${handoffArtifact.attemptId}-${index + 1}.${image.contentType === 'image/png' ? 'png' : 'jpg'}`">
                {{ image.role === "cover" ? "下载封面" : image.role === "inlineImages" ? "下载插图 " + (image.position + 1) : "下载原图 " + (index + 1) }}
              </a>
            </li>
          </ul>
          <div class="publish-plan-actions">
            <AppButton v-if="!handoffLoading && !handoffError" :icon="Copy" :disabled="busy || handoffSharing" @click="runtime.copyHandoffText()">
              复制文案
            </AppButton>
            <AppButton v-if="canShareHandoff && canWrite" :icon="Share2" :disabled="busy || handoffSharing" @click="runtime.shareHandoff()">
              分享到客户端
            </AppButton>
            <AppButton :icon="Download" :disabled="busy || handoffLoading || handoffSharing || Boolean(handoffError)"
              @click="runtime.downloadHandoffBundle()">下载作品包 ZIP</AppButton>
            <AppButton :icon="Download" :disabled="busy || handoffLoading" @click="runtime.downloadHandoffManifest()">
              下载交接清单
            </AppButton>
            <AppButton v-if="handoffTarget?.resultStatus === 'handoffReady'" type="primary"
              :disabled="!canReportHandoff" @click="runtime.openHandoff(handoffArtifact.planTargetId)">
              我已在平台完成交接
            </AppButton>
          </div>
        </template>
        <AppButton v-if="handoffError && handoffTarget" :icon="RefreshCw" :disabled="busy || handoffLoading"
          @click="runtime.loadHandoff(handoffTarget.targetId)">重新读取材料</AppButton>
      </div>
    </AppModal>
    <AppConfirmModal
      v-model:open="handoffOpen" title="确认平台交接报告"
      :target="handoffTarget ? `${handoffTarget.platformName} · ${handoffTarget.accountName}` : ''"
      description="请先在平台客户端核对实际账号并完成操作。本次只记录你的交接报告，无法证明内容已发布或公开。"
      ok-text="确认报告" tone="warning" :confirm-loading="busy"
      @confirm="runtime.acknowledgeHandoff()"
    />
    <AppConfirmModal
      v-model:open="reconciliationConfirmOpen" title="确认人工核对结论"
      :target="reconciliationPending
        ? `人工核对 · ${reconciliationPending.outcome === 'effectConfirmed' ? '存在效果' : '无效果'}
          · ${reconciliationPending.evidenceReference || reconciliationPending.note}` : ''"
      description="将把这份人工核对依据写入审计和回执，改变目标占用状态。不能用它冒充平台验证或公开发布。"
      ok-text="确认记录" tone="warning" :confirm-loading="busy"
      @confirm="runtime.confirmReconciliation()"
    />
  </main>
</template>

<style scoped>
.publish-plan { width: min(100%, 980px); color: var(--studio-ui-text); font-size: 14px; line-height: 1.5; }
.publish-confirm-targets { display: grid; gap: 12px; margin: 0; padding: 0; list-style: none; }
.publish-confirm-targets li { display: grid; gap: 4px; overflow-wrap: anywhere; }
.publish-confirm-targets li + li { border-top: 1px solid hsl(var(--border)); padding-top: 12px; }
.publish-confirm-targets span { color: var(--studio-ui-text-secondary); }
.publish-plan-heading, .publish-plan-actions { display: flex; align-items: center; flex-wrap: wrap; gap: 12px; }
.publish-plan-heading { justify-content: space-between; margin-bottom: 20px; }
.publish-plan h1 { margin: 0; font-size: 22px; }
.publish-plan h2 { margin: 0; font-size: 16px; }
.publish-plan h3 { font-size: 16px; overflow-wrap: anywhere; }
.publish-plan p { color: var(--studio-ui-text-secondary); overflow-wrap: anywhere; }
.publish-plan-section > strong, .publish-plan-accounts button { overflow-wrap: anywhere; }
.publish-plan-section { display: grid; grid-template-columns: minmax(0, 1fr); align-content: start; gap: 12px; padding: 22px 0; border-bottom: 1px solid var(--studio-ui-border, hsl(var(--border))); }
.publish-plan-actions > :first-child:not(button) { max-width: 360px; }
.publish-plan-accounts { display: grid; gap: 0; max-height: 360px; overflow-y: auto; }
.publish-plan-accounts button { display: grid; gap: 4px; padding: 12px; border: 0; border-bottom: 1px solid var(--studio-ui-border, hsl(var(--border))); background: transparent; color: inherit; text-align: left; cursor: pointer; }
.publish-plan-accounts button[aria-pressed="true"] { background: var(--studio-ui-bg-muted); }
.publish-plan-accounts span { color: var(--studio-ui-text-secondary); }
.publish-plan-recommendation-row { display: flex; min-width: 0; border-bottom: 1px solid var(--studio-ui-border, hsl(var(--border))); }
.publish-plan-recommendation-row > button:first-child { flex: 1; min-width: 0; border-bottom: 0; overflow-wrap: anywhere; }
.publish-plan-recommendation-row > button:last-child { display: inline-flex; align-items: center; justify-content: center;
  align-self: center; flex: none; width: 40px; height: 40px; padding: 0; border-bottom: 0; }
.publish-plan-field { display: grid; max-width: 360px; gap: 8px; }
.publish-plan-frame { width: 100%; min-height: 460px; border: 1px solid var(--studio-ui-border, hsl(var(--border))); background: white; }
.publish-plan-cover { width: min(100%, 480px); max-height: 280px; object-fit: contain; }
.publish-plan-gallery { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(100%, 220px), 1fr)); gap: 12px; margin: 0; padding: 0; list-style: none; }
.publish-plan-gallery li { display: grid; min-width: 0; gap: 6px; }
.publish-plan-gallery img { width: 100%; aspect-ratio: 4 / 5; object-fit: contain; background: white; }
.publish-plan-selected { display: grid; gap: 8px; padding-top: 12px; }
.publish-plan-target-row { display: flex; gap: 12px; align-items: center; justify-content: space-between;
  border-bottom: 1px solid var(--studio-ui-border, hsl(var(--border))); padding: 8px 0; overflow-wrap: anywhere; }
.publish-plan-fields { display: grid; grid-template-columns: minmax(100px, 180px) minmax(0, 1fr); gap: 8px 16px; margin: 0; }
.publish-plan-fields dt { color: var(--studio-ui-text-secondary); overflow-wrap: anywhere; }
.publish-plan-fields dd { margin: 0; min-width: 0; }
.publish-plan-field-value { white-space: pre-wrap; overflow-wrap: anywhere; max-height: 300px; overflow: auto; }
.publish-plan-result { display: grid; gap: 4px; min-width: 0; padding: 12px 0; border-bottom: 1px solid var(--studio-ui-border, hsl(var(--border))); overflow-wrap: anywhere; }
.publish-plan-result.task-selected { padding: 12px; border-radius: 12px; background: #f6f4ff; }
.publish-plan-result span { color: var(--studio-ui-text-secondary); }
.publish-plan-reconciliation { display: grid; gap: 12px; }
</style>
