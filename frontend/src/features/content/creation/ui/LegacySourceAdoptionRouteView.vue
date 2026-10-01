<script setup lang="ts">
import { onMounted, ref, watch } from "vue";
import { ArrowLeft, Check, ChevronLeft, ChevronRight, RefreshCw, Search } from "lucide-vue-next";
import { AppAlert, AppButton, AppConfirmModal, AppInput, AppSelect, AppTextarea } from "@/shared/ui";
import { useLegacySourceAdoptionRuntime } from "../model/useLegacySourceAdoptionRuntime";
import { creativeSceneSelectable } from "../model/creative-workspace.store";

const runtime = useLegacySourceAdoptionRuntime();
const confirmation = ref(false);
watch(runtime.pending, (value) => { if (value) confirmation.value = false; });
watch(runtime.mode, (value) => {
  if (value === "social" && runtime.accounts.value.length === 0) void runtime.loadAccounts();
});
onMounted(() => {
  if (runtime.mode.value === "social") void runtime.loadAccounts();
});
</script>

<template>
  <main class="creative-workspace">
    <header class="creative-row creative-header">
      <h1>从历史作品创作</h1>
      <RouterLink class="creative-row" to="/drafts"><ArrowLeft class="size-4" aria-hidden="true" />返回作品</RouterLink>
    </header>
    <AppAlert v-if="!runtime.available.value" type="warning" message="原作品定位或工作空间无效，请返回原作品重新选择。" />
    <AppAlert v-if="runtime.error.value" type="error" :message="runtime.error.value" />
    <p v-if="runtime.loading.value" role="status">正在读取原正文…</p>
    <section v-if="runtime.pending.value" class="creative-input-section">
      <h2>核对原采用结果</h2>
      <AppButton :icon="RefreshCw" :loading="runtime.busy.value" :disabled="!runtime.available.value"
        @click="runtime.recover">按原请求键核对</AppButton>
    </section>
    <template v-if="runtime.source.value && !runtime.pending.value">
      <section class="creative-input-section">
        <div class="creative-row">
          <h2>{{ runtime.source.value.title || "未命名原稿" }}</h2>
          <AppButton :icon="RefreshCw" :disabled="runtime.busy.value" @click="runtime.restore">重新读取</AppButton>
        </div>
        <p>原正文版本 {{ runtime.source.value.versionNo }}</p>
        <label class="creative-field">
          <span>{{ runtime.source.value.contentType === "image" ? "原配文" : "原正文" }}</span>
          <AppTextarea :value="runtime.source.value.contentType === 'image'
            ? runtime.source.value.caption || runtime.source.value.summary || runtime.source.value.title
            : runtime.source.value.markdown || runtime.source.value.html || runtime.source.value.summary"
            :rows="8" readonly aria-label="待审阅的原正文" />
        </label>
        <AppAlert v-if="runtime.source.value.images.length || runtime.source.value.cover" type="warning"
          message="本次只读取已有文字；原图和封面未被理解或复制，请在创作工作区核对资料范围。" />
      </section>
      <section class="creative-input-section">
        <h2>新作品</h2>
        <label class="creative-field">
          <span>创作模式</span>
          <AppSelect :value="runtime.mode.value" :disabled="!runtime.canWrite.value || runtime.busy.value"
            :options="[{ value: 'general', label: '通用创作' }, { value: 'social', label: '社交媒体' }]"
            aria-label="创作模式" @change="runtime.mode.value = $event as 'general' | 'social'" />
        </label>
        <div v-if="runtime.mode.value === 'social'" class="creative-input-section">
          <h3>目标账号</h3>
          <p v-if="runtime.selectedAccount.value">{{ runtime.selectedAccount.value.name }} · {{ runtime.selectedAccount.value.platformName }}</p>
          <div class="creative-row">
            <AppInput v-model:value="runtime.accountQuery.value" aria-label="搜索账号" placeholder="搜索账号"
              @keydown.enter.prevent="runtime.loadAccounts()" />
            <AppButton :icon="Search" :disabled="runtime.busy.value" @click="runtime.loadAccounts()">查找账号</AppButton>
          </div>
          <ul class="creative-choice-list">
            <li v-for="account in runtime.accounts.value" :key="account.id">
              <button type="button" :disabled="runtime.busy.value" :aria-pressed="runtime.selectedAccount.value?.id === account.id"
                @click="runtime.chooseAccount(account)">
                <strong>{{ account.name || "未命名账号" }} · {{ account.platformName }}</strong>
                <span>{{ account.audienceSummary || "受众未填写" }} · {{ account.writingStyleSummary || "风格未填写" }}</span>
              </button>
            </li>
          </ul>
          <div class="creative-row creative-pagination">
            <AppButton :icon="ChevronLeft" aria-label="上一页账号" :disabled="runtime.accountPage.value <= 1"
              @click="runtime.loadAccounts(runtime.accountPage.value - 1)" />
            <span>{{ runtime.accountPage.value }} / {{ Math.max(1, Math.ceil(runtime.accountTotal.value / 20)) }}</span>
            <AppButton :icon="ChevronRight" aria-label="下一页账号"
              :disabled="runtime.accountPage.value * 20 >= runtime.accountTotal.value"
              @click="runtime.loadAccounts(runtime.accountPage.value + 1)" />
          </div>
          <template v-if="runtime.selectedAccount.value">
            <h3>发布场景</h3>
            <p v-if="runtime.scenesLoading.value" role="status">正在读取场景…</p>
            <p v-else-if="runtime.capability.value && !runtime.capability.value.totalCount">该账号暂无可选场景，可更换账号或使用通用创作。</p>
            <ul class="creative-choice-list">
              <li v-for="scene in runtime.capability.value?.records ?? []" :key="scene.sceneKey">
                <button type="button" :disabled="runtime.busy.value || runtime.scenesLoading.value
                  || !creativeSceneSelectable(scene, runtime.capability.value)"
                  :aria-pressed="runtime.selectedScene.value?.sceneKey === scene.sceneKey"
                  @click="runtime.chooseScene(scene)">
                  <strong>{{ scene.name }} · {{ scene.contentType === 'article' ? '图文' : scene.contentType === 'image' ? '图片' : '暂不支持' }}</strong>
                  <span>{{ creativeSceneSelectable(scene, runtime.capability.value) ? '可选择'
                    : scene.create.blockedReasons.map((reason) => reason.message).join('；') || '该场景暂不可用于创作' }}</span>
                </button>
              </li>
            </ul>
            <p v-if="runtime.selectedScene.value">已选：{{ runtime.selectedScene.value.name }}</p>
            <div class="creative-row creative-pagination">
              <AppButton :icon="ChevronLeft" aria-label="上一页场景" :disabled="runtime.scenesLoading.value || runtime.scenePage.value <= 1"
                @click="runtime.loadScenes(runtime.scenePage.value - 1)" />
              <span>{{ runtime.scenePage.value }} / {{ Math.max(1, Math.ceil((runtime.capability.value?.totalCount ?? 0) / 20)) }}</span>
              <AppButton :icon="ChevronRight" aria-label="下一页场景"
                :disabled="runtime.scenesLoading.value || runtime.scenePage.value * 20 >= (runtime.capability.value?.totalCount ?? 0)"
                @click="runtime.loadScenes(runtime.scenePage.value + 1)" />
            </div>
          </template>
        </div>
        <label v-else class="creative-field">
          <span>内容形式</span>
          <AppSelect :value="runtime.targetType.value" :disabled="runtime.busy.value"
            :options="[{ value: 'article', label: '图文' }, { value: 'image', label: '图片' }]"
            aria-label="内容形式" @change="runtime.targetType.value = $event as 'article' | 'image'" />
        </label>
        <label class="creative-field"><span>目标受众</span>
          <AppInput v-model:value="runtime.audience.value" :disabled="runtime.busy.value" aria-label="目标受众" />
        </label>
        <label class="creative-field"><span>创作风格</span>
          <AppInput v-model:value="runtime.writingStyle.value" :disabled="runtime.busy.value" aria-label="创作风格" />
        </label>
        <label class="creative-field"><span>补充要求</span>
          <AppTextarea v-model:value="runtime.notes.value" :disabled="runtime.busy.value" :rows="3" aria-label="补充要求" />
        </label>
        <AppButton :icon="Check" type="primary" :loading="runtime.busy.value"
          :disabled="!runtime.canAdopt.value || Boolean(runtime.error.value)"
          @click="confirmation = true">审阅并继续创作</AppButton>
      </section>
    </template>
    <AppConfirmModal :open="confirmation" title="采用原稿资料" tone="info"
      description="将本次查看的原正文作为新创作资料，原作品不变。进入工作区后还需审阅实际读取范围，不会自动生成或发送。"
      ok-text="采用资料" @confirm="confirmation = false; runtime.adopt()" @cancel="confirmation = false" />
  </main>
</template>

<style src="../styles/CreativeWorkspace.css"></style>
