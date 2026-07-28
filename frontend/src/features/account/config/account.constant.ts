export const BASE_TONE_OPTIONS = [
  { label: "直接、克制、有判断", value: "直接、克制、有判断" },
  { label: "冷静专业", value: "冷静专业" },
  { label: "朋友式解释", value: "朋友式解释" },
  { label: "锋利一点", value: "锋利一点" },
  { label: "温和但明确", value: "温和但明确" },
  { label: "偏编辑评论感", value: "偏编辑评论感" },
];

export const ACCOUNT_SCHEDULE_REGION_OPTIONS = [
  { label: "国内 + 国外都可", value: "both" },
  { label: "只选国内热点", value: "domestic" },
  { label: "只选国外热点", value: "international" },
];

export const ACCOUNT_FIELD_HELP = {
  name: "让系统知道这篇文章是在替哪个号发声。写热点时，也会更注意把影响落到这个号的读者身上。",
  wechatAuthor: "主要用于发布到微信草稿箱时填写作者署名，不直接决定正文文风。",
  wechatAppId: "只用于发布到微信草稿箱，不参与正文写作。",
  wechatSecret: "只用于发布到微信草稿箱，不参与正文写作。",
  writingPersona: "这里填“谁在写”。它决定作者站位、判断方式、开头习惯、举例方式和收尾感觉。",
  defaultTheme: "决定新建文章时默认带出的公众号模板，不直接改变正文怎么写。",
  topics: "这里填“你长期写什么”。建议每行一个方向，写长期栏目/领域，不要写成单篇标题。",
  styleProfile: "这里填“你希望它怎么写”。建议写清楚叙述方式、案例比例、语气边界、专业深浅和禁止事项。",
  audience: "帮助系统判断默认写给谁看。越具体越好，比如年龄、身份、处境、已有认知和最关心的问题。",
  tone: "决定文字怎么说出来，比如客观理性、克制冷静、朋友式解释。它是表达口气，不是作者身份。",
  notes:
    "这里填“额外补充要求”。既可以写希望它多做什么，也可以写明确不要什么，比如多写产业动作、少用英文缩写、不要鸡汤。文末提示在下面单独配置。",
};

export const ACCOUNT_AUDIENCE_PLACEHOLDER =
  "比如：小学生家长 / 35 岁以上职场人 / 关注养老的子女 / 喜欢娱乐八卦的年轻女性 / 科技从业者";

/**
 * 账号级目标读者快捷选项，用户仍可在输入框中填写自定义读者。
 */
export const ACCOUNT_AUDIENCE_OPTIONS = [
  { label: "小学生家长", value: "小学生家长" },
  { label: "35 岁以上职场人", value: "35 岁以上职场人" },
  { label: "关注养老的子女", value: "关注养老的子女" },
  { label: "喜欢娱乐八卦的年轻女性", value: "喜欢娱乐八卦的年轻女性" },
  { label: "科技从业者", value: "科技从业者" },
  { label: "中小企业老板", value: "中小企业老板" },
  { label: "自由职业者", value: "自由职业者" },
  { label: "准备做副业的人", value: "准备做副业的人" },
];

export const ACCOUNT_TOPICS_PLACEHOLDER = [
  "每行一个长期方向，例如：",
  "家庭教育 / 学习方法 / 升学规划",
  "中老年养生 / 饮食运动 / 体检指标",
  "影视综艺 / 明星动态 / 热点评论",
  "亲密关系 / 婚恋沟通 / 情绪成长",
  "职场成长 / 财经常识 / 行业观察",
].join("\n");

export const ACCOUNT_STYLE_PROFILE_PLACEHOLDER = [
  "可以照这个格式写：",
  "教育号：像有经验的老师，先讲孩子/家长场景，再给可执行方法，不训话。",
  "养生号：温和谨慎，不做诊断，不夸大疗效，讲清适用边界和日常做法。",
  "情感号：有共情但不鸡汤，多写关系细节、心理变化和真实对话感。",
  "娱乐号：轻松有梗，先抓冲突和人物关系，但不写低俗攻击。",
  "财经/科技号：结论明确，有事实支撑，少空话，术语要解释给普通读者听。",
].join("\n");

