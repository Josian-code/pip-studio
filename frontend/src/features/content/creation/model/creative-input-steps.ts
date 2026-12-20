import type { CreativeBriefInput } from "../api/creative-brief.api";

/** 新建创作的步骤只组织输入顺序；权限、资格与保存仍由服务端决定。 */
export type CreativeInputStep = 0 | 1 | 2 | 3 | 4;

/** 仅表达条件面板导航，不代表条件已保存、审阅或获得收费授权。 */
export type CreativeInputNavigationResult =
  | { kind: "advanced"; step: CreativeInputStep }
  | { kind: "invalid"; step: CreativeInputStep; reason: string }
  | { kind: "ready" }
  | { kind: "blocked" };

/** 宿主控制条件与账号选择，业务动作仍由原Runtime负责。 */
export interface CreativeInputPanelNavigation {
  advanceGuidedInput(): CreativeInputNavigationResult;
  revealInputStep(step?: CreativeInputStep): CreativeInputNavigationResult;
  openAccountPicker(): void;
}

function sourceIssue(input: CreativeBriefInput): string {
  const sources = input.sources ?? [];
  switch (input.creationMethod) {
    case "inspiration":
      return sources.some((source) => source.kind === "inspiration") ? "" : "请选择一条灵感";
    case "replica":
      return sources.some((source) => source.kind === "link") ? "" : "请添加原文链接";
    case "material":
      if (!sources.some((source) => source.kind === "material")) return "请上传创作资料";
      return sources.some((source) => (source.kind === "material" || source.kind === "text") && !source.role)
        ? "请为每份资料选择用途"
        : "";
    case "independent":
      return "";
    default:
      return "请选择创作方式";
  }
}

/** 数字控件保留用户输入，错误直接阻止继续，避免画面与实际要求不一致。 */
export function creativeSpecificationIssue(input: CreativeBriefInput, inheritedImageCount?: number): string {
  const facts = input.requirements?.mustPreserve;
  if (facts && (facts.length > 100 || facts.some((fact) => !fact.trim() || fact.length > 500))) {
    return "必须保留的事实每行一条，最多 100 条，每条 1 至 500 字。请删除空行。";
  }
  const count = input.requirements?.imageCount ?? inheritedImageCount;
  if (input.contentType === "image" && count != null
    && input.requirements?.galleryPlan?.pages?.slice(count).some((page) => page.trim())) {
    return "还有逐页文案超出图片数量。请恢复张数，或清空多出的文案。";
  }
  const fields = input.contentType === "image"
    ? [{ value: input.requirements?.imageCount, max: 20, label: "图片数量" }]
    : input.contentType === "article" ? [
      { value: input.requirements?.targetWords, max: 100000, label: "目标字数" },
      { value: input.requirements?.articleImageCount, max: 20, min: 0, label: "正文配图数量" },
      { value: input.requirements?.paragraphCount, max: 500, min: 0, label: "段落数量" },
    ] : [];
  const invalid = fields.find((field) => field.value != null
    && (!Number.isInteger(field.value) || field.value < ("min" in field ? field.min : 1) || field.value > field.max));
  return invalid ? `${invalid.label}需填写 ${"min" in invalid ? invalid.min : 1} 至 ${invalid.max} 的整数，或清空以继承默认值。` : "";
}

/** 进入下一步前的最小用户输入，不能替代 Brief 校验或平台资格。 */
export function creativeInputStepIssue(input: CreativeBriefInput, step: CreativeInputStep, inheritedImageCount?: number): string {
  if (step === 0) {
    if (input.creationMode === "social" && !input.accountId) return "请选择账号，或切换到通用创作";
    if (input.creationMode === "general"
      && input.contentType !== "article" && input.contentType !== "image") {
      return "请选择当前可创作的内容形式";
    }
    return "";
  }
  if (step === 1) {
    if (!input.creationMethod) return "请选择创作方式";
    return input.creationMode === "social" ? sourceIssue(input) : "";
  }
  if (step === 2) return sourceIssue(input);
  if (step === 3) {
    if (input.contentType !== "article" && input.contentType !== "image") return "请选择当前可创作的内容形式";
    return input.creationMethod === "independent" ? "" : creativeSpecificationIssue(input, inheritedImageCount);
  }
  if (step === 4) return "";
  return "";
}
