import { existsSync } from "node:fs";
import { mkdir, mkdtemp, rm, writeFile } from "node:fs/promises";
import { execFile } from "node:child_process";
import { tmpdir } from "node:os";
import { dirname, resolve } from "node:path";
import { promisify } from "node:util";
import { fileURLToPath } from "node:url";

const currentDir = dirname(fileURLToPath(import.meta.url));
const frontendRoot = resolve(currentDir, "..");
const outputDir = resolve(frontendRoot, "public/portal-assets");
const execFileAsync = promisify(execFile);

const apiBaseUrl = process.env.PORTAL_IMAGE_BASE_URL || "http://107.174.85.212:3000/v1";
const apiKey = process.env.PORTAL_IMAGE_API_KEY;
const model = process.env.PORTAL_IMAGE_MODEL || "gpt-image-2";
const concurrency = Number.parseInt(process.env.PORTAL_IMAGE_CONCURRENCY || "2", 10);
const force = process.env.PORTAL_IMAGE_FORCE === "1";
const dryRun = process.env.PORTAL_IMAGE_DRY_RUN === "1";
const assetFilter = process.env.PORTAL_IMAGE_ASSET_FILTER || "";
const assetLimit = Number.parseInt(process.env.PORTAL_IMAGE_ASSET_LIMIT || "0", 10);
const debugResponseShape = process.env.PORTAL_IMAGE_DEBUG_RESPONSE === "1";
const heroSize = process.env.PORTAL_HERO_IMAGE_SIZE || "1800x1200";
const detailSize = process.env.PORTAL_DETAIL_IMAGE_SIZE || "2400x1500";
const audienceSize = process.env.PORTAL_AUDIENCE_IMAGE_SIZE || "1800x1200";
const securityLargeSize = process.env.PORTAL_SECURITY_LARGE_IMAGE_SIZE || "1600x1000";
const securitySmallSize = process.env.PORTAL_SECURITY_SMALL_IMAGE_SIZE || "1200x800";
const requestSizeOverride = process.env.PORTAL_IMAGE_REQUEST_SIZE || "";

const portalAssetFolderRules = [
  { prefix: "hero-card-", folder: "hero/cards" },
  { prefix: "detail-", folder: "hero/details" },
  { prefix: "capability-", folder: "abilities" },
  { prefix: "audience-", folder: "audience" },
  { prefix: "security-", folder: "security" },
  { prefix: "cta-", folder: "cta" },
  { prefix: "tool-writing-", folder: "tools/writing" },
  { prefix: "tool-visual-", folder: "tools/visual" },
  { prefix: "tool-video-", folder: "tools/video" },
  { prefix: "tool-audio-", folder: "tools/audio" },
  { prefix: "tool-music-", folder: "tools/music" },
  { prefix: "tool-publish-", folder: "tools/publish" },
  { prefix: "tool-review-", folder: "tools/review" },
];

function assetOutputFile(file) {
  if (file.includes("/")) {
    return file;
  }
  const rule = portalAssetFolderRules.find(({ prefix }) => file.startsWith(prefix));
  return rule ? `${rule.folder}/${file}` : file;
}

const baseNegativePrompt =
  "不要真实 Logo，不要真实品牌，不要人物脸，不要机器人，不要花、花瓶、植物、花朵图案、生活方式静物、杯子、茶具、书本、手账、便签墙，不要可读文字，不要数字段落，不要平台图标，不要黑暗阴沉，不要抽象光圈虫洞，不要复杂后台截图，不要廉价渐变背景，不要把渐变当主底色，不要厚重玩具 3D，不要大块玻璃堆叠，不要灰蒙蒙，不要低幼卡通";

const noReadableTextPrompt = "不要生成可读中文，不要生成可读英文，不要生成段落文字，文字只用不可读短线或抽象符号表示";

const heroNoTextPrompt =
  "首屏图片只做背景功能图，前端代码会叠加真实标题、短句和步骤标签；图片里不要生成任何可读中文、英文、数字、标题、段落、按钮文字、胶囊文字、步骤标签、平台名或伪品牌";

const darkStyle =
  "高级深色产品舞台图，背景使用纯黑或极深紫黑的干净单色承托，不把渐变作为主背景，不能生成灰黑、蓝灰或发雾暗色；主体必须是明亮、多彩、简洁的内容创作资产，冷白材质和少量紫蓝科技点缀，高级消费电子官网质感，不阴暗，不复杂，3D 只保留适度体积感";

