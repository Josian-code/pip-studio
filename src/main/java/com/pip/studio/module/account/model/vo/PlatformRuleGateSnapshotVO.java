package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformRuleGateSnapshotDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 只读规则门禁事实；任何布尔值均不表示可激活或可发送。 */
public record PlatformRuleGateSnapshotVO(
        @Schema(description = "明确的测试 Workspace，十进制字符串") String workspaceId,
        @Schema(description = "场景键") String sceneKey,
        @Schema(description = "规则版本 ID，十进制字符串") String ruleBundleId,
        @Schema(description = "当前场景 CAS，十进制字符串") String sceneVersion,
        @Schema(description = "当前规则 CAS，十进制字符串") String ruleVersion,
        @Schema(description = "当前规则摘要") String ruleHash,
        @Schema(description = "当前规则状态") String ruleStatus,
        @Schema(description = "场景生效规则 ID，可为空；不据此推断当前账号可提交") String currentRuleBundleId,
        @Schema(description = "场景普通治理开关是否关闭") boolean sceneDisabled,
        @Schema(description = "场景是否被显式紧急停用") boolean emergencyDisabled,
        @Schema(description = "最近一条评审 ID，可为空") String latestReviewId,
        @Schema(description = "最近评审决定，可为空；不是最终批准") String latestDecision,
        @Schema(description = "最近评审是否推荐且仍绑定当前场景和规则 CAS") boolean reviewCurrent,
        @Schema(description = "最近推荐所引官方资料是否仍匹配且无已登记冲突") boolean officialReferenceLinked,
        @Schema(description = "最近推荐所引离线样例是否通过且匹配当前规则") boolean offlineRunLinked,
        @Schema(description = "最近推荐所引受控草稿回执是否内部一致；不是联调通过") boolean controlledDraftReceiptLinked,
        @Schema(description = "最近推荐所引受控投稿受理回执是否内部一致；不是审核通过或激活资格")
        boolean controlledSubmissionReceiptLinked,
        @Schema(description = "当前受控交接报告内部匹配，仅代表用户报告") boolean controlledHandoffReceiptLinked,
        @Schema(description = "本 API 实例是否声明兼容能力；不是全 Worker 部署健康") boolean localAdapterDeclared,
        @Schema(description = "本 API 实例连接器版本，可为空") Integer localAdapterVersion,
        @Schema(description = "本实例代码能力缺口") List<String> localMissingCapabilities,
        @Schema(description = "仍需独立验收的范围；本接口不判定通过") List<String> unverifiedScopes,
        @Schema(description = "同 Workspace 和规则 CAS 下独立意见涉及的不同材料数；不能推断已验收")
        List<PlatformIntegrationOpinionCountVO> materialOpinionCounts
) {
    /** 只转换 Owner 快照，不添加任何激活判断。 */
    public static PlatformRuleGateSnapshotVO from(PlatformRuleGateSnapshotDTO value) {
        return new PlatformRuleGateSnapshotVO(String.valueOf(value.workspaceId()), value.sceneKey(),
                String.valueOf(value.ruleBundleId()), String.valueOf(value.sceneVersion()),
                String.valueOf(value.ruleVersion()), value.ruleHash(), value.ruleStatus(),
                value.currentRuleBundleId() == null ? null : String.valueOf(value.currentRuleBundleId()),
                value.sceneDisabled(), value.emergencyDisabled(),
                value.latestReviewId() == null ? null : String.valueOf(value.latestReviewId()),
                value.latestDecision(), value.reviewCurrent(), value.officialReferenceLinked(),
                value.offlineRunLinked(), value.controlledDraftReceiptLinked(),
                value.controlledSubmissionReceiptLinked(), value.controlledHandoffReceiptLinked(), value.localAdapterDeclared(),
                value.localAdapterVersion(), value.localMissingCapabilities(), value.unverifiedScopes(),
                value.materialOpinionCounts().stream().map(PlatformIntegrationOpinionCountVO::from).toList());
    }
}
