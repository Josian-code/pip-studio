package com.pip.studio.module.publish.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;

/** 主动查询结果；pending 仅表示本次没有得到新的第三方审核事实。 */
public record PublishProviderQueryVO(
        @Schema(description = "本次是否实际请求第三方") boolean queried,
        @Schema(description = "当前审核状态或本次暂无结果") String status,
        @Schema(description = "当前审核回执 ID，没有新结果时为空") String receiptId,
        @Schema(description = "本次返回的回执是否仍是最新审核状态") boolean current
) {}