const contentStyle =
  "为 Pip Studio 门户生成一张高级、简洁、颜色鲜艳的原创功能插图。背景优先使用干净单色或近单色底，不要用渐变撑质感；3D 感要克制，只保留适度体积、清晰边缘、柔和投影和少量亚克力/陶瓷质感，不能像厚重玩具模型。使用清晰的 AI 紫和科技蓝作为品牌主色，搭配饱和珊瑚橙、玫粉、青蓝、青柠和少量亮色点缀，形成有活力但不廉价的内容资产色块。画面要能解释功能：用户输入、结构化整理、内容拆解、产物生成、发布准备。整体年轻、有活力、有信任感，不要复杂堆料，不要大脑、脑形、神经网络、器官、头部符号";

const heroCardStyle =
  "为 Pip Studio 生成一张首屏横向轮播卡片的无文字背景功能图，尺寸 1800x1200，比例 3:2。原创高级卡通产品插图质感，背景优先使用干净单色或近单色底，不要用大面积渐变当底色。前端叠字安全区可以使用纯黑、深紫或深石墨单色承托，但整张图不能都是黑底；主体区域必须鲜艳、清楚、有成品感。7 张图要形成一组多彩但统一的产品媒体，包含冰蓝、浅紫、珊瑚橙、玫粉、青柠、科技蓝、象牙白等不同底色节奏。3D 感要克制，只保留适度体积、清晰边缘和柔和投影，不要厚重玩具感或大块玻璃堆叠。画面必须解释功能，不能只是抽象背景";

const heroDiversityPrompt =
  "这一张必须和其他首屏卡明显不同，按指定色彩方向设计主体区域；不要生成 7 张都相似的黑色科技底，不要同一构图换内容。文字安全区保持暗色可读，主体工作台可以更亮、更彩色，但底色要干净，不靠渐变和发光撑质感，不能像轻薄白卡、淡彩玻璃或低成本模板";

const lightStyle =
  "高级冷白色原创功能插图，年轻化内容创作工作台，干净单色背景，适度立体的亚克力和纸张面板，紫蓝品牌点缀，饱和珊瑚橙、玫粉、青蓝、青柠作为内容块，少量亮色标签点缀，干净但有存在感，清楚讲明功能";

const cartoonStyle =
  "高级编辑感卡通功能插图，不低幼，干净单色底，适度立体的纸张、亚克力和少量玻璃细节，明亮多彩但投影克制的内容物件，紫蓝品牌点缀，饱和珊瑚橙、亮黄、青蓝、青柠高光，清楚表达输入到输出的故事，文字只用不可读短线表示";

const iconStyle =
  "高级彩色图形主导的产品卡片，使用有含义的大图形和少量内容小卡辅助表达，冷白或深色承托背景，紫蓝、饱和珊瑚橙、亮黄、青蓝、青柠点缀，边缘清晰且投影克制，像高端应用商店编辑推荐图，不出现可读文字";

const detailStageStyle =
  "生成一张 Pip Studio 首页首屏下滑后的详情舞台大图，最终画布尺寸 2400x1500，比例 8:5。画面是完整的大媒体产品场景，不是首屏横卡，不要标题海报，不要卡片里再套外层卡片，不要真实后台截图。整体延续首屏的鲜艳清爽质感：背景优先使用干净单色或近单色底，不要把渐变当主背景，也不能整张全黑。主体明亮、多彩、清楚，有适度立体的亚克力、纸张、陶瓷边缘、精确对齐和柔和投影，不能过重 3D 或厚玻璃堆叠。品牌色使用 AI 紫和科技蓝，功能模块点缀饱和珊瑚橙、玫粉、青蓝、青柠和少量亮色标签。画面必须解释功能流程，不做抽象 AI 壁纸";

const overlaySafe =
  "图片会用于门户卡片或大媒体舞台，主体不要贴边，中心 70% 保持完整，前景和背景层次清楚；前端会叠加真实文字标签，图片里不要生成可读文字；必须是有功能含义的画面，不是纯氛围图";

