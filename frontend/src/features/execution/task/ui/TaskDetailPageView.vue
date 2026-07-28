<script setup lang="ts">
import { AppAlert, AppButton, AppCard, AppCol, AppRow, AppTag, AppWorkspaceLoading } from "@/shared/ui";
import type {
  TaskAccount,
  TaskAgentTraceEvent,
  TaskArticle,
  TaskDetail,
  TaskDetailState,
  TaskId,
} from "../model/state";

interface AgentRuntimeView {
  [key: string]: unknown;
  nextAction?: unknown | undefined;
  planner?: unknown | undefined;
}

interface ArticleHumanizerView {
  labels: string[];
  summary: string;
}

interface DraftReviewView {
  [key: string]: unknown;
  summary?: unknown | undefined;
}

interface JobArtifactView {
  [key: string]: unknown;
  artifactId?: TaskId | undefined;
  artifactName?: string | undefined;
  artifactType?: string | undefined;
  status?: string | undefined;
  storageKind?: string | undefined;
}

interface JobEventView {
  [key: string]: unknown;
  createdAt?: string | undefined;
  eventId?: TaskId | undefined;
  message?: string | undefined;
  stage?: string | undefined;
  status?: string | undefined;
  type?: string | undefined;
}

interface PlatformCommandView {
  [key: string]: unknown;
  commandType?: string | undefined;
  status?: string | undefined;
}

interface PlatformJobView {
  [key: string]: unknown;
  status?: string | undefined;
}

interface QualityLoopView {
  [key: string]: unknown;
  attempts?: unknown | undefined;
  maxAttempts?: unknown | undefined;
  retryReason?: unknown | undefined;
}

defineProps<{
  agentEventColor: (event: TaskAgentTraceEvent) => string;
  agentEventLabel: (event: TaskAgentTraceEvent) => string;
  agentRuntime: AgentRuntimeView | null;
  agentToolLabel: (tool: unknown) => string;
  agentTrace: TaskAgentTraceEvent[];
  article: TaskArticle | null;
  articleHumanizer: ArticleHumanizerView;
  canViewTaskData: boolean;
  draftReview: DraftReviewView | null;
  formatTraceTime: (value: unknown) => string;
  jobArtifacts: JobArtifactView[];
  jobDetailError: string;
  jobEvents: JobEventView[];
  partialContent: string;
  platformCommand: PlatformCommandView | null;
  platformJob: PlatformJobView | null;
  prettyInput: string;
  prettyOutput: string;
  qualityLoop: QualityLoopView | null;
  state: TaskDetailState;
  task: TaskDetail | null;
  taskAccount: TaskAccount | null;
}>();

const emit = defineEmits<{
  (event: "cancel-task"): void;
  (event: "open-article"): void;
  (event: "retry-task"): void;
}>();
</script>

