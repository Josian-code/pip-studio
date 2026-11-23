/** 按生成、复刻、编辑和审校服务的实际调用环节展示；提示词内容以接口为准。 */
export const promptScenes: Record<string, { scene: string; usage: string }> = {
  PLAN: {
    scene: '文章创作',
    usage: '生成正文前，规划文章的切入点和段落结构。',
  },
  ARTICLE: { scene: '文章创作', usage: '根据本次创作要求和文章规划生成初稿。' },
  SLOT_PLAN: {
    scene: '文章创作',
    usage: '使用排版模板时，为内容安排组件和填充位置。',
  },
  SLOT_BODY: {
    scene: '文章创作',
    usage: '把标题、段落等内容写入已规划的模板位置。',
  },
  LEGACY_BODY: {
    scene: '文章创作',
    usage: '在旧版图文生成流程中直接撰写公众号正文。',
  },
  IMAGE: { scene: '图片创作', usage: '生成图片时，将创作要求转成画面指令。' },
  IMAGE_REFERENCE: {
    scene: '图片创作',
    usage: '附带参考图时，在图片创作指令中补充构图和用色要求。',
  },
  REPLICA: {
    scene: '爆款复刻',
    usage: '从参考内容中提取叙事方法，供本次原创使用。',
  },
  REPLACE: { scene: '编辑器辅助', usage: '在编辑器中改写用户选中的文字。' },
  INSERT: {
    scene: '编辑器辅助',
    usage: '根据光标附近的上下文生成要插入的内容。',
  },
  DIAGNOSIS: {
    scene: '稿件审校',
    usage: '修订前检查稿件，找出需要调整的内容。',
  },
  REWRITE: {
    scene: '稿件审校',
    usage: '结合诊断结果和改写要求，生成整篇修订稿。',
  },
  MD_BATCH: {
    scene: '稿件审校',
    usage: '一次修订 Markdown 稿件中的多个片段。',
  },
  MD_BLOCK: {
    scene: '稿件审校',
    usage: '针对 Markdown 稿件中的单个片段进行修订。',
  },
  HTML_BATCH: {
    scene: '稿件审校',
    usage: '修订富文本中的多个片段，保留正文排版。',
  },
  HTML_BLOCK: {
    scene: '稿件审校',
    usage: '单独修订富文本片段，保留组件结构。',
  },
  ACCEPT: { scene: '稿件审校', usage: '修订后检查整稿是否达到改写要求。' },
  ACCEPT_BLOCK: {
    scene: '稿件审校',
    usage: '检查单个片段的修订结果是否符合要求。',
  },
};