const heroSafe =
  "左上 0% 到 42% 宽、0% 到 24% 高留给前端标题，只保留纯黑、深紫或深石墨单色背景和极弱纹理，不放主体图形；右上 58% 到 100% 宽、0% 到 28% 高留给前端短句胶囊，必须完全干净，只允许纯黑、深紫或深石墨单色承托，不能有卡片、图标、线条、圆点、发光、连接线、高光或渐变穿过；底部 4% 到 66% 宽、80% 到 96% 高留给前端三步标签，保持干净深色承托。主体功能画面放在横向 16% 到 84%、纵向 28% 到 78% 的安全区，包含 4 到 6 个可辨识功能元素，缩小后仍能看懂";

const assets = [
  {
    file: "hero-card-idea.png",
    size: heroSize,
    style: "hero",
    title: "一句话起步",
    capsule: "不会写，也能开始",
    steps: ["输入想法", "拆出方向", "生成发布包"],
    palette:
      "色彩方向：主体区域使用干净冰蓝单色底、冷白面板和少量深色承托；输入框和内容方向卡用 AI 紫、科技蓝和青柠色块点缀。左上、右上和底部文字安全区仍保持深色承托，不要轻薄浅蓝模板感",
    prompt:
      "主体画面表达：用户只说一句话，平台把它整理成第一组内容。中间是一个明亮输入框和语音波形，连接到三张内容方向卡，再连接到文章草稿、封面草图和发布清单。画面要简单、清楚、有成品感，不要只画灯泡，不要空洞抽象",
  },
  {
    file: "hero-card-experience.png",
    size: heroSize,
    style: "hero",
    title: "经验变栏目",
    capsule: "把经历变成持续选题",
    steps: ["口述经历", "整理栏目", "形成日历"],
    palette:
      "色彩方向：主体区域使用象牙白、浅紫、冰蓝和珊瑚玫粉的干净亮底，不要大面积黑底。黄色只允许作为少量小标签点缀，不能做主色，不能脏黄。栏目树和故事稿卡要有温度但边缘清晰，整体轻 3D、克制投影。文字安全区用深紫蓝单色承托即可，不要整张黑",
    prompt:
      "主体画面表达：真实经历被整理成可以持续更新的内容栏目。左侧是口述记录卡、经历便签和标签组，中间是三列栏目树，右侧是故事稿、口播提纲和内容日历。整体温暖但高级，不出现人物脸，不要低幼插画",
  },
  {
    file: "hero-card-multimodal.png",
    size: heroSize,
    style: "hero",
    title: "多模态工坊",
    capsule: "一个主题，多种内容",
    steps: ["主题输入", "多格式生成", "素材入库"],
    palette:
      "色彩方向：底色改成干净的浅冰蓝单色或浅紫单色，不要渐变底，不要黑色主底。主体内容用 AI 紫、科技蓝、珊瑚橙、青柠、亮 cyan 分区，每个多模态产物明显不同色；投影柔和，3D 只要适度体积感，不要厚玻璃堆叠，不要玩具感",
    prompt:
      "主体画面表达：同一个主题同时生成文章、图像、视频、音频和音乐方向。中心是一张简洁主题卡，周围是文章页、图文画布、视频分镜、音频波形、音乐情绪板和素材托盘。每种产物形态清楚可辨，布局克制、留白明确，像清爽高级的创作桌面，不要复杂后台，不要科幻装置，不要生成风景大图作为主体",
  },
  {
    file: "hero-card-platforms.png",
    size: heroSize,
    style: "hero",
    title: "多平台发布包",
    capsule: "一次创作，适配多个平台",
    steps: ["统一内容", "平台适配", "确认发布"],
    palette:
      "色彩方向：这一张可以保留深色发布舞台，使用纯黑和深石墨单色承托；发布包、封面、标签和确认状态必须明亮多彩、边缘干净、轻 3D；不要整张都黑，不要和账号矩阵卡相似",
    prompt:
      "主体画面表达：一份中立内容被整理成多个平台可用的发布材料包。背景可以更深，但主体仍然明亮多彩。左下是文件托盘和内容输入资产包，画面中心偏下是多层适配工作台，包含文章页、封面卡、视频脚本卡、音频波形卡、标签组和确认清单，右下是整理好的发布包盒子和无文字确认状态图标。不要真实平台 Logo，用抽象圆角符号表示不同平台类型。所有连接线从中部和下部走线，不得进入右上 28% 高的短句安全区，必须让人看懂发布包在准备什么",
  },
  {
    file: "hero-card-memory.png",
    size: heroSize,
    style: "hero",
    title: "越用越像你",
    capsule: "作品和风格沉淀成资产",
    steps: ["作品沉淀", "风格记忆", "下一轮建议"],
    palette:
      "色彩方向：底色回到明亮浅紫、淡薰衣草紫和冷白，不要暗色、黑色主底或深色科技舞台；主体使用冷白厚玻璃、AI 紫、科技蓝、亮青、珊瑚橙、玫红和少量青柠，清爽但有厚度，不要低饱和灰紫薄片",
    prompt:
      "主体画面表达：Pip Studio 会把用户的历史作品、素材、表达风格和内容表现沉淀成个人 IP 资产，让下一次创作更像用户本人。左侧是作品资产库，包含文章页缩略卡、图文封面缩略图、短视频分镜卡、音频波形和素材文件夹；中央是个人风格记忆面板，包含色彩偏好、语气偏好、栏目结构、常用表达和视觉风格样本，用色板、滑杆、标签块和卡片层级表达；右侧是复盘和下一轮建议，包含表现曲线、内容方向小卡、下一组选题卡和内容日历小块；底部是一条轻量资产沉淀轨道，作品、素材、风格、表现、建议依次变成整齐模块。右上角和上方中间保留干净空间给前端叠加标题。不要可读文字、不要真实 Logo、不要人物脸、不要机器人、不要大脑、不要神经网络、不要 DNA、不要花瓶花草、不要生活静物、不要普通后台截图",
  },
  {
    file: "hero-card-hotspot.png",
    size: heroSize,
    style: "hero",
    title: "热点变选题",
    capsule: "不知道写什么，也能找到方向",
    steps: ["捕捉热点", "匹配领域", "生成选题"],
    palette:
      "色彩方向：主体区域使用饱和亮黄、鲜明 cyan、白色厚面板和少量珊瑚橙，是 7 张中最有趋势感的一张；趋势卡和选题卡必须有实体厚度、清晰投影和暗部承托，不要暗黑大屏，不要轻薄淡黄数据模板",
    prompt:
      "主体画面表达：外部热点不是直接复制，而是结合个人领域变成可写选题。左侧是彩色趋势信号和热点卡，中间是领域匹配面板，右侧输出四张选题卡、标题方向和本周内容计划。整体像清爽数据编辑台，不要暗黑大屏，不要复杂图表",
  },
  {
    file: "hero-card-matrix.png",
    size: heroSize,
    style: "hero",
    title: "账号矩阵助手",
    capsule: "多个平台，也能有条理",
    steps: ["账号分组", "节奏规划", "矩阵复盘"],
    palette:
      "色彩方向：主体区域使用石墨黑、银灰、科技蓝和少量紫色金属高光，作为稳重管理卡；矩阵节点可以有亮蓝实体光泽和厚边缘，但不要黑紫发布舞台，也不要和多平台发布包相似",
    prompt:
      "主体画面表达：多个账号和平台被组织成清楚的矩阵运营看板。中心是矩阵看板，包含三组抽象账号、内容方向泳道、发布节奏时间线、风险提醒和复盘入口。不要真实平台 Logo，不要密集网络图，必须清楚、有秩序、有管理感",
  },
  {
    file: "detail-idea-stage.png",
    size: detailSize,
    style: "detail",
    prompt:
      "Large AI product workspace where one plain idea becomes a starter package, input composer, AI understanding panel, persona direction, three topic cards, article draft, cover sketch, publishing package, next action rail, centered stage with side modules",
  },
  {
    file: "detail-experience-stage.png",
    size: detailSize,
    style: "content",
    prompt:
      "横向大媒体轻 3D 卡通工作台，表达把真实经历整理成持续栏目。画面不要全暗背景：主体使用象牙白、浅紫、冰蓝和珊瑚玫粉亮底，少量深紫蓝底座负责承托。黄色只做小标签点缀，不能大面积出现。包含口述记录卡、经历标签、栏目树、案例卡、口播提纲、故事稿卡、内容日历和下一步轨道。整体明亮、多彩、有质感，使用适度亚克力、纸张和陶瓷边缘，投影柔和，不要米色复古，不要脏黄，不要普通后台截图。禁止出现大脑、脑形、神经元、神经网络、器官、头部轮廓、机器人或人物",
  },
  {
    file: "detail-multimodal-stage.png",
    size: detailSize,
    style: "detail",
    prompt:
      "横向大媒体功能图，表达一个主题生成多种内容的多模态工作台。底色使用干净浅冰蓝单色或象牙白单色，不要渐变底，不要黑底，不要重 3D。画面中心是一张主题指令卡，向外生成文章草稿、图文画布、封面方案、视频分镜、口播字幕、音频波形、音乐情绪板、素材入库托盘和工具入口。每类产物形态清楚不同，色彩明亮但不杂乱，使用 AI 紫、科技蓝、珊瑚、青柠、亮 cyan 分区。整体像高级卡通产品说明图，适度立体、轻柔投影、边缘清晰，有留白，不要厚重玻璃堆叠，不要玩具感，不要复杂后台",
  },
  {
    file: "detail-platform-stage.png",
    size: detailSize,
    style: "detail",
    prompt:
      "横向 8:5 大媒体图，表达 Pip Studio 的“多平台发布”：一份内容资产被 AI 整理、改写、适配，形成多个平台可发布版本，并进入发布前确认。整体必须是高级 AI 科技内容创作运营平台，不是艺术静物。左侧是原始内容资产包：文章草稿、标题候选、封面素材网格、短视频分镜、音频波形、标签组，全部用不可读短线和抽象符号表达。中间是克制的 AI 适配引擎，用低调玻璃层板、细小箭头、半透明轨道、浅色节点和空间层级表达“正在被整理和适配”，不要彩色发光连线、不要霓虹光缆、不要放射状线条、不要彩虹数据线。右侧展示 5 种无品牌发布形态：长文章页、图文卡片、短视频竖卡、横版视频卡、音频播客卡；最右侧是授权状态、风险提醒、预览确认、任务进度、发布清单。底部是发布包托盘：封面、标题、标签、摘要、发布时间、适配状态。主体整体略靠上，顶部不要大面积留空，底部模块仍然必须完整可见。背景改为和热点变选题详情图一致的冷白、浅冰蓝和极淡薰衣草紫浅色底，整体必须是浅色大媒体图；主体使用冷白厚玻璃面板、浅蓝玻璃、AI 紫、电光蓝、亮青、珊瑚橙、玫红、少量青柠，保留发布控制台内容结构但去掉深黑紫舞台感。高级、厚重、清爽、多彩、有信任感，轻 3D、亚克力、陶瓷玻璃、磨砂金属、柔和阴影、清晰边缘、精确对齐。所有模块必须完整在画面内，不要贴边，不要被裁切。严格禁止真实平台 Logo、真实品牌、Canva 元素、可读文字、人物脸、机器人、大脑、神经网络、电路板、旋涡、虫洞、圆环传送门、花、花瓶、任何植物花朵、鸟、杯子、茶具、书本、手账、便签墙、生活方式静物、复古米色、桃粉、脏黄、廉价大渐变",
  },
  {
    file: "detail-memory-stage.png",
    size: detailSize,
    style: "detail",
    prompt:
      "Large asset workspace, works library, materials library, style library, account performance, review insights, next-topic plan, memory graph, tool shortcuts, layered data-memory architecture",
  },
  {
    file: "detail-hotspot-stage.png",
    size: detailSize,
    style: "detail",
    prompt:
      "横向 8:5 大媒体图，表达 Pip Studio 的“热点变选题”：这是 AI 个人 IP 创作运营平台的趋势选题工作台，不是装饰插画。整体采用冷白和浅冰蓝干净底色，像高级 Apple / Canva AI 产品媒体图；画面要清爽、明亮、多彩，但图案颜色必须饱和、有厚度，不能灰蒙蒙、低饱和或轻飘。左侧是趋势信号输入区，包含热点源卡、热度曲线、趋势词云抽象块、平台信号点阵和时间变化轨道，所有文字都用不可读短线表示。中间是 AI 领域匹配区，用半透明过滤漏斗、领域标签、受众标签、内容栏目、匹配分数环和克制的数据轨道表达热点正在和个人 IP 方向匹配；连接线必须少而准，不要彩虹线、霓虹光缆或花哨发光。右侧是选题输出区，包含 4 到 6 张可写选题卡、标题方向卡、内容形式建议卡、风险提示卡和加入创作状态条，用抽象图标和不可读短线表达。底部是本周内容计划轨道，把筛选后的选题拖入日历/计划栏，展示从热点到选题再到创作计划的链路。主体使用冷白厚玻璃、浅薰衣草紫、AI 紫、科技蓝、亮青、珊瑚橙、玫红和少量高亮黄，边缘清晰、柔和阴影、精确对齐。严格禁止花、花瓶、植物、花朵图案、杯子、茶具、书本、手账、生活方式静物、人物脸、机器人、大脑、神经网络、真实平台 Logo、真实品牌、可读文字、普通后台截图、赛博朋克和廉价渐变",
  },
  {
    file: "detail-matrix-stage.png",
    size: detailSize,
    style: "detail",
    prompt:
      "Large account matrix workspace, account groups, generic platform status, content direction lanes, publishing rhythm plan, matrix review insight, risk reminders, next action rail, organized network board",
  },
  {
    file: "audience-personal.png",
    size: audienceSize,
    style: "cartoon",
    prompt:
      "Creator workspace where everyday ideas turn into media cards and publishing materials, no visible faces, everyday note objects and content cards",
  },
  {
    file: "audience-student.png",
    size: audienceSize,
    style: "cartoon",
    prompt:
      "Creator workspace where interests, notes, artwork and short video ideas become a content portfolio, no visible faces, notebook and portfolio objects",
  },
  {
    file: "audience-professional.png",
    size: audienceSize,
    style: "content",
    prompt:
      "Creator workspace where industry experience becomes articles, case boards and video scripts, project case objects, no visible faces",
  },
  {
    file: "audience-elder.png",
    size: audienceSize,
    style: "cartoon",
    prompt:
      "Creator workspace where stories, craft knowledge and voice notes become articles and audio scripts, respectful tone, voice recorder and craft material objects, no visible faces",
  },
  {
    file: "audience-creator.png",
    size: audienceSize,
    style: "content",
    prompt:
      "Creator workspace with multiple accounts, media formats and publishing calendar, no real platform logos, matrix planning objects",
  },
  {
    file: "audience-team.png",
    size: audienceSize,
    style: "content",
    prompt:
      "Small team workspace with materials, roles and publishing schedule, collaboration without visible faces, permission and asset objects",
  },
  {
    file: "security-auth.png",
    size: securityLargeSize,
    prompt:
      "Authorization control panel, connected account status, publishing package locked until permission is granted, approval boundary, secure product interface with clear account and package relationship",
  },
  {
    file: "security-confirm.png",
    size: securityLargeSize,
    prompt:
      "Confirmation system for publishing and authorization changes, secure soft glass UI, action checklist and confirmation boundary",
  },
  {
    file: "security-workspace.png",
    size: securityLargeSize,
    prompt:
      "Isolated workspace data layers for accounts, works, materials and audit logs, secure SaaS visual, separated data boxes",
  },
  {
    file: "security-model.png",
    size: securitySmallSize,
    prompt:
      "Model privacy settings, sensitive content controls, precise graphite interface, electric violet-blue toggles without labels, permission boundary",
  },
  {
    file: "security-audit.png",
    size: securitySmallSize,
    prompt:
      "Audit timeline for operations, jobs, publishing and usage records, electric blue timeline glow, event nodes",
  },
  {
    file: "security-risk.png",
    size: securitySmallSize,
    prompt:
      "Platform risk control workspace, generic platform capability status cards, authorization boundary, risk level indicators, publish allowed and publish blocked states, audit trail nodes, no platform logos",
  },
];

