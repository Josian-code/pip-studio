package com.pip.studio.module.publish.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 微信发布前置条件响应。
 */
@Value
@Builder
@Schema(name = "WechatPublishRequirementsVO", description = "微信发布前置条件响应")
public class WechatPublishRequirementsVO {

    @Schema(description = "是否满足发布条件")
    Boolean ready;

    @Schema(description = "阻塞原因")
    List<String> blockers;

    @Schema(description = "提示文案")
    String message;

    @Schema(description = "账号名称")
    String accountName;

    @Schema(description = "账号 ID")
    Long accountId;
}
