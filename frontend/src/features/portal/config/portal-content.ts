import { buildPublicAssetUrl } from "@/shared/config";

export type PortalHeroCard = {
  title: string;
  summary: string;
  asset: string;
  assetMode?: "full-card";
  edgeTone?: "luminous";
  detailAsset: string;
  detailAssetMode?: "full-stage";
  sceneClass: string;
  sceneAccent?: "idea-wave" | "multimodal-wave" | "node-web";
  sceneStory: [string, string, string];
  detailTitle: string;
  detailText: string;
  detailLink: string;
  detailLinkLabel: string;
  preview: [PortalMetaBlock, PortalMetaBlock, PortalMetaBlock];
  detailChips: [PortalDetailChip, PortalDetailChip, PortalDetailChip, PortalDetailChip];
};

export type PortalAbilityCard = {
  title: string;
  summary: string;
  asset: string;
  textTone?: "light" | "dark";
  meta: [PortalMetaBlock, PortalMetaBlock, PortalMetaBlock];
  displayMeta: [string, string];
};

export type PortalMetaBlock = {
  label: string;
  value: string;
};

export type PortalDetailChip = {
  title: string;
  text: string;
};

export type PortalWorkbenchTab = {
  label: string;
  title: string;
  text: string;
  asset: string;
  results: [PortalMetaBlock, PortalMetaBlock, PortalMetaBlock];
};

export type PortalToolCard = {
  title: string;
  summary: string;
  asset?: string;
  tone?: string;
  size?: string;
  motif?: string;
};

export type PortalToolGroup = {
  category: string;
  layout: string;
  showSummary?: boolean;
  cards: PortalToolCard[];
};

export type PortalSecurityCard = {
  title: string;
  text: string;
  asset: string;
};

export type PortalPlan = {
  name: string;
  title: string;
  text: string;
  badge: string;
  price: string;
  priceNote: string;
  action: string;
  featured?: boolean;
  points: string[];
};

export type PortalFaq = {
  question: string;
  answer: string[];
};

export type PortalFooterGroup = {
  title: string;
  links: string[];
};

const portalAssetFolderRules = [
  { prefix: "hero-card-", folder: "hero/cards" },
  { prefix: "detail-", folder: "hero/details" },
  { prefix: "capability-", folder: "abilities" },
  { prefix: "audience-", folder: "audience" },
  { prefix: "security-", folder: "security" },
  { prefix: "tool-writing-", folder: "tools/writing" },
  { prefix: "tool-visual-", folder: "tools/visual" },
  { prefix: "tool-video-", folder: "tools/video" },
  { prefix: "tool-audio-", folder: "tools/audio" },
  { prefix: "tool-music-", folder: "tools/music" },
  { prefix: "tool-publish-", folder: "tools/publish" },
  { prefix: "tool-review-", folder: "tools/review" },
] as const;

const asset = (name: string) => {
  const folder = portalAssetFolderRules.find(({ prefix }) => name.startsWith(prefix))?.folder;
  return buildPublicAssetUrl(`assets/images/portal-assets/${folder ? `${folder}/` : ""}${name}.webp`);
};

export const portalNavItems = [
  { label: "平台能力", href: "#abilities" },
  { label: "适合谁", href: "#workbench" },
  { label: "工具库", href: "#tools" },
  { label: "安全", href: "#security" },
  { label: "计划", href: "#plan" },
];

