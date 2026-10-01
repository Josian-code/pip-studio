package com.pip.studio.module.inspiration.model.vo;

import com.pip.studio.module.inspiration.model.dto.SubscriptionExpansionCandidateDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 临时发散公开投影；不输出输入正文、原画像、模型 Prompt 或秘密。 */
public record SubscriptionExpansionVO(
        @Schema(description = "临时会话 UUID") String sessionId,
        @Schema(description = "原确认 Command 的无损 ID") String commandId,
        @Schema(description = "已创建 Job ID；未启动时为空") String jobId,
        @Schema(description = "准备/排队/生成/完成/失败/过期") String status,
        @Schema(description = "冻结条件摘要") String scopeHash,
        @Schema(description = "已展示的额度上限，quotaUnit 字符串") String maximumQuotaUnits,
        @Schema(description = "绝对过期时间 ISO Instant") String expiresAt,
        @Schema(description = "实际使用正文/摘要/标题范围") String sourceScope,
        @Schema(description = "是否只读到部分材料") boolean sourceIncomplete,
        @Schema(description = "固定错误码；不返回供应商原始错误") String errorCode,
        @Schema(description = "本轮原来源的无损 ID") String channelItemId,
        @Schema(description = "原来源标题") String sourceTitle,
        @Schema(description = "本轮冻结模式") String creationMode,
        @Schema(description = "本轮冻结账号，无账号为空") String accountId,
        @Schema(description = "本轮表达目标，不是输出限制") String contentType,
        @Schema(description = "本轮用户明确填写的要求") String userRequirements,
        @Schema(description = "临时候选；只有被采用的一个才进入内容模块") List<SubscriptionExpansionCandidateDTO> candidates,
        @Schema(description = "仅热点发散的归一热点 ID；订阅为空") String hotspotItemId
) {
}
