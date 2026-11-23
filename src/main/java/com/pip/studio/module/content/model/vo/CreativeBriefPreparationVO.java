package com.pip.studio.module.content.model.vo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.common.enums.CreationModelSourceEnum;
import com.pip.studio.common.enums.CreativeSourceScopeEnum;
import com.pip.studio.common.enums.ModelConnectionProtocolEnum;
import com.pip.studio.common.enums.PlatformFieldSourceEnum;
import com.pip.studio.module.ai.model.dto.TextModelPriceSpecDTO;
import com.pip.studio.module.ai.model.dto.ImageModelPriceSpecDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefPreparationDTO;
import com.pip.studio.module.content.model.dto.CreativeFrozenInputDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** 冻结前后共用的可展示输入；不返回内部 Prompt、端点引用、秘密或整个策略 DTO。 */
public record CreativeBriefPreparationVO(
        @Schema(description = "冻结输入结构版本") int schemaVersion,
        @Schema(description = "空间 ID，十进制字符串") String workspaceId,
        @Schema(description = "草稿 ID，十进制字符串") String briefId,
        @Schema(description = "准备或首次冻结前的头 CAS，不保证仍为当前头") String briefHeadVersion,
        @Schema(description = "明确保存的原输入") CreativeBriefPreviewVO.InputVO input,
        @Schema(description = "原采用画像，通用模式为空") CreativeBriefPreviewVO.ProfileVO accountProfile,
        @Schema(description = "原有效要求及来源") CreativeBriefPreviewVO.RequirementsVO requirements,
        @Schema(description = "已采用证据及实际读取缺口，零来源为空") SourceVO source,
        @Schema(description = "原平台规则和版本，通用模式为空，不代表当前发送资格") PlatformVO platform,
        @Schema(description = "原步骤、模型条件和报价，不包含 Prompt") List<TextStepVO> textSteps,
        @Schema(description = "每张图片的独立步骤与内部额度，不包含 Prompt") List<ImageStepVO> imageSteps,
        @Schema(description = "全部步骤的最高额度之和，十进制字符串；未确认或预占") String maximumQuotaUnits,
        @Schema(description = "整个输入的 SHA-256；不是费用或发布 Approval") String inputHash,
        @Schema(description = "此输入投影固定 false；冻结本身没有确认/预占，实际生成须走 generation.prepare/start") boolean generationReady,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "新输入精确生产引用；旧 v1 缺省") ProductionRefVO productionRef) {

    /** 只转换已编译或原样读取的版本，不重选模型、画像或平台默认。 */
    public static CreativeBriefPreparationVO from(CreativeBriefPreparationDTO dto) {
        var frozen = dto.input();
        var source = frozen.source();
        var sourceVO = source == null ? null : new SourceVO(id(source.snapshotId()), source.snapshotHash(),
                source.sourceInputHash(), source.readerVersion(), source.scopes().stream().map(scope ->
                    new SourceScopeVO(scope.ordinal(), scope.readableScope(), scope.warnings().stream()
                        .map(warning -> new CreativeSourceSnapshotVO.WarningVO(warning, warning.getDesc())).toList())).toList());
        return new CreativeBriefPreparationVO(frozen.schemaVersion(), id(frozen.workspaceId()), id(frozen.briefId()),
                id(frozen.briefHeadVersion()), CreativeBriefPreviewVO.InputVO.from(frozen.input()),
                CreativeBriefPreviewVO.ProfileVO.from(frozen.accountProfile()),
                CreativeBriefPreviewVO.RequirementsVO.from(frozen.requirements()), sourceVO, PlatformVO.from(frozen.platform()),
                frozen.textSteps().stream().map(TextStepVO::from).toList(),
                frozen.imageSteps().stream().map(ImageStepVO::from).toList(), frozen.maximumQuotaUnits() == null ? null : frozen.maximumQuotaUnits().toPlainString(),
                dto.inputHash(), false, frozen.productionRef() == null ? null
                    : new ProductionRefVO(frozen.productionRef().producerKey(), frozen.productionRef().contractVersion()));
    }

    /** 无秘密生产器身份，不代表当前可执行或已收费。 */
    public record ProductionRefVO(
            @Schema(description = "生产器键") String producerKey,
            @Schema(description = "精确契约版本") int contractVersion) { }

    private static String id(Long value) {
        return value == null ? null : value.toString();
    }

    /** 正文通过已有来源详情接口按权限读取；此处不重复传输全文。 */
    public record SourceVO(
            @Schema(description = "证据快照 ID") String snapshotId,
            @Schema(description = "原证据摘要") String snapshotHash,
            @Schema(description = "原有序引用摘要") String sourceInputHash,
            @Schema(description = "原读取器版本") String readerVersion,
            @Schema(description = "按顺序保留的范围和警告") List<SourceScopeVO> scopes) {
    }

    /** 读取范围不是版权、事实核验或输出形式限制。 */
    public record SourceScopeVO(
            @Schema(description = "来源顺序，从 0 开始") int ordinal,
            @Schema(description = "实际读取范围") CreativeSourceScopeEnum readableScope,
            @Schema(description = "实际缺口及中文说明") List<CreativeSourceSnapshotVO.WarningVO> warnings) {
    }

    /** 仅公开规则约束，不把连接器、连接策略或授权 scope 当作用户输入。 */
    public record PlatformVO(
            @Schema(description = "真实平台键") String platformKey,
            @Schema(description = "平台名称") String platformName,
            @Schema(description = "原平台控制版本，十进制字符串") String platformVersion,
            @Schema(description = "明确或唯一匹配的场景键") String sceneKey,
            @Schema(description = "场景名称") String sceneName,
            @Schema(description = "原场景控制版本，十进制字符串") String sceneVersion,
            @Schema(description = "场景表现子型，可空") String presentationSubtype,
            @Schema(description = "原规则 ID，十进制字符串") String ruleBundleId,
            @Schema(description = "规则业务版本号") int ruleVersionNo,
            @Schema(description = "完整规则摘要") String ruleHash,
            @Schema(description = "平台字段的受限 JSON Schema；按结构显示，不执行脚本") JsonNode fieldsSchema,
            @Schema(description = "平台字段说明，不代表已经补齐") List<FieldVO> fields,
            @Schema(description = "媒体规格，不代表图文首稿已经产出媒体") List<MediaRuleVO> mediaRules) {
        private static PlatformVO from(CreativeFrozenInputDTO.PlatformSnapshot platform) {
            if (platform == null) {
                return null;
            }
            var spec = platform.spec();
            return new PlatformVO(platform.platformKey(), platform.platformName(), id(platform.platformVersion()),
                    platform.sceneKey(), platform.sceneName(), id(platform.sceneVersion()), platform.presentationSubtype(),
                    id(platform.ruleBundleId()), platform.ruleVersionNo(), platform.ruleHash(), spec.fieldsSchema(),
                    spec.fields().stream().map(field -> new FieldVO(field.key(), field.label(), field.source(),
                            field.userConfirmationRequired())).toList(),
                    spec.mediaRules().stream().map(media -> new MediaRuleVO(media.role(), media.mimeTypes(), media.minCount(),
                            media.maxCount(), id(media.maxBytes()), media.minWidthPx(), media.maxWidthPx(),
                            media.minHeightPx(), media.maxHeightPx())).toList());
        }
    }

    /** 平台事实声明仍需后续最终发布确认，不随输入冻结自动确认。 */
    public record FieldVO(
            @Schema(description = "规则字段键") String key,
            @Schema(description = "显示名称") String label,
            @Schema(description = "content/account/material/user") PlatformFieldSourceEnum source,
            @Schema(description = "是否需要用户确认声明") boolean userConfirmationRequired) {
    }

    /** 原规则媒体边界，未知上限保持 null，不擅自补平台默认。 */
    public record MediaRuleVO(
            @Schema(description = "媒体角色") String role,
            @Schema(description = "实际 MIME 白名单") List<String> mimeTypes,
            @Schema(description = "最少数量") int minCount,
            @Schema(description = "最多数量") int maxCount,
            @Schema(description = "单文件最大字节数，十进制字符串，可空") String maxBytes,
            @Schema(description = "最小宽度，像素，可空") Integer minWidthPx,
            @Schema(description = "最大宽度，像素，可空") Integer maxWidthPx,
            @Schema(description = "最小高度，像素，可空") Integer minHeightPx,
            @Schema(description = "最大高度，像素，可空") Integer maxHeightPx) {
    }

    /** 步骤摘要用于核对原条件，不是可在 HTTP 上独立提交的执行步骤。 */
    public record TextStepVO(
            @Schema(description = "稳定步骤键") String stepKey,
            @Schema(description = "Prompt 语义版本，不返回原 Prompt") String promptVersion,
            @Schema(description = "生成输出契约版本") String outputContract,
            @Schema(description = "原步骤 inputHash") String inputHash,
            @Schema(description = "单步骤最高额度，十进制字符串") String maximumQuotaUnits,
            @Schema(description = "原模型条件摘要，不表示当前仍可调用") ModelVO model) {
        private static TextStepVO from(CreativeFrozenInputDTO.TextStep step) {
            var workspace = step.workspaceInvocation();
            if (workspace != null) {
                var model = workspace.model();
                return new TextStepVO(step.stepKey(), step.promptVersion(), step.outputContract(),
                        cn.hutool.crypto.digest.DigestUtil.sha256Hex(com.pip.studio.common.util.JsonPayloads.toJsonString(workspace)),
                        null, new ModelVO(CreationModelSourceEnum.WORKSPACE, id(model.configurationId()),
                            id(model.configurationVersion()), model.configurationHash(), model.name(), model.role(), model.protocol(),
                            model.model(), 200000, workspace.maxOutputTokens(), workspace.timeoutSeconds(), model.dataHandlingNotice(), null));
            }
            var policy = step.policy();
            var spec = policy.spec();
            return new TextStepVO(step.stepKey(), step.promptVersion(), step.outputContract(), step.quote().inputHash(),
                    step.quote().maximumQuotaUnits().toPlainString(), new ModelVO(CreationModelSourceEnum.MANAGED,
                        id(policy.id()), id(policy.version()), policy.configurationHash(), policy.name(), policy.role(),
                        policy.protocol(), spec.model(), spec.maxInputCharacters(), spec.maxOutputTokens(),
                        spec.timeoutSeconds(), spec.dataHandlingNotice(), spec.textPrice()));
        }
    }

    /** 单张图片步骤只暴露模型条件和报价，不暴露完整 Prompt。 */
    public record ImageStepVO(
            @Schema(description = "稳定步骤键") String stepKey,
            @Schema(description = "Prompt 语义版本") String promptVersion,
            @Schema(description = "原图片资产输出契约") String outputContract,
            @Schema(description = "原步骤输入摘要") String inputHash,
            @Schema(description = "目标图片 WxH") String size,
            @Schema(description = "本张最大额度，十进制字符串") String maximumQuotaUnits,
            @Schema(description = "原图片模型条件") ImageModelVO model) {
        private static ImageStepVO from(CreativeFrozenInputDTO.ImageStep step) {
            var policy = step.policy();
            var spec = policy.spec();
            return new ImageStepVO(step.stepKey(), step.promptVersion(), step.outputContract(),
                    step.quote().inputHash(), step.invocation().size(), step.quote().maximumQuotaUnits().toPlainString(),
                    new ImageModelVO(CreationModelSourceEnum.MANAGED, id(policy.id()), id(policy.version()),
                            policy.configurationHash(), policy.name(), policy.role(), policy.protocol(), spec.model(),
                            spec.maxInputCharacters(), spec.timeoutSeconds(), spec.dataHandlingNotice(), spec.imagePrice()));
        }
    }

    /** 图片冻结时的无秘密模型值，不代表当前端点或预算仍可用。 */
    public record ImageModelVO(
            @Schema(description = "本批为 managed") CreationModelSourceEnum source,
            @Schema(description = "原图片策略 ID") String configurationId,
            @Schema(description = "原控制版本") String configurationVersion,
            @Schema(description = "不可变条件摘要") String configurationHash,
            @Schema(description = "展示名") String name,
            @Schema(description = "图片模型角色") CreationModelRoleEnum role,
            @Schema(description = "已支持的图片协议") ModelConnectionProtocolEnum protocol,
            @Schema(description = "原模型名") String model,
            @Schema(description = "原输入字符上限") int maxInputCharacters,
            @Schema(description = "原超时秒数") int timeoutSeconds,
            @Schema(description = "数据处理说明") String dataHandlingNotice,
            @Schema(description = "内部固定单图价格") ImageModelPriceSpecDTO imagePrice) {
    }

    /** 无秘密模型值，恢复仍需复查当前控制与执行预算。 */
    public record ModelVO(
            @Schema(description = "明确来源，本批为 managed") CreationModelSourceEnum source,
            @Schema(description = "原策略 ID，十进制字符串") String configurationId,
            @Schema(description = "冻结时观测的控制版本，十进制字符串") String configurationVersion,
            @Schema(description = "原不可变条件摘要") String configurationHash,
            @Schema(description = "原展示名称") String name,
            @Schema(description = "模型角色") CreationModelRoleEnum role,
            @Schema(description = "受控调用协议") ModelConnectionProtocolEnum protocol,
            @Schema(description = "原模型名称") String model,
            @Schema(description = "原输入字符上限，不是 token") int maxInputCharacters,
            @Schema(description = "原输出 token 上限") int maxOutputTokens,
            @Schema(description = "原超时上限，秒") int timeoutSeconds,
            @Schema(description = "管理员登记的数据处理说明，不是平台保证") String dataHandlingNotice,
            @Schema(description = "原额度计价条件，不是供应商货币账单") TextModelPriceSpecDTO textPrice) {
    }
}
