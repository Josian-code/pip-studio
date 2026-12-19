<script setup lang="ts">
import { Check, ChevronLeft, ChevronRight, Download, Plus, RefreshCw, RotateCcw, Search, Send, ThumbsDown, X } from "lucide-vue-next";
import { AppAlert, AppButton, AppConfirmModal, AppInput, AppModal, AppSelect, AppTextarea } from "@/shared/ui";
import { usePublishPlanRuntime } from "../model/runtime/usePublishPlanRuntime";

const runtime = usePublishPlanRuntime();
const {
  workspaceId, canWrite, bodyId, busy, loading, error, uncertain, revision, plan, result, preview, review,
  reviewed, selectedTargets, activeTarget, previewDoc, coverUrl, galleryUrls, mediaUrls,
  packageRecoveryAvailable,
  accountQuery, accountPage, accountTotal, accounts, recommendations, recommendationError,
  recommendationFeedbackCount, feedbackBusy, recommendationNotice,
  creationAccount, creationAccountNotice, creationAccountChanged,
  selectedAccount, selectedScene, scenes, scenePage, sceneTotal,
  editableValues, confirmOpen, excludeOpen, readyToConfirm, canReviewCurrent, canExcludeCurrent, canReprepareCurrent,
  reconciliationOpen, reconciliationConfirmOpen, reconciliationTarget, reconciliationOutcome,
  reconciliationEvidence, reconciliationReference, reconciliationNote, reconciliationPending, retryingTarget,
  handoffOpen, handoffTarget, handoffMaterialsOpen, handoffLoading, handoffError,
  handoffArtifact, handoffMediaUrls, canReportHandoff,
} = runtime;
/** 交付动作不能笼统标为公开，具体回执在结果中心读取。 */
const actionLabel = (action: string) => ({
  saveDraft: "保存草稿", submit: "提交平台", handoff: "交给客户端", export: "导出",
})[action] ?? action;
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
  handoffReady: "请核对冻结图片，在平台客户端选择账号完成操作后再报告交接。",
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
</script>