export const portalHeroCards: PortalHeroCard[] = [
  {
    title: "一句话起步",
    summary: "不会写，也能开始",
    asset: asset("hero-card-idea"),
    edgeTone: "luminous",
    detailAsset: asset("detail-idea-stage"),
    detailAssetMode: "full-stage",
    sceneClass: "scene-idea",
    sceneAccent: "idea-wave",
    sceneStory: ["输入想法", "拆成方向", "生成发布包"],
    detailTitle: "从想法到第一组内容",
    detailText: "输入一句话，助手会理解你的方向、受众和平台，再生成选题、草稿、封面和发布包。",
    detailLink: "#abilities",
    detailLinkLabel: "进入创作入口",
    preview: [
      { label: "输入", value: "一句想法" },
      { label: "理解", value: "IP 方向" },
      { label: "得到", value: "草稿发布包" },
    ],
    detailChips: [
      { title: "用户输入", text: "想法、语音、素材、主题都可以先丢进来。" },
      { title: "助手理解", text: "自动梳理 IP 方向、内容形式和平台目标。" },
      { title: "生成结果", text: "选题、文章、封面草图和发布材料一起准备。" },
      { title: "下一步", text: "继续编辑、换风格、适配平台或打开发布包。" },
    ],
  },
  {
    title: "经验变栏目",
    summary: "把经历变成持续选题",
    asset: asset("hero-card-experience"),
    detailAsset: asset("detail-experience-stage"),
    detailAssetMode: "full-stage",
    sceneClass: "scene-experience",
    sceneAccent: "node-web",
    sceneStory: ["口述经历", "整理栏目", "持续选题"],
    detailTitle: "把经历变成栏目",
    detailText: "口述记录会被拆成经历标签、栏目树、案例拆解、口播提纲和内容日历。",
    detailLink: "#workbench",
    detailLinkLabel: "看看适合谁",
    preview: [
      { label: "输入", value: "口述经历" },
      { label: "拆解", value: "经历标签" },
      { label: "得到", value: "栏目日历" },
    ],
    detailChips: [
      { title: "输入", text: "真实经历、手艺、项目、观点和故事。" },
      { title: "结构", text: "沉淀成栏目、案例库和可复用表达方式。" },
      { title: "产出", text: "图文、文章、口播和短视频脚本。" },
      { title: "复用", text: "持续形成自己的内容资产。" },
    ],
  },
  {
    title: "多模态工坊",
    summary: "一个主题，多种内容",
    asset: asset("hero-card-multimodal"),
    detailAsset: asset("detail-multimodal-stage"),
    detailAssetMode: "full-stage",
    sceneClass: "scene-multimodal",
    sceneAccent: "multimodal-wave",
    sceneStory: ["一个主题", "图文视频", "音频音乐"],
    detailTitle: "一个主题，多种内容",
    detailText: "同一个主题可以同时变成文章、图文、封面、视频分镜、音频脚本和音乐方向。",
    detailLink: "#tools",
    detailLinkLabel: "打开工具库",
    preview: [
      { label: "输入", value: "同一主题" },
      { label: "拆成", value: "多种格式" },
      { label: "得到", value: "文图视音" },
    ],
    detailChips: [
      { title: "文章", text: "提纲、正文、标题和摘要。" },
      { title: "视觉", text: "封面、配图、海报和图文版式。" },
      { title: "视频", text: "分镜、字幕方向和口播脚本。" },
      { title: "音频音乐", text: "播客结构、音频脚本和 BGM 描述。" },
    ],
  },
  {
    title: "多平台发布",
    summary: "一次创作，多平台发布",
    asset: asset("hero-card-platforms"),
    edgeTone: "luminous",
    detailAsset: asset("detail-platform-stage"),
    detailAssetMode: "full-stage",
    sceneClass: "scene-platform",
    sceneAccent: "node-web",
    sceneStory: ["统一内容", "平台适配", "确认发布"],
    detailTitle: "一次创作，多处发布",
    detailText: "把中立内容改成不同平台版本，标题、标签、封面、口吻和确认状态都放进发布包。",
    detailLink: "#security",
    detailLinkLabel: "查看发布边界",
    preview: [
      { label: "输入", value: "一份内容" },
      { label: "适配", value: "平台口吻" },
      { label: "得到", value: "确认发布包" },
    ],
    detailChips: [
      { title: "平台版本", text: "长文、图文、短视频和视频频道版本。" },
      { title: "素材准备", text: "封面、标签、简介和注意事项。" },
      { title: "确认状态", text: "默认先生成发布包，授权后再发布。" },
      { title: "可追踪", text: "每次动作都有任务和审计记录。" },
    ],
  },
  {
    title: "越用越像你",
    summary: "作品和风格沉淀成资产",
    asset: asset("hero-card-memory"),
    detailAsset: asset("detail-memory-stage"),
    detailAssetMode: "full-stage",
    sceneClass: "scene-memory",
    sceneStory: ["作品素材", "风格记忆", "越用越像你"],
    detailTitle: "形成你的 IP 资产",
    detailText: "作品库、素材库、风格库、账号表现和复盘建议，会让下一次创作更接近你的表达。",
    detailLink: "#workbench",
    detailLinkLabel: "看看适合谁",
    preview: [
      { label: "输入", value: "历史作品" },
      { label: "沉淀", value: "风格资产" },
      { label: "得到", value: "新选题" },
    ],
    detailChips: [
      { title: "作品库", text: "草稿、版本、平台变体持续沉淀。" },
      { title: "素材库", text: "封面、配图、模板和风格资产。" },
      { title: "表现复盘", text: "把数据反哺选题和表达。" },
      { title: "下一轮", text: "继续生成更像你的内容方向。" },
    ],
  },
  {
    title: "热点变选题",
    summary: "不愁没选题",
    asset: asset("hero-card-hotspot"),
    detailAsset: asset("detail-hotspot-stage"),
    detailAssetMode: "full-stage",
    sceneClass: "scene-hotspot",
    sceneAccent: "node-web",
    sceneStory: ["热点信号", "匹配领域", "变成选题"],
    detailTitle: "把热点变成你的选题",
    detailText: "热点不是照搬，平台会按你的领域匹配可写角度、标题方向和内容形式。",
    detailLink: "#abilities",
    detailLinkLabel: "看热门能力",
    preview: [
      { label: "输入", value: "热点领域" },
      { label: "匹配", value: "个人方向" },
      { label: "得到", value: "选题计划" },
    ],
    detailChips: [
      { title: "热点来源", text: "趋势、灵感和外部来源聚合。" },
      { title: "领域匹配", text: "找到和你内容身份相关的角度。" },
      { title: "选题池", text: "可写方向进入持续选题。" },
      { title: "内容计划", text: "生成下一组图文、文章或视频脚本。" },
    ],
  },
  {
    title: "账号矩阵助手",
    summary: "多个平台，也能有条理",
    asset: asset("hero-card-matrix"),
    edgeTone: "luminous",
    detailAsset: asset("detail-matrix-stage"),
    detailAssetMode: "full-stage",
    sceneClass: "scene-matrix",
    sceneAccent: "node-web",
    sceneStory: ["账号分组", "发布节奏", "矩阵复盘"],
    detailTitle: "多账号也能有节奏",
    detailText: "账号分组、内容方向、发布节奏、风险提醒和矩阵复盘，会帮你把多个账号管理清楚。",
    detailLink: "#plan",
    detailLinkLabel: "查看计划",
    preview: [
      { label: "输入", value: "多个账号" },
      { label: "规划", value: "节奏分工" },
      { label: "得到", value: "矩阵复盘" },
    ],
    detailChips: [
      { title: "账号分组", text: "按平台、领域和矩阵目标组织。" },
      { title: "发布节奏", text: "不同账号有不同内容方向和节奏。" },
      { title: "风险提醒", text: "授权和发布状态可见。" },
      { title: "矩阵复盘", text: "看整体表现，再改下一轮策略。" },
    ],
  },
];