const paletteDirections = [
  "干净冰蓝单色底，AI 紫和科技蓝为主，少量青柠和珊瑚点缀",
  "温暖象牙白单色底，珊瑚橙和玫粉为主，少量科技蓝点缀",
  "浅紫单色底，AI 紫、亮青色和青柠形成清楚分区",
  "纯黑或深石墨单色底，主体内容必须明亮多彩，不能整张阴暗",
  "冷白单色底，科技蓝和青蓝为主，少量亮黄做状态提示",
  "浅柠檬黄单色底，白色面板和蓝紫内容块，不能脏黄",
  "浅雾蓝单色底，石墨灰、科技蓝和紫色小面积点缀",
];

function hashText(text) {
  let hash = 0;
  for (const char of text) {
    hash = (hash * 31 + char.charCodeAt(0)) >>> 0;
  }
  return hash;
}

function paletteFor(asset) {
  return asset.palette || paletteDirections[hashText(asset.file) % paletteDirections.length];
}

function roleFor(asset) {
  if (asset.style === "hero") return "首屏轮播卡片背景图";
  if (asset.style === "detail") return "首屏下滑放大详情舞台图";
  const outputFile = assetOutputFile(asset.file);
  if (outputFile.startsWith("audience/")) return "人群价值横向配图";
  if (outputFile.startsWith("security/")) return "安全信任配图";
  if (outputFile.startsWith("abilities/")) return "平台能力配图";
  if (outputFile.startsWith("tools/")) return "工具库配图";
  return "门户功能配图";
}

