<script setup lang="ts">
import { computed } from "vue";
import { ACCOUNT_PROFILE_LANGUAGE_OPTIONS } from "@/features/account";
import type { CreativeBriefPreparation } from "../api/creative-brief-version.api";
import type { CreativeBriefPreview, CreativeRequirementField, CreativeRequirementOrigin } from "../api/creative-brief.api";
import type { CreativeSourceSnapshot } from "../api/creative-source.api";
import { CREATIVE_METHOD_OPTIONS, CREATIVE_SCOPE_LABELS } from "../model/creative-workspace.store";
import { parseTailConfigFromNotes, splitTailConfigNotes } from "../wechat-article/lib/tailConfig";
import { TAIL_RISK_MODE_OPTIONS } from "../wechat-article/config";
const props = defineProps<{
  compact?: boolean;
  value: CreativeBriefPreparation | CreativeBriefPreview;
  singleImageStepKey?: string | undefined;
  accountName?: string | undefined;
  platformKey?: string | undefined;
  sourceSnapshot?: CreativeSourceSnapshot | null;
}>();
const preparation = computed(() => "textSteps" in props.value ? props.value : null);
const sourceScopes = computed(() => preparation.value?.source?.scopes ?? props.sourceSnapshot?.sources ?? []);
const isWechat = computed(() => (preparation.value?.platform?.platformKey || props.platformKey) === "wechat_mp");
const imageCanvas = computed(() => {
  const effective = props.value.requirements.effective;
  if (effective.widthPx && effective.heightPx) return `${effective.widthPx} × ${effective.heightPx} 像素`;
  const canvas = props.value.requirements.contentDefaults?.image?.canvas;
  if (canvas?.mode === "pixels") return `${canvas.widthPx} × ${canvas.heightPx} 像素`;
  if (canvas?.mode === "ratio") return `${canvas.ratioWidth}:${canvas.ratioHeight}${preparation.value ? "" : "，生成前核对可用尺寸"}`;
  return "生成前选择可用尺寸";
});
const originLabels: Record<CreativeRequirementOrigin, string> = {
  user: "本次调整", account: "账号默认", platform: "平台建议", default: "系统默认", combined: "合并保留",
};
const effectiveFactors = computed(() => {
  const requirements = props.value.requirements;
  const effective = requirements.effective;
  const image = props.value.input.contentType === "image";
  const media = requirements.mediaPreferences;
  const fields: { key: CreativeRequirementField; label: string; value: unknown }[] = [
    { key: "positioning", label: "账号定位", value: effective.positioning },
    { key: "domain", label: "内容领域", value: effective.domain },
    { key: "topics", label: "关注主题", value: effective.topics },
    { key: "audience", label: "目标受众", value: effective.audience },
    { key: "tone", label: "表达语气", value: effective.tone },
    { key: "languageTag", label: "语言", value: ACCOUNT_PROFILE_LANGUAGE_OPTIONS.find((item) => item.value === effective.languageTag)?.label ?? effective.languageTag },
  ];
  if (image) fields.push(
    { key: "imageCount", label: "图片数量", value: `${effective.imageCount ?? requirements.contentDefaults?.image?.imageCount ?? 1} 张` },
    { key: "widthPx", label: "画布要求", value: imageCanvas.value },
    { key: media?.image?.style == null ? "visualStyle" : "mediaPreferences.image.style", label: "视觉风格",
      value: media?.image?.style ?? effective.visualStyle },
    { key: "mediaPreferences.image.composition", label: "画面构图", value: media?.image?.composition },
  );
  else fields.push(
    { key: "articleImageCount", label: "正文配图数量", value: effective.articleImageCount },
    { key: "visualStyle", label: "配图视觉基调", value: effective.visualStyle },
    { key: "writingPersona", label: "表达角色", value: effective.writingPersona },
    { key: "writingStyle", label: "表达手法", value: effective.writingStyle },
    { key: "mediaPreferences.text.structure", label: "文章结构", value: media?.text?.structure },
    { key: "mediaPreferences.text.lengthPreference", label: "篇幅与节奏", value: media?.text?.lengthPreference },
    { key: "mediaPreferences.text.referenceStyle", label: "引用方式", value: media?.text?.referenceStyle },
    { key: "targetWords", label: "目标字数", value: effective.targetWords ?? requirements.contentDefaults?.article?.targetWords },
    { key: "paragraphCount", label: "段落数量", value: effective.paragraphCount ?? requirements.contentDefaults?.article?.paragraphCount },
  );
  fields.push(
    { key: "avoidTerms", label: "避免词语与元素", value: effective.avoidTerms },
    { key: "mustPreserve", label: "必须保留", value: effective.mustPreserve },
    { key: "notes", label: "正文要求", value: image ? effective.notes : splitTailConfigNotes(effective.notes).body },
  );
  if (!image) {
    const tail = parseTailConfigFromNotes(effective.notes);
    fields.push(
      { key: "notes", label: "关注提示", value: tail.followEnabled ? tail.followText || "欢迎关注，获取更多相关内容。" : "关闭" },
      { key: "notes", label: "风险提示", value: [TAIL_RISK_MODE_OPTIONS.find((option) => option.value === tail.riskMode)?.label,
        tail.riskMode !== "off" ? tail.riskText : ""].filter(Boolean).join(" · ") },
    );
  }
  return fields.map((field) => {
    const origin = requirements.origins.find((item) => item.field === field.key);
    const text = Array.isArray(field.value) ? field.value.join("；") : String(field.value ?? "");
    return { ...field, text: text || (origin?.origin === "user" ? "本次不采用" : "未指定"),
      origin: origin ? originLabels[origin.origin] : "", protected: origin?.protectedValue };
  });
});
</script>