<template>
  <main class="publish-plan" :aria-busy="busy || loading">
    <header class="publish-plan-heading">
      <div>
        <h1>发布准备</h1>
      </div>
      <AppButton :icon="RefreshCw" :disabled="busy || loading" @click="runtime.load()">重新读取</AppButton>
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
        <h2>选择账号</h2>
        <p v-if="creationAccount" role="status">
          原创作账号：{{ creationAccount.name || "未命名账号" }} · {{ creationAccount.platformName }}。
          {{ creationAccountChanged ? "本次已改选发布账号，请核对新目标。" : "仍需核对发布包并最终确认。" }}
        </p>
        <AppAlert v-if="creationAccountNotice && (!selectedScene || !creationAccount)" type="warning" show-icon
          :message="creationAccountNotice" />
        <p v-if="retryingTarget" role="status">
          只重新准备原批次中的失败目标；原成功目标保持不动。新发布包仍需逐项核对和再次确认。
        </p>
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
                :aria-pressed="selectedAccount?.id === item.accountId"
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
        <div class="publish-plan-actions">
          <AppInput v-model:value="accountQuery" aria-label="搜索账号" placeholder="搜索账号名称或方向" />
          <AppButton :icon="Search" :disabled="loading || busy" @click="runtime.loadAccounts(1)">搜索</AppButton>
        </div>
        <div class="publish-plan-accounts" role="group" aria-label="发布目标">
          <button
            v-for="account in accounts" :key="account.id" type="button"
            :aria-pressed="selectedAccount?.id === account.id"
            :disabled="loading || busy || !canWrite"
            @click="runtime.chooseAccount(account)"
          >
            <strong>{{ account.name || "未命名账号" }} · {{ account.platformName }}</strong>
            <span>{{ account.audienceSummary || "受众未填写" }}</span>
          </button>
        </div>
        <div class="publish-plan-actions">
          <AppButton :icon="ChevronLeft" aria-label="上一页账号" :disabled="loading || accountPage <= 1" @click="runtime.loadAccounts(accountPage - 1)" />
          <span>第 {{ accountPage }} 页 · 共 {{ accountTotal }} 个账号</span>
          <AppButton :icon="ChevronRight" aria-label="下一页账号" :disabled="loading || accountPage * 20 >= accountTotal" @click="runtime.loadAccounts(accountPage + 1)" />
        </div>
        <template v-if="selectedAccount">
          <h3>{{ selectedAccount.name || "未命名账号" }}可用场景</h3>
          <div class="publish-plan-accounts" role="group" aria-label="选择交付场景">
            <button v-for="scene in scenes" :key="scene.sceneKey" type="button"
              :aria-pressed="selectedScene?.sceneKey === scene.sceneKey" :disabled="busy || loading || !canWrite"
              @click="runtime.selectedScene.value = scene">
              <strong>{{ scene.name }}</strong>
              <span>{{ actionLabel(scene.deliveryAction) }} · {{ scene.deliveryMode }}</span>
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
            <AppButton :icon="X" aria-label="移除目标" :disabled="busy" @click="runtime.removeTarget(item.account.platformKey)" />
          </div>
          <AppButton type="primary" :disabled="busy || loading || !canWrite" @click="runtime.preparePlan()">
            准备 {{ selectedTargets.length }} 个平台目标
          </AppButton>
        </div>
      </section>
    </template>
    <template v-else-if="plan">
      <section class="publish-plan-section">
        <h2>发布目标</h2>
        <p>本次计划状态：{{ plan.status }}</p>
        <details>
          <summary>技术详情</summary>
          <span>计划编号：{{ plan.planId }}</span>
          <span>正文编号：{{ plan.contentBodyId }}</span>
        </details>
        <div class="publish-plan-accounts" role="group" aria-label="发布计划目标">
          <div v-for="target in plan.targets" :key="target.targetId" class="publish-plan-target-option">
            <button type="button"
              :aria-pressed="activeTarget?.targetId === target.targetId" :disabled="busy || loading"
              @click="runtime.selectPlanTarget(target.targetId)">
              <strong>{{ target.platformName }} · {{ target.accountName }}</strong>
              <span>{{ actionLabel(target.deliveryAction) }} ·
                {{ reviewed[target.targetId] ? "已审阅" : target.publishPackageId ? "待审阅" : "待准备" }}</span>
            </button>
            <details>
              <summary>技术详情</summary>
              <span>目标编号：{{ target.targetId }} · 场景：{{ target.sceneKey }}</span>
              <span>平台键：{{ target.platformKey }} · 账号编号：{{ target.accountId }}</span>
            </details>
          </div>
        </div>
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
        <h2>当前目标的冻结发布包</h2>
        <p>{{ review.accountName }} · {{ review.identityBinding }} · {{ actionLabel(review.deliveryAction) }}</p>
        <p v-if="review.status !== 'ready' || !review.fieldsAccepted" role="status">
          当前包尚未就绪，不能混入最终确认。
        </p>
        <p v-if="!preview && previewDoc" role="status">
          请核对冻结正文、字段和图片；平台最终排版以实际客户端为准。
        </p>
        <p v-else-if="!preview && revision?.document.contentType === 'image'" role="status">
          请逐项核对冻结字段与全部图片；平台排版以实际客户端为准。
        </p>
        <p v-else-if="!preview" role="status">
          此场景尚无完整的平台内容预览；以下仅是冻结字段和素材清单，暂不能确认提交。
        </p>
        <p v-if="review.missingRequiredFields.length">缺少字段：{{ review.missingRequiredFields.join("、") }}</p>
        <template v-if="plan.status === 'preparing'">
          <label v-for="field in review.editableFields" :key="field.key" class="publish-plan-field">
            <span>{{ field.label }}<template v-if="review.missingRequiredFields.includes(field.key)">（待补全）</template></span>
            <AppSelect v-if="field.options.length" v-model:value="editableValues[field.key]"
              :options="field.options.map(value => ({ label: value, value }))"
              :placeholder="`请选择${field.label}`"
              :disabled="busy || loading || Boolean(uncertain) || !canWrite" />
            <AppTextarea v-else-if="field.maxLength > 200" v-model:value="editableValues[field.key]"
              :maxlength="field.maxLength" :rows="4"
              :disabled="busy || loading || Boolean(uncertain) || !canWrite" />
            <AppInput v-else v-model:value="editableValues[field.key]" :maxlength="field.maxLength"
              :disabled="busy || loading || Boolean(uncertain) || !canWrite" />
          </label>
        </template>
        <AppButton v-if="plan.status === 'preparing' && review.editableFields.length"
          :icon="RefreshCw" :disabled="!canReprepareCurrent" @click="runtime.repreparePackage()">
          补全并重新准备
        </AppButton>
        <dl class="publish-plan-fields">
          <template v-for="field in review.fields" :key="field.key">
            <dt>{{ field.key }}</dt>
            <dd v-if="field.key === 'content' && previewDoc">见下方文章预览</dd>
            <dd v-else class="publish-plan-field-value">{{ field.value }}</dd>
          </template>
        </dl>
        <p v-if="review.deliveryMode === 'clientHandoff'">
          冻结作品：{{ revision?.document.title }}。请在平台客户端核对实际登录账号；文字由你自行使用，系统不会自动代填。
        </p>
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
        <ol v-if="!preview && mediaUrls.length" class="publish-plan-gallery">
          <li v-for="(url, index) in mediaUrls" :key="`${index}:${review.images[index]?.assetId}`">
            <img :src="url" :alt="`${review.images[index]?.role} 第 ${index + 1} 张`" />
            <span>{{ review.images[index]?.role }} · {{ review.images[index]?.position }}</span>
            <a v-if="review.deliveryMode === 'clientHandoff'" :href="url"
              :download="`image-${index + 1}.png`">下载冻结图片</a>
          </li>
        </ol>
        <div v-if="plan.status === 'preparing'" class="publish-plan-actions">
          <AppButton :icon="Check" :disabled="!canReviewCurrent || !canWrite" @click="runtime.markReviewed()">
            {{ activeTarget && reviewed[activeTarget.targetId] ? "已审阅" : "已核对此目标" }}
          </AppButton>
        </div>
      </section>
      <section v-if="plan.status === 'preparing'" class="publish-plan-section">
        <h2>最终确认</h2>
        <p>请确认最终内容和账号。提交任务后，内容可能仍在草稿或审核阶段。</p>
        <p>{{ Object.keys(reviewed).length }} / {{ plan.targets.length }} 个目标已审阅；未就绪目标不会自动跳过。</p>
        <AppButton :icon="Send" type="primary" :disabled="busy || loading || !readyToConfirm"
          @click="confirmOpen = true">
          确认提交 {{ plan.targets.length }} 个目标
        </AppButton>
      </section>
      <section v-if="result" class="publish-plan-section">
        <h2>任务结果</h2>
        <p>计划状态：{{ result.planStatus }}</p>
        <div v-for="target in result.targets" :key="target.targetId" class="publish-plan-result">
          <strong>{{ target.platformName }} · {{ target.accountName }} · {{ actionLabel(target.deliveryAction) }}</strong>
          <span>本次动作：{{ actionLabel(target.deliveryAction) }}；完成含义：{{ resultLabel(target.successMeaning) }}</span>
          <span>{{ resultLabel(target.resultStatus) }} · {{ target.jobStatus || "任务待处理" }}</span>
          <span v-if="target.startedTime">开始：{{ target.startedTime }}<template v-if="target.finishedTime"> · 结束：{{ target.finishedTime }}</template></span>
          <span>{{ resultNextStep(target.resultStatus) }}</span>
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
    <AppConfirmModal
      v-model:open="confirmOpen" title="确认提交发布计划"
      :target="plan ? plan.targets.map((target) =>
        `${target.platformName} · ${target.accountName} · ${actionLabel(target.deliveryAction)}`).join('；') : ''"
      description="将按各目标实际动作执行；保存草稿、提交平台和公开发布不是同一个结果。请核对每个账号的最终内容。"
      :ok-text="confirmActionLabel(plan?.targets ?? [])" tone="info" :confirm-loading="busy"
      @confirm="runtime.confirm()"
    />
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
          <details>
            <summary>技术详情</summary>
            <span>平台键：{{ handoffArtifact.platformKey }} · 账号编号：{{ handoffArtifact.accountId }}</span>
            <span>尝试编号：{{ handoffArtifact.attemptId }} · 任务编号：{{ handoffArtifact.jobId }}</span>
          </details>
          <dl class="publish-plan-fields">
            <template v-for="field in handoffArtifact.fields" :key="field.key">
              <dt>{{ field.key }}</dt><dd class="publish-plan-field-value">{{ field.value }}</dd>
            </template>
          </dl>
          <ul v-if="handoffMediaUrls.length" class="publish-plan-gallery">
            <li v-for="(image, index) in handoffArtifact.media" :key="`${image.role}-${image.position}`">
              <img :src="handoffMediaUrls[index]" :alt="`原交接图片 ${index + 1}`" />
              <a :href="handoffMediaUrls[index]"
                :download="`handoff-${handoffArtifact.attemptId}-${index + 1}.${image.contentType === 'image/png' ? 'png' : 'jpg'}`">
                下载原图 {{ index + 1 }}
              </a>
            </li>
          </ul>
          <div class="publish-plan-actions">
            <AppButton :icon="Download" :disabled="busy || handoffLoading" @click="runtime.downloadHandoffManifest()">
              下载交接清单
            </AppButton>
            <AppButton v-if="handoffTarget?.resultStatus === 'handoffReady'" type="primary"
              :disabled="!canReportHandoff" @click="runtime.openHandoff(handoffArtifact.planTargetId)">
              我已在客户端完成交接
            </AppButton>
          </div>
        </template>
        <AppButton v-if="handoffError && handoffTarget" :icon="RefreshCw" :disabled="busy || handoffLoading"
          @click="runtime.loadHandoff(handoffTarget.targetId)">重新读取材料</AppButton>
      </div>
    </AppModal>
    <AppConfirmModal
      v-model:open="handoffOpen" title="确认客户端交接报告"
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
.publish-plan-heading, .publish-plan-actions { display: flex; align-items: center; flex-wrap: wrap; gap: 12px; }
.publish-plan-heading { justify-content: space-between; margin-bottom: 20px; }
.publish-plan h1 { margin: 0; font-size: 22px; }
.publish-plan h2 { margin: 0; font-size: 16px; }
.publish-plan h3 { font-size: 16px; overflow-wrap: anywhere; }
.publish-plan p { color: var(--studio-ui-text-secondary); overflow-wrap: anywhere; }
.publish-plan-section { display: grid; align-content: start; gap: 12px; padding: 22px 0; border-bottom: 1px solid var(--studio-ui-border); }
.publish-plan-actions > :first-child:not(button) { max-width: 360px; }
.publish-plan-accounts { display: grid; gap: 0; max-height: 360px; overflow-y: auto; }
.publish-plan-accounts button { display: grid; gap: 4px; padding: 12px; border: 0; border-bottom: 1px solid var(--studio-ui-border); background: transparent; color: inherit; text-align: left; cursor: pointer; }
.publish-plan-accounts button[aria-pressed="true"] { background: var(--studio-ui-bg-muted); }
.publish-plan-accounts span { color: var(--studio-ui-text-secondary); }
.publish-plan-recommendation-row { display: flex; min-width: 0; border-bottom: 1px solid var(--studio-ui-border); }
.publish-plan-recommendation-row > button:first-child { flex: 1; min-width: 0; border-bottom: 0; overflow-wrap: anywhere; }
.publish-plan-recommendation-row > button:last-child { display: inline-flex; align-items: center; justify-content: center;
  align-self: center; flex: none; width: 40px; height: 40px; padding: 0; border-bottom: 0; }
