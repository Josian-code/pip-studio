package com.pip.studio.module.content.model.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.pip.studio.common.enums.CreativeSourceScopeEnum;
import com.pip.studio.common.enums.CreativeSourceWarningEnum;
import com.pip.studio.module.account.model.dto.AccountProfileSnapshotDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO;
import com.pip.studio.module.ai.model.dto.ManagedModelPolicySnapshotDTO;
import com.pip.studio.module.ai.model.dto.ManagedTextStepInputDTO;
import com.pip.studio.module.ai.model.dto.ManagedTextStepQuoteDTO;
import com.pip.studio.module.ai.model.dto.ManagedImageStepInputDTO;
import com.pip.studio.module.ai.model.dto.ManagedImageStepQuoteDTO;
import com.pip.studio.module.ai.model.dto.WorkspaceTextStepInputDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;

/** 内容 Owner 的完整冻结输入；恢复时读原记录，不重选默认、重合并画像或重建 Prompt。 */
public record CreativeFrozenInputDTO(
        @Schema(description = "冻结输入版本：历史 1/2；3 允许无发布场景的账号画像创作") int schemaVersion,
        @Schema(description = "所属空间") Long workspaceId,
        @Schema(description = "原草稿") Long briefId,
        @Schema(description = "冻结前的头 CAS，不是不可变业务版本号") Long briefHeadVersion,
        @Schema(description = "原规范化输入，来源类型与目标形式独立") CreativeBriefInputDTO input,
        @Schema(description = "草稿已明确采用的画像，不自动用最新画像替换") AccountProfileSnapshotDTO accountProfile,
        @Schema(description = "冻结的有效要求、字段来源与保护属性") CreativeRequirementMergeDTO requirements,
        @Schema(description = "原来源证据及其限制，零来源时为空") SourceRef source,
        @Schema(description = "显式社交场景规则快照；通用或仅采用账号画像创作为空") PlatformSnapshot platform,
        @Schema(description = "可追溯的文本步骤输入；其他媒体实现需独立扩展契约") List<TextStep> textSteps,
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        @Schema(description = "图片每张独立步骤；图文旧版本省略此字段，不改变原 JSON 摘要") List<ImageStep> imageSteps,
        @JsonFormat(shape = JsonFormat.Shape.STRING)
        @Schema(description = "所有步骤报价上限之和，quotaUnit；不等于已确认或预占") BigDecimal maximumQuotaUnits,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "精确生产契约引用；历史 v1 缺省，不改变原 JSON Hash") ContentProductionRefDTO productionRef) {
    public CreativeFrozenInputDTO {
        textSteps = textSteps == null ? List.of() : List.copyOf(textSteps);
        imageSteps = imageSteps == null ? List.of() : List.copyOf(imageSteps);
    }

    /** 来源只保留不可变业务引用，实际证据仍归来源快照表。 */
    public record SourceRef(
            @Schema(description = "快照 ID") Long snapshotId,
            @Schema(description = "原证据摘要") String snapshotHash,
            @Schema(description = "原有序引用摘要") String sourceInputHash,
            @Schema(description = "原读取器版本") String readerVersion,
            @Schema(description = "用于准备展示的实际读取范围与警告") List<SourceScope> scopes) {
    }

    /** 不是来源内容安全、使用权或完整性保证。 */
    public record SourceScope(
            @Schema(description = "来源顺序") int ordinal,
            @Schema(description = "实际范围") CreativeSourceScopeEnum readableScope,
            @Schema(description = "原读取警告") List<CreativeSourceWarningEnum> warnings) {
    }

    /** 平台、场景及规则的观测版本；授权、凭据和发送资格不在此处冻结。 */
    public record PlatformSnapshot(
            @Schema(description = "真实平台键") String platformKey,
            @Schema(description = "平台名称") String platformName,
            @Schema(description = "平台控制 CAS") Long platformVersion,
            @Schema(description = "有效场景键") String sceneKey,
            @Schema(description = "场景名称") String sceneName,
            @Schema(description = "场景控制 CAS") Long sceneVersion,
            @Schema(description = "场景表现子型，可空") String presentationSubtype,
            @Schema(description = "规则 ID") Long ruleBundleId,
            @Schema(description = "规则业务版本号") int ruleVersionNo,
            @Schema(description = "规则摘要") String ruleHash,
            @Schema(description = "经 account Owner 校验的规则；未来投递仍须重新核实当前控制")
            PlatformRuleSpecDTO spec) {
    }

    /** 每步拥有独立输入摘要和原计价策略，不能换键或换模型自动重试。 */
    public record TextStep(
            @Schema(description = "稳定步骤键") String stepKey,
            @Schema(description = "Prompt 语义版本") String promptVersion,
            @Schema(description = "成品输出契约版本，不是平台格式") String outputContract,
            @Schema(description = "原托管模型无秘密快照") ManagedModelPolicySnapshotDTO policy,
            @Schema(description = "原样系统/用户 Prompt、参数和策略引用") ManagedTextStepInputDTO invocation,
            @Schema(description = "原步骤 inputHash 和上限；自带模型为空") ManagedTextStepQuoteDTO quote,
            @JsonInclude(JsonInclude.Include.NON_NULL)
            @Schema(description = "自带模型原调用条件；托管和历史输入为空") WorkspaceTextStepInputDTO workspaceInvocation) {
        public TextStep(String stepKey, String promptVersion, String outputContract,
                ManagedModelPolicySnapshotDTO policy, ManagedTextStepInputDTO invocation, ManagedTextStepQuoteDTO quote) {
            this(stepKey, promptVersion, outputContract, policy, invocation, quote, null);
        }

        /** 来源定位始终读同一冻结 Prompt，不按运行时模型来源重建。 */
        public String userPrompt() { return workspaceInvocation == null ? invocation.userPrompt() : workspaceInvocation.userPrompt(); }
        @Override
        public String toString() {
            return "TextStep[stepKey=" + stepKey + "]";
        }
    }

    /** 自带模型输入单独确认，不构造零价托管预算。 */
    public boolean usesWorkspaceModel() {
        return !textSteps.isEmpty() && textSteps.stream().allMatch(step -> step.workspaceInvocation() != null);
    }

    /** 一张图片一个独立步骤；失败后必须按明确的新意图处理，不能复用键重发。 */
    public record ImageStep(
            @Schema(description = "稳定步骤键，随图片顺序确定") String stepKey,
            @Schema(description = "图片提示语义版本") String promptVersion,
            @Schema(description = "真实 JPEG/PNG 原图输出契约") String outputContract,
            @Schema(description = "无秘密的原图片策略快照") ManagedModelPolicySnapshotDTO policy,
            @Schema(description = "原图片提示词、尺寸及策略引用") ManagedImageStepInputDTO invocation,
            @Schema(description = "原步骤摘要及内部固定价格") ManagedImageStepQuoteDTO quote) {
        @Override
        public String toString() {
            return "ImageStep[stepKey=" + stepKey + "]";
        }
    }

    @Override
    public String toString() {
        return "CreativeFrozenInputDTO[briefId=" + briefId + ", headVersion=" + briefHeadVersion + "]";
    }
}