export const ACCOUNT_NOTES_PLACEHOLDER = [
  "补充这个号长期要坚持的规则，例如：",
  "不要编医疗、投资、法律结论；不确定就写边界。",
  "开头不要写“近年来/随着发展”，直接进具体场景或判断。",
  "多写普通人的成本、感受、选择和执行步骤。",
  "少用网络热梗和夸张标题；结尾不要自己写关注引导。",
].join("\n");

export const DEFAULT_FOLLOW_TEXT = "如果这篇内容对你判断产业变化有帮助，欢迎关注，后面继续拆硬数据背后的产业逻辑。";

export const DEFAULT_RISK_TEXT =
  "本文仅为产业逻辑分析，不构成任何投资建议。算力行业技术迭代速度快，存在技术路线变更、政策监管、市场竞争加剧等多种风险因素。投资有风险，决策需谨慎。";

/**
 * 账号级公众号文章计划的默认字数范围选项。
 */
export const ACCOUNT_WORD_COUNT_OPTIONS = [
  { label: "1000 以内", value: "0-1000" },
  { label: "1000-2000", value: "1000-2000" },
  { label: "2000-3000", value: "2000-3000" },
  { label: "3000-4000", value: "3000-4000" },
  { label: "4000-5000", value: "4000-5000" },
  { label: "5000 以上", value: "5000+" },
];

/**
 * 账号级文末风险提示显示策略。
 */
export const ACCOUNT_TAIL_RISK_MODE_OPTIONS = [
  { label: "自动判断", value: "auto" },
  { label: "始终显示", value: "on" },
  { label: "不显示", value: "off" },
];

export const ACCOUNT_DEFAULT_STICKER_IMAGE_WIDTH = 1280;
export const ACCOUNT_DEFAULT_STICKER_IMAGE_HEIGHT = 1707;
export const ACCOUNT_DEFAULT_STICKER_RATIO = `${ACCOUNT_DEFAULT_STICKER_IMAGE_WIDTH}:${ACCOUNT_DEFAULT_STICKER_IMAGE_HEIGHT}`;
export const ACCOUNT_CUSTOM_STICKER_RATIO = "custom";
export const ACCOUNT_MIN_STICKER_IMAGE_SIZE = 512;
export const ACCOUNT_MAX_STICKER_IMAGE_SIZE = 4096;

/**
 * 账号级公众号贴图默认尺寸预设。
 */
export const ACCOUNT_STICKER_SIZE_PRESETS = [
  { label: "3:4 推荐 1280×1707", value: ACCOUNT_DEFAULT_STICKER_RATIO, width: 1280, height: 1707 },
  { label: "4:5 1280×1600", value: "1280:1600", width: 1280, height: 1600 },
  { label: "1:1 1280×1280", value: "1280:1280", width: 1280, height: 1280 },
  { label: "9:16 1080×1920", value: "1080:1920", width: 1080, height: 1920 },
  { label: "16:9 1920×1080", value: "1920:1080", width: 1920, height: 1080 },
  { label: "自定义宽高", value: ACCOUNT_CUSTOM_STICKER_RATIO },
];

export const ACCOUNT_STICKER_SIZE_PRESET_VALUES = new Set(
  ACCOUNT_STICKER_SIZE_PRESETS.filter((item) => item.value !== ACCOUNT_CUSTOM_STICKER_RATIO).map((item) => item.value)
);

export const ACCOUNT_STICKER_SIZE_PRESET_OPTIONS = ACCOUNT_STICKER_SIZE_PRESETS.map((item) => ({
  label: item.label,
  value: item.value,
}));

/**
 * 账号级公众号贴图默认图片张数选项。
 */
export const ACCOUNT_STICKER_COUNT_OPTIONS = Array.from({ length: 9 }, (_, index) => ({
  label: `${index + 1} 张`,
  value: index + 1,
}));

/**
 * 账号级公众号贴图默认配文字数选项。
 */
export const ACCOUNT_STICKER_CAPTION_WORD_OPTIONS = [
  { label: "80 字左右", value: 80 },
  { label: "120 字左右", value: 120 },
  { label: "200 字左右", value: 200 },
  { label: "300 字左右", value: 300 },
  { label: "500 字左右", value: 500 },
];
