package com.pip.studio.common.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 中立内容任务类型；类型登记不代表队列已注册或模型已接入。 */
@Getter
@RequiredArgsConstructor
public enum ContentJobTypeEnum {
    SOURCE_RESOLVE("content.source.resolve", "读取创作资料"),
    ARTICLE_GENERATE("content.article.generate", "生成图文候选"),
    IMAGE_GENERATE("content.image.generate", "生成图片候选");

    /** 持久化任务类型。 */
    private final String value;
    /** 中文名称。 */
    private final String desc;

    /** 单张图片编辑的唯一收费步骤，不能借列表接口创建多次调用。 */
    public static final String IMAGE_EDIT_STEP_KEY = "image_edit:0";

    /** 图片调用/素材/账本识别，不改变整稿生成 Worker 的类型归属。 */
    public static boolean isImageStepJob(String value) {
        return IMAGE_GENERATE.value.equals(value) || BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue().equals(value);
    }

    /** 整稿保留原步骤约束；单图编辑只允许其冻结的唯一步骤。 */
    public static boolean supportsImageStep(String value, String stepKey) {
        return IMAGE_GENERATE.value.equals(value)
                || BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue().equals(value) && IMAGE_EDIT_STEP_KEY.equals(stepKey);
    }

    /** 识别必须经内容 Owner 创建的任务。 */
    public static boolean isSourceResolution(String value) {
        return SOURCE_RESOLVE.value.equals(value);
    }

    /** 已接通生成 Worker 和预算收尾的类型。 */
    public static boolean isGeneration(String value) {
        return ARTICLE_GENERATE.value.equals(value) || IMAGE_GENERATE.value.equals(value);
    }

    /** 内容 Owner 独占任务；不得通过通用 Job HTTP 入口创建。 */
    public static boolean isContentJob(String value) {
        return isSourceResolution(value) || isGeneration(value);
    }
}
