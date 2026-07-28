<script setup lang="ts">
import { computed, ref } from "vue";
import { normalizeTemplateComponentHtml } from "../lib/templateAssetPack";
import { sanitizeTemplateAssetPreviewHtml } from "../lib/templateAssetPreviewSanitizer";
import type { TemplateAssetPack, TemplateAssetRecord, TemplateComponent } from "../lib/templateAssetPack";

interface TemplateAssetPackViewProps {
  pack?: TemplateAssetPack | null | undefined;
  compact?: boolean | undefined;
  interactive?: boolean | undefined;
  insertableOnly?: boolean | undefined;
  limit?: number | undefined;
  emptyText?: string | undefined;
}

const props = withDefaults(defineProps<TemplateAssetPackViewProps>(), {
  pack: null,
  compact: false,
  interactive: false,
  insertableOnly: false,
  limit: 0,
  emptyText: "当前没有可展示的可复用组件。",
});

type ComponentOrigin = "system" | "template";

type TemplateComponentGroup = {
  items: TemplateComponent[];
  key: string;
  order: number;
  title: string;
};

const emit = defineEmits<{
  "insert-component": [component: TemplateComponent];
  "drag-component": [component: TemplateComponent];
  "drag-end": [];
}>();

const componentTypeLabels: Record<string, string> = {
  page_container: "整页容器",
  cover: "封面",
  intro: "导语",
  section_header: "大标题",
  subsection_header: "中标题",
  section_card: "章节卡片",
  paragraph_block: "正文段落",
  key_point: "重点提示",
  quote: "引用卡",
  image_card: "图片卡",
  image_grid: "图片组",
  list_card: "列表卡",
  data_card: "数据卡",
  chart: "图表",
  comparison: "对比卡",
  timeline: "时间线",
  hot_list: "热点列表",
  trend_list: "趋势列表",
  process: "流程卡",
  warning: "提醒卡",
  conclusion: "结语",
  tags: "标签组",
  footer: "页尾",
  svg_decoration: "SVG 装饰",
  animation: "动效组件",
};

const hiddenSummaryTexts = new Set(["基于当前排版模板补齐的通用写作组件", "模板组件与通用写作组件"]);
const activeOriginTab = ref<ComponentOrigin>("template");

function isRecord(value: unknown): value is TemplateAssetRecord {
  return Boolean(value && typeof value === "object");
}

function componentTypeLabel(type: unknown) {
  return componentTypeLabels[String(type || "").trim()] || String(type || "组件");
}

function componentHeadingTag(component: TemplateComponent) {
  const html = String(
    component?.wechat_safe_html || component?.normalized_html || component?.raw_html || ""
  ).toLowerCase();
  const match = html.match(/<h([1-6])\b/);
  return match ? `h${match[1]}` : "";
}

function componentDisplayLabel(component: TemplateComponent) {
  const componentType = String(component?.component_type || "").trim();
  if (componentOriginKind(component) === "template") {
    return String(component?.component_name || componentTypeLabel(componentType));
  }
  if (componentType === "section_header" || componentType === "subsection_header") {
    const headingTag = componentHeadingTag(component);
    if (headingTag === "h4" || headingTag === "h5" || headingTag === "h6") return "小标题";
    if (headingTag === "h3") return "中标题";
    if (headingTag === "h1" || headingTag === "h2") return "大标题";
  }
  return String(component?.component_name || componentTypeLabel(componentType));
}

function componentKey(component: TemplateComponent) {
  const componentId = component.component_id;
  if (typeof componentId === "string" || typeof componentId === "number" || typeof componentId === "symbol") {
    return componentId;
  }
  return String(componentId ?? componentDisplayLabel(component));
}

function isInsertableComponent(component: TemplateComponent | null | undefined) {
  if (!component || component.component_type === "page_container") return false;
  if (component.insertable === false) return false;
  const html = String(component.wechat_safe_html || component.normalized_html || component.raw_html || "");
  return Boolean(html.trim());
}

function componentOriginKind(component: TemplateComponent): ComponentOrigin {
  const origin = String(component?.component_origin || "").trim();
  if (origin === "system" || String(component?.component_id || "").startsWith("synthetic:")) return "system";
  return "template";
}

function componentRepeatCount(component: TemplateComponent) {
  const usageCount = Number(component?.prototype_usage_count || component?.source_usage_count || 0);
  return Number.isFinite(usageCount) ? usageCount : 0;
}

