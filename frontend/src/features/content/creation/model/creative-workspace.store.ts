import { computed, ref } from "vue";
import { defineStore } from "pinia";
import type { AccountProfileSnapshot } from "@/features/account";
import type { CreationContentType } from "@/entities/content";
import type { PublishCapabilityDetail, PublishSceneCapability } from "@/features/publish";
import type { CreativeBriefInput, CreativeBriefSnapshot, CreationMethod } from "../api/creative-brief.api";
import type { CreativeBriefPreparation, CreativeBriefVersion } from "../api/creative-brief-version.api";
import type {
  ContentDocument,
  ContentRevision,
  ContentRevisionWorkspace,
  ContentRevisionPage,
} from "../api/content-revision.api";
import type { CreativeSourceResolution, CreativeSourceSnapshot } from "../api/creative-source.api";
import type { CreativeGeneration } from "../api/creative-generation.api";
import type { CreativeReplicaAnalysis } from "../api/creative-replica-analysis.api";
import type { ContentEdit } from "../api/content-edit.api";
import type { ImageEditPreparation } from "../api/content-image-edit.api";
import { creativeDocumentKey } from "../lib/creative-document";
import { contentWorkspaceRegistry } from "./content-workspace-registry";

/** 图文和手工图片组可沉淀作品；视频/音频尚无成品工作区。 */
export const CREATIVE_CONTENT_OPTIONS = [
  { label: "图文", value: "article" },
  { label: "图片", value: "image" },
  { label: "视频（未接入）", value: "video", disabled: true },
  { label: "音频（未接入）", value: "audio", disabled: true },
];
/** 四种主来源方式，辅助资料不改变方式。 */
export const CREATIVE_METHOD_OPTIONS: { label: string; value: CreationMethod }[] = [
  { label: "灵感创作", value: "inspiration" },
  { label: "爆款复刻", value: "replica" },
  { label: "内容创作", value: "material" },
  { label: "独立创作", value: "independent" },
];
/** 任务刷新只读；不用于重启生成或资料读取。 */
export const CREATIVE_REFRESH_MS = 4000;
/** 目录数据库分页的单页上限。 */
export const CREATIVE_PAGE_SIZE = 20;
/** 创作入口一次铺开平台目录；平台数量远小于账号数量，不需要分页干扰选择。 */
export const CREATIVE_PLATFORM_PAGE_SIZE = 100;
/** 平台场景能力接口允许的最大页大小，避免首屏形式汇总漏掉后续场景。 */
export const CREATIVE_CAPABILITY_PAGE_SIZE = 50;
/** 创作入口文字资料上传上限，字节数；服务端仍会按真实字节和解析器复查。 */
export const CREATIVE_TEXT_FILE_BYTES = 1_000_000;
/** 单张参考图的上传上限，与服务端图片读取一致。 */
export const CREATIVE_IMAGE_REFERENCE_BYTES = 10_000_000;
/** 创作入口 PDF/Office 资料上传上限，字节数。 */
export const CREATIVE_DOCUMENT_FILE_BYTES = 50 * 1024 * 1024;
/** 创作入口音视频资料上传上限，字节数；本版仅作为来源读取，不作为输出成品。 */
export const CREATIVE_MEDIA_FILE_BYTES = 500 * 1024 * 1024;
/** 创作入口允许的结构化资料扩展名。 */
export const CREATIVE_DOCUMENT_EXTENSIONS = [
  ".pdf", ".docx", ".docm", ".xlsx", ".xlsm", ".pptx", ".pptm",
] as const;
/** 创作入口允许作为来源读取的音视频扩展名。 */
export const CREATIVE_MEDIA_EXTENSIONS = [
  ".mp3", ".wav", ".ogg", ".oga", ".aac", ".m4a", ".mp4", ".mov", ".webm", ".avi", ".mkv",
] as const;
/** 同一个 Brief 允许的来源数量，与后端 Form 一致。 */
export const CREATIVE_SOURCE_LIMIT = 20;
/** execution 当前确认状态，不能与历史下划线拼写混用。 */
export const CREATIVE_AWAITING_CONFIRMATION = "awaitingConfirmation";
/** 任务终态和用户文案。 */
export const CREATIVE_JOB_LABELS = {
  queued: "排队中",
  running: "进行中",
  completed: "已完成",
  failed: "失败",
  canceled: "已取消",
};
/** 来源读取范围，不等于完整全文、版权或事实保证。 */
export const CREATIVE_SCOPE_LABELS = {
  userText: "用户文字",
  documentText: "资料文字",
  extractedText: "提取正文",
  summary: "摘要",
  title: "仅标题",
  mediaReference: "仅媒体引用",
  unavailable: "无法读取",
};