function promptFor(asset) {
  const palette = paletteFor(asset);
  if (asset.style === "hero") {
    return `生成一张 ${roleFor(asset)}，源图比例横向，最终会处理为 ${asset.size}。${heroCardStyle}。${heroDiversityPrompt}。底色方向：${palette}。画面主题：${asset.prompt}。前端叠加文案参考但不要生成进图片：${asset.title} / ${asset.capsule} / ${asset.steps.join("、")}。${heroSafe}。${heroNoTextPrompt}。${baseNegativePrompt}`;
  }

  let style = contentStyle;
  if (asset.style === "dark") {
    style = darkStyle;
  } else if (asset.style === "detail") {
    style = detailStageStyle;
  } else if (asset.style === "light") {
    style = lightStyle;
  } else if (asset.style === "cartoon") {
    style = cartoonStyle;
  } else if (asset.style === "icon") {
    style = iconStyle;
  }
  return `生成一张 ${roleFor(asset)}，最终会处理为 ${asset.size}。${style}。底色方向：${palette}。画面主题：${asset.prompt}。${overlaySafe}。${baseNegativePrompt}。${noReadableTextPrompt}`;
}

function parseSize(size) {
  const match = /^(\d+)x(\d+)$/.exec(size);
  if (!match) {
    throw new Error(`invalid size: ${size}`);
  }
  return {
    width: Number.parseInt(match[1], 10),
    height: Number.parseInt(match[2], 10),
  };
}

