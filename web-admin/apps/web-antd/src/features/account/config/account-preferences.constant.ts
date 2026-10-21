import type { AccountContentDefaults } from '../api/account-content-defaults.types';

/** 跨平台表达建议；领域单独读取公共内容分类，主题是细分示例而非完整标签库，历史与自定义值保留。 */
export const ACCOUNT_PROFILE_OPTIONS = {
  audience: ["大众用户", "零基础学习者", "学生", "职场新人", "专业从业者", "企业管理者", "创业者", "家长", "自由职业者", "内容创作者", "中老年人", "亲子家庭", "本地居民", "兴趣爱好者", "产品使用者", "采购决策者"],
  writingPersona: ["知识讲解者", "实践分享者", "行业观察者", "产品体验者", "品牌主理人", "生活记录者", "与你交流的朋友"],
  writingStyle: ["通俗解释", "案例驱动", "数据分析", "故事叙述", "观点评论", "对比评测", "步骤指导", "问答解惑"],
  visualStyle: ["简洁留白", "自然真实", "明亮活泼", "温暖柔和", "专业稳重", "高对比", "统一品牌色"],
  tone: ["亲切自然", "专业严谨", "轻松幽默", "温暖共情", "理性克制", "直接简洁"],
  topics: ["AI工具应用", "编程开发", "数码产品体验", "网络安全", "科学实验", "职业成长", "办公效率", "企业经营", "个人理财", "电商运营", "跨境经营", "家庭教育", "幼小衔接", "家庭阅读", "语言学习", "家庭烘焙", "家常菜", "旅行攻略", "户外徒步", "运动健身", "健康科普", "养老生活", "亲子陪伴", "护肤美妆", "穿搭搭配", "家居收纳", "装修经验", "买房租房", "汽车评测", "绿色出行", "游戏攻略", "影视解读", "音乐欣赏", "动漫创作", "摄影技巧", "绘画设计", "地方历史", "传统文化", "情感沟通", "生活趣事", "宠物养护", "种植养殖", "本地服务", "消费维权", "政策解读", "国际观察", "公益实践", "信息核验"],
} as const;

/** 字段旁的填写说明；与具体发布平台无关。 */
export const ACCOUNT_PROFILE_HELP = {
  positioning: '用一句话说明为谁提供什么价值。如：为职场新人分享可直接实践的办公技巧。',
  domain: '选择内容大类，与热点的内容分类同源，如教育、美食、科技；没有合适分类时可自定义。',
  audience: '填写主要服务的人群及需求。如：希望提高办公效率的职场新人。',
  topics: '选填比领域更具体的关注点，如教育领域下的幼小衔接、家庭阅读。可多选或自定义，不必重复领域，也不是必须每篇都写的主题。',
  languageTag: '选择内容通常使用的语言；选择“随本次创作”时，由当次创作确定。',
  writingPersona: '选择以什么身份与受众交流。如：知识讲解者、实践分享者，也可填写自己的角色。',
  writingStyle: '选择如何组织和讲解内容。如：通俗解释、案例驱动，也可填写自己的表达手法。',
  visualStyle: '填写画面长期保持的整体风格。如：简洁留白、统一品牌色；画布和数量在创作偏好中设置。',
  tone: '选择说话时的语气。如：亲切自然、专业严谨，也可自行输入。',
  avoidTerms: '填写不希望出现的具体词句，每条单独添加。如：全网第一、保证有效。',
  mustPreserve: '填写每次创作都要保留的准确名称或固定声明；单篇信息在本次创作填写，可留空。',
  notes: '补充长期遵守的编辑要求。如：引用数据注明来源、区分事实与观点，可留空。',
} as const;

export const ACCOUNT_PROFILE_LANGUAGE_OPTIONS = [
  { value: '', label: '随本次创作' },
  { value: 'zh-CN', label: '简体中文' },
  { value: 'zh-TW', label: '繁体中文' },
  { value: 'en', label: '英语' },
  { value: 'ja', label: '日语' },
  { value: 'ko', label: '韩语' },
  { value: 'es', label: '西班牙语' },
  { value: 'fr', label: '法语' },
  { value: 'de', label: '德语' },
  { value: 'pt', label: '葡萄牙语' },
  { value: 'ar', label: '阿拉伯语' },
];