function stripStyleNoise(value: unknown) {
  return String(value || "")
    .replace(/视觉特征：.*$/g, "")
    .replace(/视觉样式/g, "版式")
    .replace(/\s+/g, " ")
    .replace(/[，,；;。]\s*$/g, "")
    .trim();
}

function defaultUsageText(component: TemplateComponent) {
  const componentType = String(component?.component_type || "").trim();
  const name = String(component?.component_name || "").trim();
  if (componentOriginKind(component) === "system") {
    return stripStyleNoise(component?.component_role) || "适合临时补一个通用正文结构。";
  }
  if (componentType === "cover") return "适合放在文章最开头，承接主标题和主题引入。";
  if (componentType === "intro") return "适合开篇导语、背景交代或摘要说明。";
  if (componentType === "section_header") return "适合开启一个大章节。";
  if (componentType === "subsection_header") {
    if (componentHeadingTag(component) === "h4") return "适合章节里的段落标题。";
    return "适合章节内部的中标题或编号小节。";
  }
  if (componentType === "paragraph_block") return "适合承载普通正文段落。";
  if (componentType === "quote") return "适合引用、金句或需要单独凸显的判断。";
  if (componentType === "key_point" && name.includes("标签")) return "适合一组标签式重点提示，整块拖入后再改文字。";
  if (componentType === "key_point") return "适合强调一个核心判断、提醒或结论。";
  if (componentType === "warning") return "适合问题、风险、误区和对应策略。";
  if (componentType === "process") return "适合步骤、流程和连续策略拆解。";
  if (componentType === "list_card") return "适合并列要点、模块清单或标签展示。";
  if (componentType === "data_card") return "适合关键数字、指标或事实快照。";
  if (componentType === "comparison") return "适合两组对象、方案或状态的并列比较。";
  if (componentType === "timeline") return "适合阶段推进、时间线或事件脉络。";
  if (componentType === "conclusion") return "适合文章结尾的收束、总结或行动提示。";
  return stripStyleNoise(component?.component_role) || "适合复用当前模板里的这一类版式块。";
}

function componentRoleText(component: TemplateComponent) {
  const isTemplate = componentOriginKind(component) === "template";
  const cleaned = stripStyleNoise(component?.component_role);
  const base = isTemplate ? defaultUsageText(component) : cleaned || defaultUsageText(component);
  const normalized = base.replace(/^适用于/, "适合").replace(/^适合于/, "适合");
  const usageText = normalized.startsWith("适合") ? normalized : `适合：${normalized}`;
  const usageCount = componentRepeatCount(component);
  if (isTemplate && usageCount > 1) {
    return `${usageText} 同结构 ${usageCount} 次，可重复拖拽。`;
  }
  return usageText;
}