function requestSizeFor(asset) {
  if (requestSizeOverride) {
    return requestSizeOverride;
  }
  if (asset.file.startsWith("capability-")) {
    return "1024x1536";
  }
  return "1536x1024";
}

async function imageDimensions(path) {
  const { stdout } = await execFileAsync("sips", ["-g", "pixelWidth", "-g", "pixelHeight", path]);
  const widthMatch = /pixelWidth:\s*(\d+)/.exec(stdout);
  const heightMatch = /pixelHeight:\s*(\d+)/.exec(stdout);
  if (!widthMatch || !heightMatch) {
    throw new Error(`failed to read image dimensions for ${path}`);
  }
  return {
    width: Number.parseInt(widthMatch[1], 10),
    height: Number.parseInt(heightMatch[1], 10),
  };
}

async function normalizeImage(inputPath, outputPath, targetSize) {
  const target = parseSize(targetSize);
  const source = await imageDimensions(inputPath);
  const sourceAspect = source.width / source.height;
  const targetAspect = target.width / target.height;
  let cropWidth = source.width;
  let cropHeight = source.height;

  if (Math.abs(sourceAspect - targetAspect) > 0.002) {
    if (sourceAspect > targetAspect) {
      cropWidth = Math.round(source.height * targetAspect);
    } else {
      cropHeight = Math.round(source.width / targetAspect);
    }
  }

  cropWidth = Math.max(1, Math.min(cropWidth, source.width));
  cropHeight = Math.max(1, Math.min(cropHeight, source.height));

  const workDir = await mkdtemp(resolve(tmpdir(), "portal-asset-"));
  try {
    const cropPath = resolve(workDir, "crop.png");
    const resizeInput = cropWidth === source.width && cropHeight === source.height ? inputPath : cropPath;
    if (resizeInput === cropPath) {
      await execFileAsync("sips", ["-c", String(cropHeight), String(cropWidth), inputPath, "--out", cropPath]);
    }
    await execFileAsync("sips", ["-z", String(target.height), String(target.width), resizeInput, "--out", outputPath]);
  } finally {
    await rm(workDir, { recursive: true, force: true });
  }
}