export const portalAbilityCards: PortalAbilityCard[] = [
  {
    title: "定 IP 方向",
    summary: "把经历整理成栏目和定位",
    asset: asset("capability-positioning-v5"),
    meta: [
      { label: "输入", value: "经历" },
      { label: "产出", value: "定位卡" },
      { label: "去向", value: "栏目" },
    ],
    displayMeta: ["定位卡", "栏目"],
  },
  {
    title: "找今天灵感",
    summary: "热点匹配你的内容方向",
    asset: asset("capability-hotspots-v4"),
    textTone: "dark",
    meta: [
      { label: "输入", value: "热点" },
      { label: "产出", value: "选题池" },
      { label: "去向", value: "创作" },
    ],
    displayMeta: ["热点", "选题池"],
  },
  {
    title: "写一篇文章",
    summary: "提纲、标题、正文一起生成",
    asset: asset("capability-article-v2"),
    meta: [
      { label: "输入", value: "主题" },
      { label: "产出", value: "提纲" },
      { label: "去向", value: "编辑器" },
    ],
    displayMeta: ["大纲", "编辑器"],
  },
  {
    title: "做一组图文",
    summary: "封面、配图、图集一起做",
    asset: asset("capability-graphic-v2"),
    textTone: "dark",
    meta: [
      { label: "输入", value: "主题" },
      { label: "产出", value: "图集" },
      { label: "去向", value: "画布" },
    ],
    displayMeta: ["封面", "图集"],
  },
  {
    title: "写视频脚本",
    summary: "分镜、口播、字幕一起准备",
    asset: asset("capability-video-v2"),
    meta: [
      { label: "输入", value: "观点" },
      { label: "产出", value: "分镜" },
      { label: "去向", value: "视频" },
    ],
    displayMeta: ["分镜", "口播"],
  },
  {
    title: "做音频音乐",
    summary: "脚本、音乐、音频封面一起做",
    asset: asset("capability-audio-music-v2"),
    meta: [
      { label: "输入", value: "故事" },
      { label: "产出", value: "音乐方向" },
      { label: "去向", value: "音频" },
    ],
    displayMeta: ["音频", "音乐"],
  },
  {
    title: "适配多平台",
    summary: "一份内容变多个平台版本",
    asset: asset("capability-tools-v2"),
    textTone: "dark",
    meta: [
      { label: "输入", value: "内容" },
      { label: "产出", value: "平台版" },
      { label: "去向", value: "发布包" },
    ],
    displayMeta: ["改写", "平台版"],
  },
  {
    title: "整理发布包",
    summary: "正文、封面、标签整理好",
    asset: asset("capability-publish-package-v2"),
    textTone: "dark",
    meta: [
      { label: "输入", value: "内容" },
      { label: "产出", value: "封面" },
      { label: "状态", value: "确认" },
    ],
    displayMeta: ["草稿", "确认"],
  },
  {
    title: "管账号矩阵",
    summary: "账号分工、栏目、节奏看清楚",
    asset: asset("capability-account-matrix-v2"),
    meta: [
      { label: "输入", value: "账号" },
      { label: "产出", value: "矩阵" },
      { label: "去向", value: "节奏" },
    ],
    displayMeta: ["账号", "节奏"],
  },
  {
    title: "看数据复盘",
    summary: "表现、问题、下一轮策略",
    asset: asset("capability-review-v2"),
    textTone: "dark",
    meta: [
      { label: "输入", value: "表现" },
      { label: "产出", value: "洞察" },
      { label: "去向", value: "复盘" },
    ],
    displayMeta: ["表现", "策略"],
  },
];