<template>
  <div class="detail-page-vue">
    <AppAlert v-if="state.error" type="error" show-icon :message="state.error" />
    <AppWorkspaceLoading v-if="state.loading" />

    <template v-else-if="task">
      <div
        v-if="article || ['queued', 'running'].includes(task.status) || task.status === 'failed'"
        class="page-toolbar-row page-toolbar-row-right"
      >
        <div class="page-actions">
          <AppButton v-if="article" type="primary" ghost size="large" @click="emit('open-article')">打开文章</AppButton>
          <AppButton
            v-if="['queued', 'running'].includes(task.status)"
            size="large"
            :loading="state.pendingAction === 'cancel'"
            @click="emit('cancel-task')"
          >
            取消任务
          </AppButton>
          <AppButton
            v-if="task.status === 'failed'"
            type="primary"
            size="large"
            :loading="state.pendingAction === 'retry'"
            @click="emit('retry-task')"
          >
            重试任务
          </AppButton>
        </div>
      </div>

      <AppRow :gutter="[20, 20]">
        <AppCol :xs="24" :xl="10">
          <AppCard class="page-panel" :bordered="false" title="任务信息">
            <div class="detail-list-vue">
              <div class="detail-row-vue">
                <strong>消息</strong><span>{{ task.message || "-" }}</span>
              </div>
              <div class="detail-row-vue">
                <strong>所属公众号</strong><span>{{ taskAccount?.name || task.accountName || "-" }}</span>
              </div>
              <div class="detail-row-vue">
                <strong>创建时间</strong><span>{{ task.createdAt || "-" }}</span>
              </div>
              <div class="detail-row-vue">
                <strong>更新时间</strong><span>{{ task.updatedAt || "-" }}</span>
              </div>
              <div class="detail-row-vue">
                <strong>开始时间</strong><span>{{ task.startedAt || "-" }}</span>
              </div>
              <div class="detail-row-vue">
                <strong>结束时间</strong><span>{{ task.finishedAt || "-" }}</span>
              </div>
              <div class="detail-row-vue">
                <strong>关联文章</strong><span>{{ task.articleId || "-" }}</span>
              </div>
              <div v-if="task.workspaceId" class="detail-row-vue">
                <strong>工作空间</strong><span>{{ task.workspaceId }}</span>
              </div>
              <div v-if="task.commandId" class="detail-row-vue">
                <strong>Command</strong><span>{{ task.commandId }}</span>
              </div>
              <div v-if="task.jobId" class="detail-row-vue">
                <strong>Job</strong><span>{{ task.jobId }}</span>
              </div>
              <div class="detail-row-vue">
                <strong>尝试次数</strong><span>{{ task.attempts || 0 }} / {{ task.maxAttempts || 0 }}</span>
              </div>
              <div class="detail-row-vue">
                <strong>超时</strong><span>{{ task.timeoutSeconds || 0 }} 秒</span>
              </div>
              <div class="detail-row-vue">
                <strong>执行 Worker</strong><span>{{ task.workerId || "-" }}</span>
              </div>
            </div>
          </AppCard>

          <AppCard class="page-panel" :bordered="false" title="Agent 运行态" style="margin-top: 20px">
            <div class="detail-list-vue">
              <div class="detail-row-vue">
                <strong>调度器</strong><span>{{ agentRuntime?.planner || "deterministic" }}</span>
              </div>
              <div class="detail-row-vue">
                <strong>下一步</strong><span>{{ agentRuntime?.nextAction || "-" }}</span>
              </div>
              <div class="detail-row-vue">
                <strong>轨迹事件数</strong><span>{{ agentTrace.length }}</span>
              </div>
              <div class="detail-row-vue">
                <strong>人味回修</strong
                ><span>{{ qualityLoop ? `${qualityLoop.attempts || 0} / ${qualityLoop.maxAttempts || 0}` : "-" }}</span>
              </div>
              <div v-if="draftReview?.summary" class="detail-row-vue">
                <strong>本轮判断</strong><span>{{ draftReview.summary }}</span>
              </div>
              <div v-if="qualityLoop?.retryReason" class="detail-row-vue">
                <strong>回修原因</strong><span>{{ qualityLoop.retryReason }}</span>
              </div>
            </div>
          </AppCard>

          <AppCard
            v-if="platformCommand || platformJob || jobEvents.length || jobArtifacts.length || jobDetailError"
            class="page-panel"
            :bordered="false"
            title="平台执行链路"
            style="margin-top: 20px"
          >
            <AppAlert v-if="jobDetailError" type="warning" show-icon :message="jobDetailError" />
            <div v-else class="detail-list-vue">
              <div class="detail-row-vue">
                <strong>Command 状态</strong
                ><span>{{ platformCommand?.status || (task.commandId ? "已记录" : "-") }}</span>
              </div>
              <div class="detail-row-vue">
                <strong>Command 类型</strong><span>{{ platformCommand?.commandType || "-" }}</span>
              </div>
              <div class="detail-row-vue">
                <strong>Job 状态</strong><span>{{ platformJob?.status || task.status || "-" }}</span>
              </div>
              <div class="detail-row-vue">
                <strong>Job 事件</strong><span>{{ jobEvents.length }}</span>
              </div>
              <div class="detail-row-vue">
                <strong>Job 产物</strong><span>{{ jobArtifacts.length }}</span>
              </div>
            </div>
          </AppCard>

          <AppCard v-if="article" class="page-panel" :bordered="false" title="关联文章" style="margin-top: 20px">
            <div class="summary-item">
              <strong>{{ article.title }}</strong>
              <span>{{ article.summary || "这篇文章已经和当前任务关联。" }}</span>
              <div class="rich-row-meta">
                <AppTag>{{ article.statusLabel || article.status }}</AppTag>
                <AppTag v-if="article.qualityLabel" color="blue">{{ article.qualityLabel }}</AppTag>
                <AppTag v-for="label in (articleHumanizer?.labels || []).slice(0, 3)" :key="label" color="orange">{{
                  label
                }}</AppTag>
                <span v-if="article.compositeScore !== null && article.compositeScore !== undefined"
                  >AI 味 {{ article.compositeScore }}</span
                >
              </div>
              <span v-if="articleHumanizer?.summary">{{ articleHumanizer.summary }}</span>
            </div>
          </AppCard>
        </AppCol>

        <AppCol :xs="24" :xl="14">
          <AppCard class="page-panel" :bordered="false" title="Agent 轨迹">
            <div v-if="agentTrace.length" class="agent-trace-list-vue">
              <article
                v-for="(event, index) in agentTrace"
                :key="`${event.at || 'event'}-${event.tool || 'agent'}-${index}`"
                class="agent-trace-item-vue"
              >
                <div class="agent-trace-head-vue">
                  <div class="rich-row-meta">
                    <AppTag :color="agentEventColor(event)">{{ agentToolLabel(event.tool) }}</AppTag>
                    <AppTag>{{ agentEventLabel(event) }}</AppTag>
                    <AppTag v-if="event.planner" color="purple">{{ event.planner }}</AppTag>
                  </div>
                  <span>{{ formatTraceTime(event.at) }}</span>
                </div>
                <span v-if="event.detail" class="agent-trace-copy-vue">{{ event.detail }}</span>
                <div
                  v-if="event.nextAction || (event.outputKeys && event.outputKeys.length)"
                  class="agent-trace-meta-vue"
                >
                  <span v-if="event.nextAction">下一步：{{ agentToolLabel(event.nextAction) }}</span>
                  <span v-if="event.outputKeys && event.outputKeys.length"
                    >输出：{{ event.outputKeys.join(" / ") }}</span
                  >
                </div>
              </article>
            </div>
            <span v-else class="agent-trace-copy-vue">Agent 还没开始记录轨迹。</span>
          </AppCard>

          <AppCard
            v-if="jobEvents.length"
            class="page-panel"
            :bordered="false"
            title="Job 事件"
            style="margin-top: 20px"
          >
            <div class="agent-trace-list-vue">
              <article v-for="event in jobEvents.slice(0, 8)" :key="event.eventId" class="agent-trace-item-vue">
                <div class="agent-trace-head-vue">
                  <div class="rich-row-meta">
                    <AppTag>{{ event.stage || event.type }}</AppTag>
                    <AppTag v-if="event.status">{{ event.status }}</AppTag>
                  </div>
                  <span>{{ formatTraceTime(event.createdAt) }}</span>
                </div>
                <span class="agent-trace-copy-vue">{{ event.message || "-" }}</span>
              </article>
            </div>
          </AppCard>

          <AppCard
            v-if="jobArtifacts.length"
            class="page-panel"
            :bordered="false"
            title="Job 产物"
            style="margin-top: 20px"
          >
            <div class="detail-list-vue">
              <div v-for="artifact in jobArtifacts.slice(0, 8)" :key="artifact.artifactId" class="detail-row-vue">
                <strong>{{ artifact.artifactName || artifact.artifactType }}</strong>
                <span>{{ artifact.status || artifact.storageKind || "-" }}</span>
              </div>
            </div>
          </AppCard>

          <AppCard v-if="partialContent" class="page-panel" :bordered="false" title="实时草稿" style="margin-top: 20px">
            <div class="code-panel-vue">
              <pre>{{ partialContent }}</pre>
            </div>
          </AppCard>

          <AppCard
            v-if="canViewTaskData"
            class="page-panel"
            :bordered="false"
            title="任务数据"
            style="margin-top: 20px"
          >
            <div class="code-panel-vue">
              <strong>输入</strong>
              <pre>{{ prettyInput }}</pre>
            </div>
            <div class="code-panel-vue">
              <strong>输出</strong>
              <pre>{{ prettyOutput }}</pre>
            </div>
          </AppCard>
        </AppCol>
      </AppRow>
    </template>
  </div>
</template>
