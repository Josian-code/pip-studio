package com.pip.studio.module.inspiration.model.vo.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;
import java.time.LocalDateTime;

/** 检查修复记录的业务投影，不暴露执行输入或原始输出。 */
@Value
@Builder
public class InspirationAdminChannelRepairVO {
    @Schema(description = "检查修复记录 ID")
    Long repairId;
    @Schema(description = "渠道 ID")
    Long channelId;
    @Schema(description = "内部关联编号，仅用于精确查询采集批次")
    Long jobId;
    @Schema(description = "实际检查类型：check、validate、recover、verify_recovery、validate_enable；无执行信息时保留发起方式")
    String action;
    @Schema(description = "实际处理状态，记录不可查询时为 unavailable")
    String status;
    @Schema(description = "操作结果说明")
    String message;
    String errorCode;
    Integer statusCode;
    @Schema(description = "本次操作或 IT 处理措施，来自不可变审计事实")
    String reason;
    @Schema(description = "真实操作人 ID")
    Long operatorUserId;
    @Schema(description = "提交时间，UTC")
    LocalDateTime submittedTime;
    @Schema(description = "开始时间，ISO 时间字符串")
    String startedTime;
    @Schema(description = "结束时间，ISO 时间字符串")
    String finishedTime;
    @Schema(description = "是否已请求停止本次处理")
    Boolean cancelRequested;
    @Schema(description = "是否复用了正在进行的检查，发起时间可能晚于开始时间")
    Boolean reused;
    @Schema(description = "本次是否实际启用渠道；没有明确执行结果时为空")
    Boolean enabled;
    @Schema(description = "来源只读检查解析出的内容数；其他检查或无结果时为空")
    Integer validationItemCount;
}