export const portalWorkbenchTabs: PortalWorkbenchTab[] = [
  {
    label: "普通个人",
    title: "有想法，\n不知道怎么发",
    text: "你不是没内容，是不知道日常经历该写成文章、图文还是短视频。Pip Studio 会先帮你找到表达形式和第一组主题。",
    asset: asset("audience-personal"),
    results: [
      { label: "卡住", value: "想记录生活，却不知道什么值得发" },
      { label: "平台帮你", value: "把经历拆成选题、标题、画面和脚本" },
      { label: "得到", value: "一组能马上编辑发布的内容草稿" },
    ],
  },
  {
    label: "年轻用户",
    title: "兴趣别只停在收藏夹",
    text: "作品、笔记、练习和脑洞很散，自己包装很费劲。Pip Studio 会帮你整理成作品集、栏目和可发布内容。",
    asset: asset("audience-student"),
    results: [
      { label: "卡住", value: "有兴趣和作品，但不懂怎么展示" },
      { label: "平台帮你", value: "整理亮点，补齐文案、图文和脚本" },
      { label: "得到", value: "可以持续更新的个人作品库" },
    ],
  },
  {
    label: "职业人群",
    title: "经验不该只留在工作里",
    text: "你有案例、方法和判断，但很难持续组织成内容。Pip Studio 会把专业积累拆成栏目、文章和口播稿。",
    asset: asset("audience-professional"),
    results: [
      { label: "卡住", value: "懂很多，却没时间写成体系" },
      { label: "平台帮你", value: "提炼案例、观点、方法论和标题" },
      { label: "得到", value: "专业影响力和可复用内容资产" },
    ],
  },
  {
    label: "长辈用户",
    title: "会讲故事，不必会工具",
    text: "故事、手艺、经验都很珍贵，卡住的是打字、排版和平台规则。Pip Studio 可以从口述开始整理内容。",
    asset: asset("audience-elder"),
    results: [
      { label: "卡住", value: "有故事和手艺，但不会操作复杂工具" },
      { label: "平台帮你", value: "把口述整理成故事稿、音频和图文" },
      { label: "得到", value: "被家人和更多人看见的经验记录" },
    ],
  },
  {
    label: "创作者",
    title: "别被账号矩阵拖住",
    text: "账号一多，选题、版本、发布时间和复盘都会打架。Pip Studio 帮你把矩阵节奏、发布包和复盘串起来。",
    asset: asset("audience-creator"),
    results: [
      { label: "卡住", value: "账号多、内容多，节奏容易乱" },
      { label: "平台帮你", value: "按账号定位生成差异化版本和计划" },
      { label: "得到", value: "更稳定的矩阵效率和复盘闭环" },
    ],
  },
  {
    label: "小团队",
    title: "让协作不靠群消息追",
    text: "素材、分工、授权、发布状态分散在各处，很容易漏。Pip Studio 用 Workspace 把协作、任务和审计放到一起。",
    asset: asset("audience-team"),
    results: [
      { label: "卡住", value: "素材散、权限乱、发布状态难追" },
      { label: "平台帮你", value: "统一素材库、分工、确认和发布任务" },
      { label: "得到", value: "团队能复用的运营流程和资产库" },
    ],
  },
];