<template>
  <div class="creative-summary">
    <dl class="creative-summary-overview">
      <template v-if="value.input.accountId">
        <dt>创作账号</dt><dd>{{ accountName || '所选账号' }}<span v-if="preparation?.platform"> · {{ preparation?.platform.platformName }}</span></dd>
      </template>
      <dt>创作形式</dt>
      <dd>{{ isWechat
        ? value.input.contentType === 'image' ? '贴图号' : '公众号'
        : value.input.contentType === 'image' ? '图片' : '图文' }}</dd>
      <dt>创作方式</dt>
      <dd>{{ CREATIVE_METHOD_OPTIONS.find((item) => item.value === value.input.creationMethod)?.label }}</dd>
      <template v-if="preparation?.platform"><dt>规格参考</dt><dd>{{ preparation?.platform.sceneName }}</dd></template>
      <template v-if="value.input.intent || value.input.sources.length"><dt>创作方向</dt><dd>{{ value.input.intent || "根据已选来源创作" }}</dd></template>
      <template v-if="value.input.contentType === 'image' && value.input.requirements?.galleryPlan">
        <dt>组图标题</dt><dd>{{ value.input.requirements.galleryPlan.title || "待补写" }}</dd>
        <dt>配文</dt><dd>{{ value.input.requirements.galleryPlan.caption || "未填写" }}</dd>
        <template v-for="(text, i) in value.input.requirements.galleryPlan.pages" :key="i">
          <dt v-if="text">第 {{ i + 1 }} 张</dt><dd v-if="text">{{ text }}</dd>
        </template>
      </template>
      <template v-if="value.input.replicaMethod">
        <dt>复刻方式</dt><dd>{{ value.input.replicaMethod.mode === 'skip' ? '仅参考原文事实，不借鉴表达方法' : value.input.replicaMethod.method }}</dd>
      </template>
      <template v-if="preparation?.imageSteps.length">
        <dt>图片规格</dt><dd>{{ singleImageStepKey ? "本次补生成 1 张" : `${preparation?.imageSteps.length} 张` }} ·
          {{ preparation?.imageSteps.find((step) => step.stepKey === singleImageStepKey)?.size || preparation?.imageSteps[0]?.size }}</dd>
      </template>
      <template v-if="preparation && preparation.maximumQuotaUnits !== null">
      <dt>本次最高额度</dt>
      <dd>{{ singleImageStepKey
        ? preparation?.imageSteps.find((step) => step.stepKey === singleImageStepKey)?.maximumQuotaUnits ?? "待核对"
        : preparation.maximumQuotaUnits }} 额度</dd>
      </template>
    </dl>
    <section v-if="!compact || value.input.creationMethod !== 'independent'" aria-label="写作设置">
      <h3>写作设置</h3>
      <dl class="creative-effective-factors">
        <template v-for="field in effectiveFactors.filter(f => !compact || f.text !== '未指定')" :key="`${field.key}:${field.label}`">
          <dt>{{ field.label }}<small v-if="!compact">{{ field.origin }}{{ field.protected ? ' · 必须保留' : '' }}</small></dt>
          <dd>{{ field.text }}</dd>
        </template>
      </dl>
    </section>
    <section v-if="preparation" aria-label="生产模型与额度">
      <h3>使用的模型</h3>
      <div v-for="step in preparation.textSteps" :key="step.stepKey">
        <p>{{ step.model.name }} · {{ step.model.model }}<template v-if="step.maximumQuotaUnits !== null"> · 最高 {{ step.maximumQuotaUnits }} 额度</template><template v-else> · 使用你配置的模型，由供应商计费</template></p>
        <p>{{ step.model.dataHandlingNotice }}</p>
      </div>
      <div v-for="(step, index) in preparation.imageSteps" v-show="!singleImageStepKey || step.stepKey === singleImageStepKey" :key="step.stepKey">
        <p>第 {{ index + 1 }} 张 · {{ step.model.name }} · 最高 {{ step.maximumQuotaUnits }} 额度</p>
        <p>{{ step.model.dataHandlingNotice }}</p>
      </div>
    </section>
    <section v-if="sourceScopes.length" aria-label="已确认的来源范围">
      <h3>已确认的来源范围</h3>
      <div v-for="source in sourceScopes" :key="source.ordinal">
        <p>{{ source.ordinal + 1 }} · {{ value.input.sources[source.ordinal]?.label || value.input.sources[source.ordinal]?.url || '已采用的来源' }} · {{ CREATIVE_SCOPE_LABELS[source.readableScope] }}</p>
        <p v-for="warning in source.warnings" :key="warning.code">{{ warning.message }}</p>
      </div>
    </section>
  </div>
</template>