function escapeHtml(value: unknown) {
  return String(value ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

function slotFallbackValue(component: TemplateComponent, slotName: string) {
  const mockData = component?.mock_data || {};
  if (mockData[slotName] !== undefined && mockData[slotName] !== null && String(mockData[slotName]).trim()) {
    return mockData[slotName];
  }
  const slot = component?.slots?.[slotName] || {};
  if (typeof slot === "string" && slot.trim()) {
    return slot;
  }
  const slotRecord = isRecord(slot) ? slot : {};
  if (
    slotRecord["original"] !== undefined &&
    slotRecord["original"] !== null &&
    String(slotRecord["original"]).trim()
  ) {
    return slotRecord["original"];
  }
  const kind = String(slotRecord["kind"] || slotRecord["type"] || slotName || "")
    .trim()
    .toLowerCase();
  if (kind === "image_url") return "https://picsum.photos/800/420";
  if (kind === "image_alt") return "示例图片";
  if (kind === "section_title" || kind === "item_title" || kind === "title") {
    return componentDisplayLabel(component);
  }
  if (kind === "quote") return "这里是一句需要重点强调的判断。";
  if (kind === "key_point") return "这里是一条核心观点。";
  if (kind === "data_value") return "42%";
  if (kind === "list_item") return "列表要点";
  if (kind === "label") {
    const componentType = String(component?.component_type || "").trim();
    if (componentType === "subsection_header") return "1";
    if (componentType === "quote") return "";
    if (componentType === "data_card") return "指标";
    return "标签";
  }
  return "这里是一段可直接编辑的正文。";
}

function hydrateComponentHtml(component: TemplateComponent) {
  const html = String(component?.wechat_safe_html || component?.normalized_html || component?.raw_html || "").trim();
  if (!html) return "";
  const hydrated = html.replace(/\{\{\s*([^{}]+?)\s*\}\}/g, (_match, slotName) =>
    escapeHtml(slotFallbackValue(component, String(slotName || "").trim()))
  );
  return normalizeTemplateComponentHtml(component, hydrated);
}

function previewHtml(component: TemplateComponent) {
  const html = hydrateComponentHtml(component);
  return sanitizeTemplateAssetPreviewHtml(html);
}

const visibleComponents = computed<TemplateComponent[]>(() => {
  const items = Array.isArray(props.pack?.components) ? props.pack.components : [];
  const filtered = props.insertableOnly ? items.filter((item) => isInsertableComponent(item)) : items;
  return props.limit > 0 ? filtered.slice(0, props.limit) : filtered;
});

const visibleComponentCounts = computed(() =>
  visibleComponents.value.reduce(
    (counts, component) => {
      counts[componentOriginKind(component)] += 1;
      return counts;
    },
    { system: 0, template: 0 } as Record<ComponentOrigin, number>
  )
);

const originTabs = computed<Array<{ count: number; key: ComponentOrigin; label: string }>>(() => [
  { key: "template", label: "模板组件", count: visibleComponentCounts.value.template },
  { key: "system", label: "系统组件", count: visibleComponentCounts.value.system },
]);

const selectedOriginTab = computed<ComponentOrigin>(() => {
  if (visibleComponentCounts.value[activeOriginTab.value] > 0) return activeOriginTab.value;
  if (visibleComponentCounts.value.template > 0) return "template";
  if (visibleComponentCounts.value.system > 0) return "system";
  return activeOriginTab.value;
});

function switchOriginTab(key: ComponentOrigin) {
  if (!visibleComponentCounts.value[key]) return;
  activeOriginTab.value = key;
}

function templateCategoryKey(component: TemplateComponent) {
  const componentType = String(component?.component_type || "").trim();
  const tagName = componentHeadingTag(component);
  if (["cover", "intro", "conclusion", "footer"].includes(componentType)) return "structure";
  if (componentType === "section_header") return "large_heading";
  if (componentType === "subsection_header") return tagName === "h4" ? "small_heading" : "middle_heading";
  if (componentType === "paragraph_block") return "body";
  if (["image_card", "image_grid", "chart", "svg_decoration", "animation"].includes(componentType)) return "visual";
  if (
    [
      "section_card",
      "key_point",
      "quote",
      "warning",
      "list_card",
      "data_card",
      "comparison",
      "timeline",
      "process",
      "hot_list",
      "trend_list",
      "tags",
    ].includes(componentType)
  ) {
    return "cards";
  }
  return "other";
}

function systemCategoryKey(component: TemplateComponent) {
  const componentType = String(component?.component_type || "").trim();
  if (componentType === "section_header" || componentType === "subsection_header") return "system_headings";
  if (componentType === "paragraph_block") return "system_body";
  if (componentType === "image_card") return "system_media";
  return "system_cards";
}

const componentCategoryMeta: Record<string, { order: number; title: string }> = {
  body: { title: "正文", order: 5 },
  structure: { title: "首尾组件", order: 10 },
  large_heading: { title: "大标题", order: 20 },
  middle_heading: { title: "中标题", order: 30 },
  small_heading: { title: "小标题", order: 40 },
  cards: { title: "卡片 / 清单", order: 60 },
  visual: { title: "图片 / 动效", order: 70 },
  other: { title: "其他组件", order: 90 },
  system_body: { title: "正文", order: 5 },
  system_headings: { title: "标题", order: 10 },
  system_cards: { title: "通用卡片", order: 30 },
  system_media: { title: "图片", order: 40 },
};

const visibleComponentGroups = computed(() => {
  const selectedOrigin = selectedOriginTab.value;
  const groups = new Map<string, TemplateComponentGroup>();
  visibleComponents.value
    .filter((component) => componentOriginKind(component) === selectedOrigin)
    .forEach((component) => {
      const key = selectedOrigin === "template" ? templateCategoryKey(component) : systemCategoryKey(component);
      const meta = componentCategoryMeta[key] || componentCategoryMeta["other"] || { order: 99, title: "其他组件" };
      let group = groups.get(key);
      if (!group) {
        group = { key, title: meta.title, order: meta.order, items: [] };
        groups.set(key, group);
      }
      group.items.push(component);
    });
  return Array.from(groups.values()).sort((left, right) => left.order - right.order);
});

const displayTemplateSummary = computed(() => {
  const summary = String(props.pack?.template_meta?.visual_summary || "").trim();
  if (!summary || hiddenSummaryTexts.has(summary)) return "";
  return summary;
});

const componentMap = computed(() => {
  const map = new Map<unknown, TemplateComponent>();
  const items = Array.isArray(props.pack?.components) ? props.pack.components : [];
  items.forEach((item) => {
    if (item?.component_id) map.set(item.component_id, item);
  });
  return map;
});

function parentComponent(component: TemplateComponent) {
  if (!component?.parent_component_id) return null;
  return componentMap.value.get(component.parent_component_id) || null;
}

function childTypeText(component: TemplateComponent) {
  const types = Array.isArray(component?.contains_component_types) ? component.contains_component_types : [];
  if (!types.length) return "";
  return types.map((type) => componentTypeLabel(type)).join(" / ");
}

function handleDragStart(event: DragEvent, component: TemplateComponent) {
  if (!props.interactive || !isInsertableComponent(component)) return;
  const payload = {
    componentId: component.component_id,
    componentName: component.component_name,
    componentType: component.component_type,
    componentOrigin: componentOriginKind(component),
    html: hydrateComponentHtml(component),
  };
  const dataTransfer = event.dataTransfer as DataTransfer;
  dataTransfer.effectAllowed = "copy";
  dataTransfer.setData("application/x-pip-template-component", JSON.stringify(payload));
  dataTransfer.setData("text/plain", String(payload.componentName || componentTypeLabel(payload.componentType)));
  emit("drag-component", component);
}

function handleDragEnd() {
  emit("drag-end");
}
</script>

<template>
  <div class="asset-pack-view" :class="{ compact }">
    <div v-if="pack?.template_meta" class="asset-pack-head">
      <div>
        <strong>{{ pack.template_meta.template_name || "未命名组件包" }}</strong>
        <span v-if="displayTemplateSummary">{{ displayTemplateSummary }}</span>
      </div>
      <div class="asset-pack-stats">
        <span>{{ visibleComponents.length }} 个组件</span>
        <span v-if="visibleComponentCounts.system">系统 {{ visibleComponentCounts.system }}</span>
        <span v-if="visibleComponentCounts.template">模板 {{ visibleComponentCounts.template }}</span>
        <span>{{ Object.keys(pack.slots || {}).length }} 个插槽</span>
      </div>
    </div>

    <div v-if="visibleComponents.length" class="asset-component-list">
      <div class="asset-component-tabs" role="tablist" aria-label="组件来源">
        <button
          v-for="tab in originTabs"
          :key="tab.key"
          type="button"
          class="asset-component-tab"
          :class="{ active: selectedOriginTab === tab.key }"
          :disabled="!tab.count"
          role="tab"
          :aria-selected="selectedOriginTab === tab.key"
          @click="switchOriginTab(tab.key)"
        >
          <span>{{ tab.label }}</span>
          <strong>{{ tab.count }}</strong>
        </button>
      </div>

      <section
        v-for="group in visibleComponentGroups"
        :key="group.key"
        class="asset-component-group"
        :class="`is-${group.key}`"
      >
        <div class="asset-component-group-title">
          <strong>{{ group.title }}</strong>
          <span>{{ group.items.length }}</span>
        </div>
        <article
          v-for="component in group.items"
          :key="componentKey(component)"
          class="asset-component-card"
          :class="[
            `is-${componentOriginKind(component)}`,
            { interactive: interactive && isInsertableComponent(component) },
          ]"
          :draggable="interactive && isInsertableComponent(component)"
          @dragstart="handleDragStart($event, component)"
          @dragend="handleDragEnd"
        >
          <div class="asset-component-meta">
            <div class="asset-component-title-row">
              <strong>{{ componentDisplayLabel(component) }}</strong>
              <span v-if="componentRepeatCount(component) > 1" class="asset-component-origin-badge">
                同结构 {{ componentRepeatCount(component) }}
              </span>
            </div>
            <p>{{ componentRoleText(component) }}</p>
          </div>

          <div class="asset-component-preview-shell">
            <div class="asset-component-preview" v-html="previewHtml(component)"></div>
          </div>

          <div v-if="interactive && isInsertableComponent(component)" class="asset-component-actions">
            <button type="button" class="asset-insert-btn" @click="$emit('insert-component', component)">
              替换当前段落 / 拖进插入
            </button>
          </div>
          <div v-else-if="interactive" class="asset-component-actions is-disabled">
            <span>这个组件暂时没有可插入的 HTML</span>
          </div>
        </article>
      </section>
    </div>

    <div v-else class="asset-pack-empty">{{ emptyText }}</div>
  </div>
</template>

<style scoped src="../styles/TemplateAssetPackView.css"></style>