export const portalToolGroups: PortalToolGroup[] = [
  {
    category: "写作",
    layout: "layout-0",
    showSummary: false,
    cards: [
      {
        title: "定位内容身份",
        summary: "找到领域、受众和栏目。",
        asset: asset("tool-writing-identity"),
        size: "big",
        tone: "tone-ink",
        motif: "motif-identity",
      },
      {
        title: "选题助手",
        summary: "从热点和经历里找主题。",
        asset: asset("tool-writing-topic"),
        tone: "tone-blue",
        motif: "motif-topic",
      },
      {
        title: "文章创作",
        summary: "公众号、知乎、专栏都能用。",
        asset: asset("tool-writing-article"),
        tone: "tone-violet",
        motif: "motif-article",
      },
      {
        title: "标题生成",
        summary: "一组内容多套标题方向。",
        asset: asset("tool-writing-title"),
        size: "tall",
        tone: "tone-blue",
        motif: "motif-title",
      },
      {
        title: "摘要改写",
        summary: "长内容变成短平台表达。",
        asset: asset("tool-writing-summary"),
        tone: "tone-line",
        motif: "motif-summary",
      },
      {
        title: "栏目规划",
        summary: "把经验整理成持续栏目。",
        asset: asset("tool-writing-column"),
        motif: "motif-column",
      },
      {
        title: "观点打磨",
        summary: "让表达更清楚、更像你。",
        asset: asset("tool-writing-polish"),
        size: "wide",
        tone: "tone-ink",
        motif: "motif-polish",
      },
      {
        title: "风格记忆",
        summary: "沉淀你的表达方式和常用素材。",
        asset: asset("tool-writing-style"),
        size: "tall",
        tone: "tone-violet",
        motif: "motif-style",
      },
      {
        title: "灵感收集",
        summary: "把碎片想法放进选题池。",
        asset: asset("tool-writing-inbox"),
        tone: "tone-blue",
        motif: "motif-inbox",
      },
      {
        title: "金句提炼",
        summary: "从内容里提炼可传播表达。",
        asset: asset("tool-writing-quote"),
        tone: "tone-violet",
        motif: "motif-quote",
      },
      {
        title: "结构重写",
        summary: "把凌乱想法整理成清晰结构。",
        asset: asset("tool-writing-structure"),
        tone: "tone-line",
        motif: "motif-structure",
      },
      {
        title: "平台口吻",
        summary: "同一主题适配不同平台语气。",
        asset: asset("tool-writing-voice"),
        tone: "tone-blue",
        motif: "motif-voice",
      },
    ],
  },
  {
    category: "视觉",
    layout: "layout-1",
    showSummary: false,
    cards: [
      {
        title: "封面生成",
        summary: "封面、海报、配图和图文视觉。",
        asset: asset("tool-visual-cover"),
        size: "big",
        tone: "tone-ink",
      },
      {
        title: "配图生成",
        summary: "给文章和笔记补齐画面。",
        asset: asset("tool-visual-illustration"),
        tone: "tone-violet",
      },
      {
        title: "海报版式",
        summary: "把主题变成一张可发布图。",
        asset: asset("tool-visual-poster"),
        tone: "tone-blue",
      },
      {
        title: "贴图素材",
        summary: "生成内容里的小视觉元素。",
        asset: asset("tool-visual-sticker"),
        size: "tall",
        tone: "tone-violet",
      },
      {
        title: "图文排版",
        summary: "小红书、朋友圈、图集都能用。",
        asset: asset("tool-visual-layout"),
        tone: "tone-line",
      },
      { title: "风格参考", summary: "沉淀你的视觉语言。", asset: asset("tool-visual-style") },
      {
        title: "素材库",
        summary: "图片、模板、风格统一管理。",
        asset: asset("tool-visual-library"),
        size: "wide",
        tone: "tone-ink",
      },
      {
        title: "尺寸适配",
        summary: "一套视觉适配多个平台尺寸。",
        asset: asset("tool-visual-resize"),
        size: "tall",
        tone: "tone-blue",
      },
      {
        title: "背景生成",
        summary: "给内容补一张高级背景图。",
        asset: asset("tool-visual-background"),
        tone: "tone-violet",
      },
      {
        title: "图集脚本",
        summary: "把主题拆成一组图文页。",
        asset: asset("tool-visual-gallery-script"),
        tone: "tone-blue",
      },
      {
        title: "色彩方案",
        summary: "按 IP 风格生成配色建议。",
        asset: asset("tool-visual-palette"),
        tone: "tone-line",
      },
      {
        title: "视觉提示词",
        summary: "给 GPT Image2 准备画面描述。",
        asset: asset("tool-visual-prompt"),
        tone: "tone-violet",
      },
    ],
  },
  {
    category: "视频",
    layout: "layout-2",
    showSummary: false,
    cards: [
      {
        title: "视频脚本",
        summary: "短视频脚本和字幕方向。",
        asset: asset("tool-video-script"),
        size: "big",
        tone: "tone-ink",
      },
      {
        title: "分镜规划",
        summary: "把内容拆成镜头和节奏。",
        asset: asset("tool-video-storyboard"),
        tone: "tone-blue",
      },
      { title: "口播提纲", summary: "把想法变成能说出口的稿。", asset: asset("tool-video-talk-outline") },
      {
        title: "视频包装",
        summary: "标题、封面、简介一起准备。",
        asset: asset("tool-video-package"),
        size: "tall",
        tone: "tone-violet",
      },
      {
        title: "字幕标题",
        summary: "生成字幕层级和重点句。",
        asset: asset("tool-video-subtitle-title"),
        tone: "tone-line",
      },
      { title: "发布简介", summary: "适配不同视频平台。", asset: asset("tool-video-publish-intro"), tone: "tone-blue" },
      {
        title: "系列计划",
        summary: "把单条视频变成连续栏目。",
        asset: asset("tool-video-series-plan"),
        size: "wide",
        tone: "tone-ink",
      },
      {
        title: "视频封面",
        summary: "封面标题和画面重点一起准备。",
        asset: asset("tool-video-cover"),
        size: "tall",
        tone: "tone-blue",
      },
      { title: "镜头节奏", summary: "把脚本变成可拍摄节奏。", asset: asset("tool-video-rhythm"), tone: "tone-violet" },
      { title: "开场钩子", summary: "前 3 秒先抓住注意力。", asset: asset("tool-video-hook"), tone: "tone-blue" },
      {
        title: "字幕拆分",
        summary: "把长句拆成屏幕字幕节奏。",
        asset: asset("tool-video-caption-split"),
        tone: "tone-line",
      },
      {
        title: "剪辑提示",
        summary: "生成镜头、转场和节奏建议。",
        asset: asset("tool-video-edit-notes"),
        tone: "tone-violet",
      },
    ],
  },
  {
    category: "音频",
    layout: "layout-3",
    showSummary: false,
    cards: [
      {
        title: "口述成稿",
        summary: "把语音整理成可发布文本。",
        asset: asset("tool-audio-dictation"),
        size: "big",
        tone: "tone-ink",
      },
      {
        title: "播客脚本",
        summary: "生成开场、段落和收尾。",
        asset: asset("tool-audio-podcast-script"),
        tone: "tone-blue",
      },
      { title: "音频标题", summary: "给音频内容准备标题方向。", asset: asset("tool-audio-title"), tone: "tone-violet" },
      {
        title: "声音栏目",
        summary: "把观点变成固定音频栏目。",
        asset: asset("tool-audio-column"),
        size: "tall",
        tone: "tone-blue",
      },
      { title: "逐字稿整理", summary: "提取重点句和结构。", asset: asset("tool-audio-transcript"), tone: "tone-line" },
      { title: "音频简介", summary: "生成平台简介和标签。", asset: asset("tool-audio-intro") },
      {
        title: "内容拆条",
        summary: "长音频拆成短内容。",
        asset: asset("tool-audio-clips"),
        size: "wide",
        tone: "tone-ink",
      },
      {
        title: "听感优化",
        summary: "调整节奏、语气和表达密度。",
        asset: asset("tool-audio-listening"),
        size: "tall",
        tone: "tone-violet",
      },
      {
        title: "声纹风格",
        summary: "沉淀适合你的口述语气。",
        asset: asset("tool-audio-voice-style"),
        tone: "tone-blue",
      },
      { title: "口播润色", summary: "让稿子更像自然表达。", asset: asset("tool-audio-polish"), tone: "tone-violet" },
      { title: "章节拆分", summary: "把长音频拆成清晰段落。", asset: asset("tool-audio-chapters"), tone: "tone-line" },
      {
        title: "音频封面文案",
        summary: "生成封面标题和简介。",
        asset: asset("tool-audio-cover-copy"),
        tone: "tone-blue",
      },
    ],
  },
  {
    category: "音乐",
    layout: "layout-4",
    showSummary: false,
    cards: [
      {
        title: "音乐方向",
        summary: "BGM、歌词、短视频音乐方向。",
        asset: asset("tool-music-direction"),
        size: "big",
        tone: "tone-ink",
      },
      {
        title: "歌词草稿",
        summary: "按主题生成歌词初稿。",
        asset: asset("tool-music-lyrics-draft"),
        tone: "tone-violet",
      },
      {
        title: "风格描述",
        summary: "把情绪变成音乐提示词。",
        asset: asset("tool-music-style-desc"),
        tone: "tone-blue",
      },
      {
        title: "短视频配乐",
        summary: "匹配内容节奏和氛围。",
        asset: asset("tool-music-short-video-score"),
        size: "tall",
        tone: "tone-violet",
      },
      { title: "片头音效", summary: "生成开场声音方向。", asset: asset("tool-music-intro-sfx"), tone: "tone-line" },
      { title: "音乐封面", summary: "给音频作品准备视觉方向。", asset: asset("tool-music-cover") },
      {
        title: "系列声音",
        summary: "为栏目沉淀统一听觉风格。",
        asset: asset("tool-music-series-sound"),
        size: "wide",
        tone: "tone-ink",
      },
      {
        title: "发布说明",
        summary: "整理音乐用途和授权提示。",
        asset: asset("tool-music-publish-note"),
        size: "tall",
        tone: "tone-blue",
      },
      {
        title: "情绪标签",
        summary: "把画面情绪转成音乐词。",
        asset: asset("tool-music-mood-tags"),
        tone: "tone-violet",
      },
      {
        title: "歌词润色",
        summary: "调整押韵、节奏和表达。",
        asset: asset("tool-music-lyrics-polish"),
        tone: "tone-blue",
      },
      {
        title: "节奏提示",
        summary: "生成速度、段落和氛围建议。",
        asset: asset("tool-music-rhythm-cue"),
        tone: "tone-line",
      },
      {
        title: "音乐素材管理",
        summary: "整理 BGM、歌词和版本。",
        asset: asset("tool-music-material-library"),
        tone: "tone-violet",
      },
    ],
  },
  {
    category: "发布",
    layout: "layout-5",
    showSummary: false,
    cards: [
      {
        title: "发布包",
        summary: "正文、封面、标签和注意事项。",
        asset: asset("tool-publish-package"),
        size: "big",
        tone: "tone-ink",
      },
      {
        title: "平台适配",
        summary: "同一内容生成不同平台版本。",
        asset: asset("tool-publish-platform-adapt"),
        tone: "tone-blue",
      },
      { title: "标签建议", summary: "生成话题、标签和摘要。", asset: asset("tool-publish-tags"), tone: "tone-violet" },
      {
        title: "确认清单",
        summary: "发布前检查封面、正文和风险。",
        asset: asset("tool-publish-checklist"),
        size: "tall",
        tone: "tone-blue",
      },
      {
        title: "草稿整理",
        summary: "把素材整理成可确认草稿。",
        asset: asset("tool-publish-draft-organize"),
        tone: "tone-line",
      },
      { title: "发布时间", summary: "建议发布节奏和时间窗口。", asset: asset("tool-publish-time") },
      {
        title: "多账号版本",
        summary: "按账号方向生成差异化版本。",
        asset: asset("tool-publish-account-version"),
        size: "wide",
        tone: "tone-ink",
      },
      {
        title: "风险提示",
        summary: "提醒授权、敏感词和平台规则。",
        asset: asset("tool-publish-risk"),
        size: "tall",
        tone: "tone-violet",
      },
      {
        title: "发布回执",
        summary: "记录草稿、失败和下一步。",
        asset: asset("tool-publish-receipt"),
        tone: "tone-blue",
      },
      {
        title: "平台检查",
        summary: "发布前核对尺寸、标题和标签。",
        asset: asset("tool-publish-platform-check"),
        tone: "tone-violet",
      },
      {
        title: "授权提醒",
        summary: "确认账号权限和自动发布边界。",
        asset: asset("tool-publish-auth-reminder"),
        tone: "tone-line",
      },
      {
        title: "发布任务",
        summary: "把确认动作变成可追踪任务。",
        asset: asset("tool-publish-task"),
        tone: "tone-blue",
      },
    ],
  },
  {
    category: "复盘",
    layout: "layout-6",
    showSummary: false,
    cards: [
      {
        title: "内容复盘",
        summary: "看表现，改下一轮策略。",
        asset: asset("tool-review-content"),
        size: "big",
        tone: "tone-ink",
      },
      {
        title: "爆点提取",
        summary: "找到被用户记住的表达。",
        asset: asset("tool-review-hit-extract"),
        tone: "tone-violet",
      },
      {
        title: "账号诊断",
        summary: "观察定位、频率和内容结构。",
        asset: asset("tool-review-account-diagnosis"),
        tone: "tone-blue",
      },
      {
        title: "选题回收",
        summary: "把好内容变成新选题。",
        asset: asset("tool-review-topic-recycle"),
        size: "tall",
        tone: "tone-violet",
      },
      {
        title: "平台对比",
        summary: "看不同平台的反馈差异。",
        asset: asset("tool-review-platform-compare"),
        tone: "tone-line",
      },
      { title: "素材沉淀", summary: "把有效素材放回资产库。", asset: asset("tool-review-material-deposit") },
      {
        title: "下一轮计划",
        summary: "生成下一组内容节奏。",
        asset: asset("tool-review-next-plan"),
        size: "wide",
        tone: "tone-ink",
      },
      {
        title: "长期记忆",
        summary: "让助手越来越懂你的 IP。",
        asset: asset("tool-review-long-memory"),
        size: "tall",
        tone: "tone-blue",
      },
      {
        title: "栏目优化",
        summary: "让持续输出更有方向。",
        asset: asset("tool-review-column-optimize"),
        tone: "tone-violet",
      },
      {
        title: "数据看板",
        summary: "集中查看作品和账号表现。",
        asset: asset("tool-review-dashboard"),
        tone: "tone-blue",
      },
      {
        title: "内容归档",
        summary: "把有效素材沉淀回资产库。",
        asset: asset("tool-review-archive"),
        tone: "tone-line",
      },
      { title: "复盘报告", summary: "生成下一轮策略摘要。", asset: asset("tool-review-report"), tone: "tone-violet" },
    ],
  },
];

