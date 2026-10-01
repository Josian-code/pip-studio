<script setup lang="ts">
import type { CreativeBriefPreparation } from "../api/creative-brief-version.api";
import { CREATIVE_METHOD_OPTIONS, CREATIVE_SCOPE_LABELS } from "../model/creative-workspace.store";
defineProps<{ value: CreativeBriefPreparation; singleImageStepKey?: string | undefined }>();
</script>

<template>
  <div class="creative-summary">
    <dl>
      <dt>模式</dt>
      <dd>{{ value.input.creationMode === "general" ? "通用创作" : "社交媒体" }}</dd>
      <dt>方式</dt>
      <dd>{{ CREATIVE_METHOD_OPTIONS.find((item) => item.value === value.input.creationMethod)?.label }}</dd>
      <dt>形式</dt>
      <dd>{{ value.input.contentType === "image" ? "图片" : "图文" }}</dd>
      <template v-if="value.input.accountId"
        ><dt>账号</dt>
        <dd>{{ value.platform?.platformName }} · {{ value.input.accountId }}</dd></template
      >
      <template v-if="value.platform"
        ><dt>场景</dt>
        <dd>{{ value.platform.sceneName }}</dd></template
      >
      <dt>方向</dt>
      <dd>{{ value.input.intent || "根据已选来源创作" }}</dd>
      <dt>受众</dt>
      <dd>{{ value.requirements.effective.audience || "未指定" }}</dd>
      <dt>风格</dt>
      <dd>{{ (value.input.contentType === "image"
        ? value.requirements.effective.visualStyle
        : value.requirements.effective.writingStyle) || "未指定" }}</dd>
      <template v-if="value.imageSteps.length">
        <dt>图片</dt>
        <dd>{{ singleImageStepKey ? "本次补生成 1 张" : `${value.imageSteps.length} 张` }} ·
          {{ value.imageSteps.find((step) => step.stepKey === singleImageStepKey)?.size || value.imageSteps[0]?.size }}</dd>
        <dt>最高额度</dt>
        <dd>{{ singleImageStepKey
          ? `${value.imageSteps.find((step) => step.stepKey === singleImageStepKey)?.maximumQuotaUnits ?? "待核对"} 额度（本次）`
          : `${value.maximumQuotaUnits} 额度` }}</dd>
      </template>
      <dt>本次要求</dt>
      <dd>{{ value.requirements.effective.notes || "无补充要求" }}</dd>
      <dt>必须保留</dt>
      <dd>{{ value.requirements.effective.mustPreserve?.join("；") || "未指定" }}</dd>
    </dl>
    <details>
      <summary>全部有效条件</summary>
      <dl>
        <template v-for="(requirement, key) in value.requirements.effective" :key="key">
          <dt>{{ key }}</dt>
          <dd>{{ Array.isArray(requirement) ? requirement.join("；") : (requirement ?? "未指定") }}</dd>
        </template>
      </dl>
    </details>
    <section v-for="step in value.textSteps" :key="step.stepKey">
      <p>模型：{{ step.model.name }} · {{ step.model.model }}</p>
      <p>{{ step.model.dataHandlingNotice }}</p>
    </section>
    <section v-for="(step, index) in value.imageSteps" v-show="!singleImageStepKey || step.stepKey === singleImageStepKey"
      :key="step.stepKey">
      <p>第 {{ index + 1 }} 张 · {{ step.model.name }} · {{ step.maximumQuotaUnits }} 额度</p>
      <p>{{ step.model.dataHandlingNotice }}</p>
    </section>
    <section v-if="value.source">
      <p>来源 {{ value.source.scopes.length }} 项</p>
      <div v-for="source in value.source.scopes" :key="source.ordinal">
        <p>{{ source.ordinal + 1 }} · {{ CREATIVE_SCOPE_LABELS[source.readableScope] }}</p>
        <p v-for="warning in source.warnings" :key="warning.code">{{ warning.message }}</p>
      </div>
    </section>
  </div>
</template>
