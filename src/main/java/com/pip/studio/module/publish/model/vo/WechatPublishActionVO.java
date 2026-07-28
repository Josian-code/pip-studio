package com.pip.studio.module.publish.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 微信发布动作响应。
 */
@Value
@Builder
@Schema(name = "WechatPublishActionVO", description = "微信发布动作响应")
public class WechatPublishActionVO {

    @Schema(description = "是否成功")
    Boolean ok;

    @Schema(description = "提示文案")
    String message;

    @Schema(description = "任务 ID")
    Long taskId;

    @Schema(description = "发布包 ID")
    Long publishPackageId;

    @Schema(description = "Command ID")
    Long commandId;

    @Schema(description = "Command 状态")
    String commandStatus;

    @Schema(description = "是否需要确认")
    Boolean requiresConfirmation;

    @Schema(description = "风险等级")
    String riskLevel;

    @Schema(description = "下一步动作")
    String nextAction;

    @Schema(description = "发布前置条件")
    WechatPublishRequirementsVO publishRequirements;

    @Schema(description = "微信 media_id")
    String mediaId;

    @Schema(description = "图片数量")
    Integer imageCount;

    @Schema(description = "内容资产 ID")
    Long contentItemId;
}
