package com.pip.studio.module.ai.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 文本模型连通性测试响应。
 */
@Value
@Builder
@Schema(name = "ModelConnectionTestVO", description = "文本模型连通性测试响应")
public class ModelConnectionTestVO {

    @Schema(description = "是否连通成功")
    Boolean ok;

    @Schema(description = "测试结果文案")
    String message;

    @Schema(description = "连通状态，operational 表示正常，degraded 表示可用但较慢，failed 表示失败")
    String status;

    @Schema(description = "耗时毫秒数")
    Integer latencyMs;

    @Schema(description = "实际测试使用的模型名称")
    String modelUsed;

    @Schema(description = "重试次数")
    Integer retryCount;

    @Schema(description = "模型回复摘要")
    String reply;

    @Schema(description = "模型服务侧失败返回摘要，失败时用于展示第三方错误码和错误消息")
    String providerResponse;

    @Schema(description = "模型配置摘要")
    ModelProfileTestVO profile;
}
