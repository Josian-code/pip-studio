package com.pip.studio.module.inspiration.model.form.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 灵感资讯后台单渠道任务受理请求。
 */
@Data
@Schema(name = "InspirationAdminChannelCollectJobForm", description = "灵感资讯后台单渠道任务受理请求")
public class InspirationAdminChannelCollectJobForm {

    @NotNull
    @Positive
    private Long channelId;

    @NotBlank
    @Size(max = 32)
    @Schema(description = "任务动作：collect / check / validate / validate_enable / recover / verify_recovery")
    private String action;

    @NotBlank
    @Size(max = 128)
    @Schema(description = "调用方幂等键")
    private String idempotencyKey;

    @Size(max = 500)
    @Schema(description = "IT 检查与处理记录，verify_recovery 必填；recover 可使用默认审计原因")
    private String reason = "";

    @Schema(description = "失败采集记录 ID，仅 replay 动作使用")
    private Long recordId;
}
