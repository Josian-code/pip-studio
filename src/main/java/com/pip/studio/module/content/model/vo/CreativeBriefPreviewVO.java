package com.pip.studio.module.content.model.vo;

import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.CreationEntryEnum;
import com.pip.studio.common.enums.CreationMethodEnum;
import com.pip.studio.common.enums.CreationModeEnum;
import com.pip.studio.common.enums.CreationSourceKindEnum;
import com.pip.studio.common.enums.CreativeSourceRoleEnum;
import com.pip.studio.common.enums.CreativeBriefIssueEnum;
import com.pip.studio.common.enums.ReplicaMethodModeEnum;
import com.pip.studio.common.enums.CreativeRequirementFieldEnum;
import com.pip.studio.common.enums.CreativeRequirementOriginEnum;
import com.pip.studio.module.account.model.dto.AccountProfileSnapshotDTO;
import com.pip.studio.module.account.model.dto.AccountProfileSpecDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefInputDTO;
import com.pip.studio.module.content.model.dto.CreativeFactDecisionDTO;
import com.pip.studio.module.content.model.dto.CreativeReplicaMethodDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefPreviewDTO;
import com.pip.studio.module.content.model.dto.CreativeRequirementMergeDTO;
import com.pip.studio.module.content.model.dto.CreativeRequirementsDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceInputDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 草稿解释 HTTP 契约；所有 bigint ID 使用十进制字符串。 */
public record CreativeBriefPreviewVO(
        @Schema(description = "规范化输入") InputVO input,
        @Schema(description = "本次采用的账号画像；不是当前最新画像，通用模式为空") ProfileVO accountProfile,
        @Schema(description = "有效条件与合并来源") RequirementsVO requirements,
        @Schema(description = "本地校验及待接入的能力缺口") List<IssueVO> issues,
        @Schema(description = "仅本地必填/字面检查通过") boolean inputComplete,
        @Schema(description = "草稿预览不是生成许可，此处为 false；需冻结输入并走生成准备/启动") boolean generationReady) {

    /** 从业务解释转换 HTTP 值，不查询、不写入、不返回凭据。 */
    public static CreativeBriefPreviewVO from(CreativeBriefPreviewDTO dto) {
        return new CreativeBriefPreviewVO(InputVO.from(dto.input()), ProfileVO.from(dto.accountProfile()),
                RequirementsVO.from(dto.requirements()), dto.issues().stream().map(IssueVO::from).toList(), dto.inputComplete(),
                dto.generationReady());
    }

    private static String id(Long value) {
        return value == null ? null : value.toString();
    }

    /** 输入回显，不接受此结构作为执行授权。 */
    public record InputVO(
            @Schema(description = "产品入口") CreationEntryEnum entry,
            @Schema(description = "创作模式") CreationModeEnum creationMode,
            @Schema(description = "创作方式，未选为空") CreationMethodEnum creationMethod,
            @Schema(description = "目标内容形式，未选为空") CreationContentTypeEnum contentType,
            @Schema(description = "表现子型，可空") String presentationSubtype,
            @Schema(description = "账号 ID，十进制字符串，可空") String accountId,
            @Schema(description = "平台场景，可空") String sceneKey,
            @Schema(description = "本次创作意图") String intent,
            @Schema(description = "用户临时要求；null 软偏好表示继承") CreativeRequirementsDTO requirements,
            @Schema(description = "来源引用，不代表读取完成或使用权证据") List<SourceVO> sources,
            @Schema(description = "针对来源事实冲突的用户明确决策；不等于事实真实性证明")
            List<FactDecisionVO> factDecisions,
            @Schema(description = "服务端确认的用户方法或跳过状态；不表示 AI 分析") ReplicaMethodVO replicaMethod) {
        /** 转换草稿或冻结输入，不读取当前默认值。 */
        public static InputVO from(CreativeBriefInputDTO input) {
            return new InputVO(input.entry(), input.creationMode(), input.creationMethod(), input.contentType(),
                    input.presentationSubtype(), id(input.accountId()), input.sceneKey(), input.intent(), input.requirements(),
                    input.sources().stream().map(SourceVO::from).toList(),
                    input.factDecisions().stream().map(FactDecisionVO::from).toList(),
                    ReplicaMethodVO.from(input.replicaMethod()));
        }
    }

    /** 来源冲突处理回显；仅表达用户选择或说明，不表达事实被系统核实。 */
    public record FactDecisionVO(
            String conflictKey,
            Integer selectedSourceOrdinal,
            String resolutionNote,
            String sourceSnapshotId,
            String sourceSnapshotHash,
            String briefVersion) {
        private static FactDecisionVO from(CreativeFactDecisionDTO decision) {
            return new FactDecisionVO(decision.conflictKey(), decision.selectedSourceOrdinal(),
                    decision.resolutionNote(), id(decision.sourceSnapshotId()),
                    decision.sourceSnapshotHash(), id(decision.briefVersion()));
        }
    }

    /** 采用回显保留 bigint 精度和来源绑定，不作为新一轮写请求的授权。 */
    public record ReplicaMethodVO(ReplicaMethodModeEnum mode, String method, String sourceSnapshotId,
            String sourceSnapshotHash, String contextHash,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
            String analysisCandidateId) {
        public static ReplicaMethodVO from(CreativeReplicaMethodDTO method) {
            return method == null ? null : new ReplicaMethodVO(method.mode(), method.method(),
                    id(method.sourceSnapshotId()), method.sourceSnapshotHash(), method.contextHash(),
                    id(method.analysisCandidateId()));
        }
    }

    /** 有序来源回显，不包含抓取正文或内部文件路径。 */
    public record SourceVO(
            @Schema(description = "引用种类") CreationSourceKindEnum kind,
            @Schema(description = "热点 ID，十进制字符串") String hotspotItemId,
            @Schema(description = "渠道条目 ID，十进制字符串") String channelItemId,
            @Schema(description = "素材 ID，十进制字符串") String materialAssetId,
            @Schema(description = "用户提供的原文链接，仅保存语法有效引用") String url,
            @Schema(description = "用户提供的文字，不是系统指令") String text,
            @Schema(description = "用户自定义标签") String label,
            @Schema(description = "用户选择或输入的方向，不是服务端采用证明") String direction,
            @Schema(description = "直接上传的空间对象 Key，与素材 ID 二选一") String materialStorageKey,
            @Schema(description = "原采用请求键，来源读取时按 Brief 核对") String adoptionRequestId,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
            @Schema(description = "用户指定的文字/上传资料用途，不表示事实核验或版权授权")
            CreativeSourceRoleEnum role) {
        /** 转换来源回显并保留 Long ID 精度。 */
        public static SourceVO from(CreativeSourceInputDTO source) {
            return new SourceVO(source.kind(), id(source.hotspotItemId()), id(source.channelItemId()),
                    id(source.materialAssetId()), source.url(), source.text(), source.label(), source.direction(),
                    source.materialStorageKey(), source.adoptionRequestId(), source.role());
        }
    }

    /** 已采用的无秘密画像，使用 account 的稳定画像值结构。 */
    public record ProfileVO(
            @Schema(description = "空间 ID，十进制字符串") String workspaceId,
            @Schema(description = "账号 ID，十进制字符串") String accountId,
            @Schema(description = "采用时身份版本") int identityVersion,
            @Schema(description = "采用时画像版本") int profileVersion,
            @Schema(description = "画像格式版本") int schemaVersion,
            @Schema(description = "画像来源，缺省为空") String source,
            @Schema(description = "长期画像值，不写回临时要求") AccountProfileSpecDTO profile,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
            @Schema(description = "采用时的平台建议默认值；历史快照缺省时不补当前默认")
            com.pip.studio.module.account.model.dto.AccountContentDefaultsDTO platformContentDefaults,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
            @Schema(description = "采用时的平台登记投放类型，不代表当前可发送") List<String> platformDeclaredContentTypes,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
            @Schema(description = "采用时的账号常用类型；null 继承，空数组无偏好") List<String> preferredContentTypes,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String platformKey) {
        /** 只转换明确保存的无秘密画像。 */
        public static ProfileVO from(AccountProfileSnapshotDTO profile) {
            return profile == null ? null : new ProfileVO(id(profile.workspaceId()), id(profile.accountId()),
                    profile.identityVersion(), profile.profileVersion(), profile.schemaVersion(), profile.source(), profile.profile(),
                    profile.platformContentDefaults(), profile.platformDeclaredContentTypes(), profile.preferredContentTypes(), profile.platformKey());
        }
    }

    /** 条件与来源，不包含未核实的平台默认值。 */
    public record RequirementsVO(
            @Schema(description = "合并后的有效要求；mustPreserve 是两侧各最多 100 条的并集，不再套用单侧输入上限")
            CreativeRequirementsDTO effective,
            @Schema(description = "字段来源") List<FieldOriginVO> origins,
            @Schema(description = "合并发现的结构/字面冲突") List<IssueVO> issues,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
            @Schema(description = "本次实际采用的账号媒介软偏好，不包含未来生产能力")
            AccountProfileSpecDTO.MediaPreferences mediaPreferences,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
            @Schema(description = "本次采用的创作默认；比例须按真实模型和平台规格解析")
            com.pip.studio.module.account.model.dto.AccountContentDefaultsDTO contentDefaults) {
        /** 保留原有效条件及来源，不重新合并历史版本。 */
        public static RequirementsVO from(CreativeRequirementMergeDTO merge) {
            return new RequirementsVO(merge.effective(), merge.origins().stream().map(origin ->
                    new FieldOriginVO(origin.field(), origin.origin(), origin.protectedValue())).toList(),
                    merge.issues().stream().map(IssueVO::from).toList(), merge.mediaPreferences(), merge.contentDefaults());
        }
    }

    /** 服务器计算的字段来源和保留规则。 */
    public record FieldOriginVO(
            @Schema(description = "条件字段") CreativeRequirementFieldEnum field,
            @Schema(description = "来源") CreativeRequirementOriginEnum origin,
            @Schema(description = "是否禁止静默覆盖；不代表平台硬约束已核实") boolean protectedValue) {
    }

    /** 稳定原因码与中文提示。 */
    public record IssueVO(
            @Schema(description = "原因码") CreativeBriefIssueEnum code,
            @Schema(description = "用户可读缺口说明") String message) {
        private static IssueVO from(CreativeBriefIssueEnum issue) {
            return new IssueVO(issue, issue.getDesc());
        }
    }
}
