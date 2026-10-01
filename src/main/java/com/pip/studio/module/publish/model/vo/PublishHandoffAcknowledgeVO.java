package com.pip.studio.module.publish.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;

/** 用户报告的客户端交接事实；不承诺平台账号身份或公开状态。 */
public record PublishHandoffAcknowledgeVO(
        @Schema(description = "用户回报回执 ID") String receiptId,
        @Schema(description = "交接事实 handedOff") String status,
        @Schema(description = "证据身份 userReported") String evidenceSource) {
}