export const portalSecurityCards: PortalSecurityCard[] = [
  { title: "授权后才发布", text: "未授权账号只生成发布包，不会自动变成发布任务。", asset: asset("security-auth") },
  { title: "数据边界清楚", text: "账号、素材、作品和任务按 Workspace 隔离管理。", asset: asset("security-workspace") },
  {
    title: "关键动作先确认",
    text: "删除、支付、授权变更和自动发布，都会先让你批准。",
    asset: asset("security-confirm"),
  },
  {
    title: "平台规则优先",
    text: "平台能力、标题标签、尺寸和风险状态会先检查。",
    asset: asset("security-risk"),
  },
  { title: "模型数据可控", text: "敏感内容和模型使用遵循隐私设置，边界可配置。", asset: asset("security-model") },
  {
    title: "全链路可审计",
    text: "操作、任务、发布和用量都有记录，异常能回看。",
    asset: asset("security-audit"),
  },
];

export const portalPlans: PortalPlan[] = [
  {
    name: "内测体验",
    title: "先把方向跑起来",
    text: "适合先体验核心流程的个人创作者。",
    badge: "当前开放",
    price: "内测中",
    priceNote: "正式价格待公布",
    action: "申请内测",
    featured: true,
    points: ["基础创作体验", "少量发布包", "内测反馈优先处理"],
  },
  {
    name: "创作者版",
    title: "让创作持续起来",
    text: "适合后续有稳定发布节奏的人。",
    badge: "规划中",
    price: "待公布",
    priceNote: "功能稳定后开放",
    action: "开放后通知",
    points: ["更多创作额度", "多平台适配", "作品和数据复盘"],
  },
  {
    name: "工作室版",
    title: "把账号矩阵管起来",
    text: "适合小团队和多账号运营场景。",
    badge: "联系开通",
    price: "定制",
    priceNote: "按团队和账号规模评估",
    action: "联系了解",
    points: ["Workspace 协作", "账号矩阵", "批量计划"],
  },
];