.publish-plan-field { display: grid; max-width: 360px; gap: 8px; }
.publish-plan-frame { width: 100%; min-height: 460px; border: 1px solid var(--studio-ui-border); background: white; }
.publish-plan-cover { width: min(100%, 480px); max-height: 280px; object-fit: contain; }
.publish-plan-gallery { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(100%, 220px), 1fr)); gap: 12px; margin: 0; padding: 0; list-style: none; }
.publish-plan-gallery li { display: grid; min-width: 0; gap: 6px; }
.publish-plan-gallery img { width: 100%; aspect-ratio: 4 / 5; object-fit: contain; background: white; }
.publish-plan-selected { display: grid; gap: 8px; padding-top: 12px; }
.publish-plan-target-row { display: flex; gap: 12px; align-items: center; justify-content: space-between;
  border-bottom: 1px solid var(--studio-ui-border); padding: 8px 0; overflow-wrap: anywhere; }
.publish-plan-fields { display: grid; grid-template-columns: minmax(100px, 180px) minmax(0, 1fr); gap: 8px 16px; margin: 0; }
.publish-plan-fields dt { color: var(--studio-ui-text-secondary); overflow-wrap: anywhere; }
.publish-plan-fields dd { margin: 0; min-width: 0; }
.publish-plan-field-value { white-space: pre-wrap; overflow-wrap: anywhere; max-height: 300px; overflow: auto; }
.publish-plan-result { display: grid; gap: 4px; min-width: 0; padding: 12px 0; border-bottom: 1px solid var(--studio-ui-border); overflow-wrap: anywhere; }
.publish-plan-result span { color: var(--studio-ui-text-secondary); }
.publish-plan-reconciliation { display: grid; gap: 12px; }
</style>