/** 只有当前目录明确允许创作且本地存在对应工作区时，场景才可作为创作目标。 */
export function creativeSceneSelectable(
  scene: PublishSceneCapability,
  directory: PublishCapabilityDetail | null
): boolean {
  return Boolean(
    directory &&
    !directory.directoryBlockers.length &&
    !scene.disabled &&
    scene.canCreate &&
    contentWorkspaceRegistry.supports(scene.contentType, scene.presentationSubtype)
  );
}

/** 真实生产能力独立于平台连接及发布场景；常用形式只提供方向。 */
export function creativeContentTypes(directory: PublishCapabilityDetail | null): CreationContentType[] {
  if (!directory) return [];
  return [...new Set(
    directory.creationForms
      .filter((form) => form.productionImplemented && form.canCreate
        && contentWorkspaceRegistry.supports(form.contentType, null))
      .map((form) => form.contentType)
      .filter((value): value is CreationContentType => value === "article" || value === "image"),
  )];
}

/** 模型未就绪仍可整理创作条件；权限、未知缺口和未实现形式继续阻断。 */
export function creativePreparationContentTypes(directory: PublishCapabilityDetail | null): CreationContentType[] {
  const modelReasons = new Set(["modelConfigurationMissing", "modelPolicyDisabled", "modelEndpointUnavailable",
    "modelEndpointChanged", "modelProtocolUnsupported", "modelPriceUnavailable"]);
  return (directory?.creationForms ?? [])
    .filter((form) => form.productionImplemented && (form.canCreate
      || form.blockedReasons.length > 0 && form.blockedReasons.every((reason) => modelReasons.has(reason.code)))
      && contentWorkspaceRegistry.supports(form.contentType, null))
    .map((form) => form.contentType)
    .filter((value): value is CreationContentType => value === "article" || value === "image");
}

/** 克隆仅 JSON 业务值，避免直接修改后端快照或 Vue Proxy。 */
export function creativeClone<T>(value: T): T {
  return JSON.parse(JSON.stringify(value)) as T;
}

/** 无账号默认输入；不读取 shell 激活账号。 */
export function emptyCreativeInput(): CreativeBriefInput {
  return {
    entry: "creation",
    creationMode: "general",
    contentType: "article",
    creationMethod: "independent",
    presentationSubtype: null,
    accountId: null,
    sceneKey: null,
    intent: "",
    requirements: {},
    sources: [],
    factDecisions: [],
  };
}

