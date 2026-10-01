<script setup lang="ts">
import { ArrowLeft, FileText, RefreshCw } from "lucide-vue-next";
import { AppAlert, AppButton } from "@/shared/ui";
import { useLegacyCreationRecoveryRuntime } from "../model/useLegacyCreationRecoveryRuntime";
import {
  legacyCommandStatusLabel, legacyCommandTypeLabel, legacyJobStatusLabel,
} from "../model/legacy-creation-recovery";

const runtime = useLegacyCreationRecoveryRuntime();
const { commandId, jobId, returnLocation, available, loading, error, snapshot, resolvingArticleId } = runtime;
</script>

<template>
  <main class="creative-workspace">
    <header class="creative-row creative-header">
      <h1>历史创作任务核对</h1>
      <div class="creative-row">
        <AppButton :icon="RefreshCw" :loading="loading" :disabled="!available" @click="runtime.reload">
          重新核对
        </AppButton>
        <RouterLink v-if="returnLocation" class="creative-row" :to="returnLocation">
          <ArrowLeft class="size-4" aria-hidden="true" />返回原创作输入
        </RouterLink>
      </div>
    </header>
    <AppAlert v-if="!available" type="warning" message="请切回原工作空间并确认原任务键和内容读取权限。" />
    <AppAlert v-if="error" type="error" :message="error" />
    <p v-if="loading" role="status">正在核对原任务…</p>
    <template v-if="snapshot">
      <section class="creative-input-section">
        <h2>原指令</h2>
        <p v-if="commandId">Command {{ snapshot.commandId }} · {{ legacyCommandTypeLabel(snapshot.commandType) }}
          · {{ legacyCommandStatusLabel(snapshot.commandStatus) }}</p>
        <p v-if="jobId">原 Job 键 {{ jobId }}</p>
        <AppAlert
          v-if="!snapshot.jobs.length && !snapshot.stickerPlan && !snapshot.stickerImage"
          type="warning"
          message="没有找到关联的异步图文任务。贴图规划也可能同步完成，不能仅凭此结果判断可以重新提交。"
        />
        <AppAlert v-if="snapshot.hasMoreJobs" type="warning" message="关联任务数量超过显示上限，请人工核对完整历史。" />
      </section>
      <section v-if="snapshot.stickerPlan" class="creative-input-section">
        <h2>贴图规划核对</h2>
        <p>原作品：{{ snapshot.stickerPlan.contentCandidatesAtLeast >= 2 ? "至少 2 条，需人工核对"
          : snapshot.stickerPlan.contentItemId ? snapshot.stickerPlan.contentItemId : "未定位到可审阅的唯一旧作品" }}</p>
        <p>规划用量记录：{{ snapshot.stickerPlan.usageRecordsAtLeast >= 2 ? "至少 2 条"
          : snapshot.stickerPlan.usageRecordsAtLeast === 1 ? "1 条" : "未找到记录" }}</p>
        <p>执行标记：{{ snapshot.stickerPlan.executionPhase === "completed" ? "已记录完成"
          : snapshot.stickerPlan.executionPhase === "executing" ? "结果待核对" : "历史命令未记录执行标记" }}</p>
        <AppButton
          v-if="snapshot.stickerPlan.contentItemId"
          :icon="FileText"
          :disabled="!available || loading"
          @click="runtime.openStickerOriginal"
        >审阅原稿</AppButton>
        <AppAlert type="warning" message="未找到作品或用量记录不能证明未执行、未计费；请勿用新请求重试原规划。" />
      </section>
      <section v-if="snapshot.stickerImage" class="creative-input-section">
        <h2>贴图生图核对</h2>
        <p>生图用量记录：{{ snapshot.stickerImage.usageRecordsAtLeast >= 2 ? "至少 2 条"
          : snapshot.stickerImage.usageRecordsAtLeast === 1 ? "1 条" : "未找到记录" }}</p>
        <p>执行标记：{{ snapshot.stickerImage.executionPhase === "completed" ? "已记录完成"
          : snapshot.stickerImage.executionPhase === "executing" ? "结果待核对" : "历史命令未记录执行标记" }}</p>
        <AppAlert type="warning" message="本页未核实原图片素材与供应商账单；没有用量记录不代表未执行或未计费，请勿重新生成。" />
      </section>
      <section v-if="snapshot.jobs.length" class="creative-input-section">
        <h2>已有任务</h2>
        <ul>
          <li v-for="job in snapshot.jobs" :key="job.jobId">
            Job {{ job.jobId }} · {{ legacyJobStatusLabel(job.status) }}
            <span v-if="job.legacyArticleId"> · 原文章 {{ job.legacyArticleId }}</span>
            <AppButton
              v-if="job.legacyArticleId"
              :icon="FileText"
              :loading="resolvingArticleId === job.legacyArticleId"
              :disabled="!available || loading || Boolean(resolvingArticleId)"
              @click="runtime.openOriginal(job.jobId, job.legacyArticleId)"
            >审阅原稿</AppButton>
          </li>
        </ul>
      </section>
      <AppAlert
        type="warning"
        message="本页只读取原状态，不会重试、生成或发送。审阅入口仅定位已核实的旧作品，不代表原任务成功或费用已结清；结果未知时请勿再次提交。"
      />
    </template>
  </main>
</template>

<style src="../styles/CreativeWorkspace.css"></style>