async function downloadUrl(url) {
  const response = await fetch(url);
  if (!response.ok) {
    throw new Error(`download failed with ${response.status}`);
  }
  return Buffer.from(await response.arrayBuffer());
}

async function requestImage(asset, requestSize = requestSizeFor(asset)) {
  const response = await fetch(`${apiBaseUrl}/images/generations`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${apiKey}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      model,
      prompt: promptFor(asset),
      size: requestSize,
      n: 1,
    }),
  });

  const payload = await response.json();
  if (!response.ok) {
    throw new Error(payload?.error?.message || payload?.message || `image request failed with ${response.status}`);
  }

  const item = payload?.data?.[0];
  if (item?.b64_json) {
    return Buffer.from(item.b64_json, "base64");
  }
  if (item?.url) {
    return downloadUrl(item.url);
  }
  if (debugResponseShape) {
    console.warn(`image response shape: ${JSON.stringify(describeImageResponse(payload))}`);
  }
  throw new Error("image response missing b64_json and url");
}

function describeValue(value) {
  if (value === null) {
    return "null";
  }
  if (Array.isArray(value)) {
    return `array(${value.length})`;
  }
  if (typeof value === "string") {
    return `string(${value.length})`;
  }
  return typeof value;
}

function describeImageResponse(payload) {
  const firstItem = payload?.data?.[0];
  return {
    topLevelKeys: payload && typeof payload === "object" ? Object.keys(payload) : [],
    data: describeValue(payload?.data),
    firstItemKeys: firstItem && typeof firstItem === "object" ? Object.keys(firstItem) : [],
    firstItemShape:
      firstItem && typeof firstItem === "object"
        ? Object.fromEntries(Object.entries(firstItem).map(([key, value]) => [key, describeValue(value)]))
        : describeValue(firstItem),
  };
}