/** 页面内短期状态；任何快照均不持久化到浏览器存储。 */
export const useCreativeWorkspaceStore = defineStore("content-creative-workspace", () => {
  const resetVersion = ref(0);
  const input = ref<CreativeBriefInput>(emptyCreativeInput());
  const brief = ref<CreativeBriefSnapshot | null>(null);
  const profile = ref<AccountProfileSnapshot | null>(null);
  const inputBaseline = ref(JSON.stringify(input.value));
  const head = ref<ContentRevisionWorkspace | null>(null);
  const document = ref<ContentDocument>(contentWorkspaceRegistry.createDocument("article"));
  const documentBaseline = ref(creativeDocumentKey(document.value));
  const sourceJob = ref<CreativeSourceResolution | null>(null);
  const sourceSnapshot = ref<CreativeSourceSnapshot | null>(null);
  const preparation = ref<CreativeBriefPreparation | null>(null);
  const inputVersion = ref<CreativeBriefVersion | null>(null);
  const generation = ref<CreativeGeneration | null>(null);
  const replicaAnalysis = ref<CreativeReplicaAnalysis | null>(null);
  const edit = ref<ContentEdit | null>(null);
  const imageEdit = ref<ImageEditPreparation | null>(null);
  const selectedRevision = ref<ContentRevision | null>(null);
  const revisions = ref<ContentRevisionPage>({ records: [], totalCount: 0 });
  const page = ref(1);
  const panel = ref<"conditions" | "document">("conditions");
  const conflict = ref(false);
  const generationIntent = ref(true);
  const retainedGenerationCommand = ref("");
  const workspaceSupported = computed(() => !head.value || Boolean(head.value.working
    ? contentWorkspaceRegistry.resolve(head.value.working.document)
    : contentWorkspaceRegistry.supports(head.value.contentType, head.value.presentationSubtype)));
  const inputDirty = computed(() => JSON.stringify(input.value) !== inputBaseline.value);
  const documentDirty = computed(() => creativeDocumentKey(document.value) !== documentBaseline.value);
  const dirty = computed(() => inputDirty.value || documentDirty.value);

  /** 用户编辑才使本轮准备失效；旧生成仍展示它自己的原冻结条件。 */
  function changeInput(changes: Partial<CreativeBriefInput>) {
    input.value = { ...input.value, ...changes };
    preparation.value = null;
    inputVersion.value = null;
  }

  /** 接受后端明确保存结果；读取时可保留用户尚未提交的条件。 */
  function acceptBrief(value: CreativeBriefSnapshot, preserveLocal = false) {
    brief.value = value;
    if (!preserveLocal) {
      if (
        inputVersion.value &&
        (JSON.stringify(inputVersion.value.preparation.input) !== JSON.stringify(value.preview.input) ||
          JSON.stringify(inputVersion.value.preparation.accountProfile) !==
            JSON.stringify(value.preview.accountProfile) ||
          (inputVersion.value.preparation.source?.snapshotId ?? null) !== value.sourceSnapshotId)
      )
        inputVersion.value = null;
      if (preparation.value && preparation.value.briefHeadVersion !== value.version) preparation.value = null;
      input.value = creativeClone(value.preview.input);
      inputBaseline.value = JSON.stringify(input.value);
      profile.value = value.preview.accountProfile;
    }
  }

  /** 更新真实作品头；刷新不能覆盖本地输入，也不能换新 CAS 自动保存。 */
  function acceptHead(value: ContentRevisionWorkspace, preserveLocal = false) {
    if (
      preserveLocal &&
      head.value &&
      (head.value.working?.contentBodyId !== value.working?.contentBodyId ||
        head.value.working?.bodyVersion !== value.working?.bodyVersion ||
        head.value.version !== value.version ||
        head.value.working?.bodyHash !== value.working?.bodyHash ||
        head.value.frozenBodyId !== value.frozenBodyId)
    ) {
      conflict.value = true;
      return;
    }
    head.value = value;
    if (!preserveLocal) {
      if (value.working) document.value = creativeClone(value.working.document);
      else if (contentWorkspaceRegistry.supports(value.contentType, value.presentationSubtype))
        document.value = contentWorkspaceRegistry.createDocument(value.contentType, value.presentationSubtype);
      documentBaseline.value = creativeDocumentKey(document.value);
      conflict.value = false;
    }
  }

  /** 只推进此次明确提交的保存基线，保留等待响应期间的新编辑，不将旧响应灌回编辑器。 */
  function acceptSavedDocument(value: ContentRevisionWorkspace, submitted: ContentDocument) {
    const unchangedSinceSubmission = creativeDocumentKey(document.value) === creativeDocumentKey(submitted);
    head.value = value;
    if (value.working) documentBaseline.value = creativeDocumentKey(value.working.document);
    if (unchangedSinceSubmission && value.working) document.value = creativeClone(value.working.document);
    conflict.value = false;
  }

  /** 租户、身份、权限或路由上下文变化时清空，不影响服务器任务。 */
  function reset() {
    resetVersion.value++;
    input.value = emptyCreativeInput();
    inputBaseline.value = JSON.stringify(input.value);
    document.value = contentWorkspaceRegistry.createDocument("article");
    documentBaseline.value = creativeDocumentKey(document.value);
    brief.value = null;
    profile.value = null;
    head.value = null;
    sourceJob.value = null;
    sourceSnapshot.value = null;
    preparation.value = null;
    inputVersion.value = null;
    generation.value = null;
    replicaAnalysis.value = null;
    edit.value = null;
    imageEdit.value = null;
    selectedRevision.value = null;
    revisions.value = { records: [], totalCount: 0 };
    page.value = 1;
    panel.value = "conditions";
    conflict.value = false;
    generationIntent.value = true;
    retainedGenerationCommand.value = "";
  }
  return {
    resetVersion,
    input,
    brief,
    profile,
    head,
    document,
    sourceJob,
    sourceSnapshot,
    preparation,
    inputVersion,
    generation,
    replicaAnalysis,
    edit,
    imageEdit,
    selectedRevision,
    revisions,
    page,
    panel,
    conflict,
    generationIntent,
    retainedGenerationCommand,
    workspaceSupported,
    inputDirty,
    documentDirty,
    dirty,
    acceptBrief,
    acceptHead,
    acceptSavedDocument,
    changeInput,
    reset,
  };
});