/** 创作表单的基础规格；数值边界与账号默认 DTO 一致。 */
export const ACCOUNT_DEFAULT_FIELDS: Record<
  keyof AccountContentDefaults,
  {
    key: string;
    label: string;
    kind: 'number' | 'text' | 'boolean';
    min?: number;
    max?: number;
    precision?: number;
  }[]
> = {
  article: [
    {
      key: 'targetWords',
      label: '目标字数',
      kind: 'number',
      min: 1,
      max: 100000,
      precision: 0,
    },
    {
      key: 'paragraphCount',
      label: '段落数量',
      kind: 'number',
      min: 1,
      max: 500,
      precision: 0,
    },
    {
      key: 'imageCount',
      label: '配图数量（张）',
      kind: 'number',
      min: 1,
      max: 20,
      precision: 0,
    },
  ],
  image: [
    {
      key: 'imageCount',
      label: '生成张数',
      kind: 'number',
      min: 1,
      max: 20,
      precision: 0,
    },
  ],
  video: [
    {
      key: 'durationSeconds',
      label: '时长（秒）',
      kind: 'number',
      min: 1,
      max: 86400,
      precision: 0,
    },
    { key: 'resolution', label: '分辨率', kind: 'text', max: 64 },
    {
      key: 'frameRate',
      label: '帧率',
      kind: 'number',
      min: 1,
      max: 240,
      precision: 0,
    },
    { key: 'subtitles', label: '添加字幕', kind: 'boolean' },
  ],
  audio: [
    {
      key: 'durationSeconds',
      label: '时长（秒）',
      kind: 'number',
      min: 1,
      max: 86400,
      precision: 0,
    },
    { key: 'language', label: '语言', kind: 'text', max: 64 },
    { key: 'voice', label: '声音偏好', kind: 'text', max: 160 },
    {
      key: 'pace',
      label: '语速倍率',
      kind: 'number',
      min: 0.25,
      max: 4,
      precision: 2,
    },
  ],
};

/** 表达风格随内容形式展示，与同一组中的数量、画布等规格区分。 */
export const ACCOUNT_STYLE_FIELDS = {
  article: {
    module: 'text',
    fields: [
      {
        key: 'structure',
        label: '正文结构',
        options: ['结论先行', '问题—分析—解决', '分步骤讲解', '故事叙述', '清单式'],
      },
      {
        key: 'lengthPreference',
        label: '篇幅说明',
        options: ['简明扼要', '适度展开', '深入分析', '重点详写、背景简写'],
      },
      {
        key: 'referenceStyle',
        label: '引用与证据',
        options: ['关键事实注明来源', '数据与案例支撑', '优先引用原始资料', '区分事实与观点'],
      },
    ],
  },
  image: {
    module: 'image',
    fields: [
      {
        key: 'style',
        label: '图片风格',
        options: ['自然摄影', '简洁插画', '扁平设计', '水彩手绘', '统一品牌风格'],
      },
      {
        key: 'composition',
        label: '构图偏好',
        options: ['主体居中', '三分法构图', '大面积留白', '对称构图', '图文分区'],
      },
    ],
  },
  video: {
    module: 'video',
    fields: [
      {
        key: 'narrativeStyle',
        label: '叙事方式',
        options: ['口播讲解', '故事叙述', '操作演示', '生活记录', '访谈对话'],
      },
      {
        key: 'pace',
        label: '叙事节奏',
        options: ['紧凑明快', '自然平稳', '舒缓细腻', '重点处放慢'],
      },
      {
        key: 'durationPreference',
        label: '时长说明',
        options: ['简短精炼', '充分讲清重点', '按内容自然展开'],
      },
      {
        key: 'subtitleStyle',
        label: '字幕风格',
        options: ['简洁清晰', '突出关键词', '完整口播字幕', '少量辅助字幕'],
      },
    ],
  },
  audio: {
    module: 'audio',
    fields: [
      {
        key: 'voiceStyle',
        label: '声音表达',
        options: ['自然亲切', '清晰专业', '温暖陪伴', '活泼有感染力'],
      },
      {
        key: 'pace',
        label: '表达节奏',
        options: ['自然平稳', '舒缓从容', '紧凑明快', '关键处停顿'],
      },
      {
        key: 'durationPreference',
        label: '时长说明',
        options: ['简短精炼', '充分讲清重点', '按内容自然展开'],
      },
      {
        key: 'musicStyle',
        label: '配乐风格',
        options: ['不加背景音乐', '轻柔纯音乐', '自然环境音', '简洁节奏型配乐'],
      },
    ],
  },
} as const;