function selectedAssets() {
  const filtered = assetFilter ? assets.filter((asset) => asset.file.includes(assetFilter)) : assets;
  return assetLimit > 0 ? filtered.slice(0, assetLimit) : filtered;
}

async function generateAsset(asset) {
  const outputFile = assetOutputFile(asset.file);
  const outputPath = resolve(outputDir, outputFile);
  if (!force && existsSync(outputPath)) {
    console.log(`skip ${outputFile}`);
    return;
  }

  if (dryRun) {
    console.log(`dry-run ${outputFile} target=${asset.size} request=${requestSizeFor(asset)}`);
    return;
  }

  try {
    const sourceDir = await mkdtemp(resolve(tmpdir(), "portal-source-"));
    try {
      const sourcePath = resolve(sourceDir, asset.file.split("/").pop() || "source.png");
      let bytes;
      try {
        bytes = await requestImage(asset);
      } catch {
        console.warn(`retry ${asset.file} with 1024x1024`);
        bytes = await requestImage(asset, "1024x1024");
      }
      await writeFile(sourcePath, bytes);
      await mkdir(dirname(outputPath), { recursive: true });
      await normalizeImage(sourcePath, outputPath, asset.size);
      console.log(`saved ${outputFile} target=${asset.size}`);
    } finally {
      await rm(sourceDir, { recursive: true, force: true });
    }
  } catch (error) {
    console.error(`failed ${asset.file}: ${error instanceof Error ? error.message : String(error)}`);
    process.exitCode = 1;
  }
}

async function runQueue(items) {
  const queue = [...items];
  const workers = Array.from({ length: Math.max(1, concurrency) }, async () => {
    while (queue.length > 0) {
      const asset = queue.shift();
      if (asset) {
        await generateAsset(asset);
      }
    }
  });
  await Promise.all(workers);
}

const jobs = selectedAssets();

if (!dryRun && !apiKey) {
  console.error("PORTAL_IMAGE_API_KEY is required.");
  process.exit(1);
}

await mkdir(outputDir, { recursive: true });
console.log(`portal assets: ${jobs.length} selected, output ${outputDir}`);
await runQueue(jobs);