export const portalFaqs: PortalFaq[] = [
  {
    question: "Pip Studio 是什么？",
    answer: [
      "Pip Studio 是面向个人创作者和小团队的 AI 内容创作与个人 IP 运营工作室。它不是单一写作工具，而是把选题、创作、素材、发布包和复盘放在同一个 Workspace 里管理。",
      "你可以从一句想法开始，逐步形成文章、图文、视频脚本、音频内容或多平台发布材料。",
    ],
  },
  {
    question: "现在可以怎么开始？",
    answer: [
      "当前产品处于内测阶段，先开放用户名密码注册和基础创作入口。你不需要先配置复杂的平台账号，可以先用一个想法测试内容生成和发布包整理。",
      "后续涉及自动发布、账号授权和团队协作的能力，会在功能稳定后逐步开放。",
    ],
  },
  {
    question: "我不会写内容可以用吗？",
    answer: [
      "可以。你只需要描述经历、观点、产品、领域或想做的平台，系统会帮你整理定位、提炼选题、生成提纲和正文草稿。",
      "生成结果仍然可以继续修改，适合先把空白页变成可编辑的第一版。",
    ],
  },
  {
    question: "能创作哪些内容形式？",
    answer: [
      "目前门户展示的是完整能力方向，包括文章、图文、封面思路、视频脚本、音频脚本、音乐方向、多平台改写和发布包。",
      "不同工具会围绕同一个想法拆出不同产物，减少你在多个工具之间反复复制粘贴。",
    ],
  },
  {
    question: "可以发到哪些平台？",
    answer: [
      "长期目标覆盖公众号、小红书、视频号、抖音、B 站、知乎等内容平台。早期会优先把内容整理成发布包，包括标题、正文、封面、标签和平台适配版本。",
      "自动发布会按平台能力、账号授权和风险规则逐步接入，不会默认替你直接发出去。",
    ],
  },
  {
    question: "授权和发布怎么保证可控？",
    answer: [
      "未授权账号只生成发布材料，不会进入自动发布流程。涉及授权变更、删除、支付或高风险发布动作时，需要用户确认。",
      "发布任务会保留操作记录和状态结果，方便你回看谁触发了什么、内容到了哪一步。",
    ],
  },
  {
    question: "我的账号和内容安全吗？",
    answer: [
      "账号、作品、素材、任务和复盘数据按 Workspace 管理，后续团队协作也会围绕 Workspace 做权限边界。",
      "模型调用、素材使用和发布行为会尽量保持可追踪，敏感配置不会作为普通页面状态长期暴露。",
    ],
  },
  {
    question: "现在价格是多少？",
    answer: [
      "当前处于内测期，正式套餐还没有公布。页面上的订阅方案只用于说明后续升级方向，包括个人创作、稳定发布节奏和工作室协作。",
      "等核心流程稳定后，会按创作额度、账号数量、团队协作和自动化能力区分套餐。",
    ],
  },
];

export const portalFooterGroups: PortalFooterGroup[] = [
  { title: "产品", links: ["平台能力", "适合谁", "工具库"] },
  { title: "创作", links: ["文章", "图片", "视频", "音乐内容"] },
  { title: "平台", links: ["公众号", "小红书", "视频号", "B 站"] },
  { title: "安全", links: ["授权", "确认", "Workspace", "审计"] },
  { title: "公司", links: ["关于", "帮助", "隐私", "条款"] },
];
