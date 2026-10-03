package com.pip.studio.module.publish.model.vo;

import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.PublishCapabilityReasonEnum;
import com.pip.studio.common.enums.PublishCapabilityStatusEnum;
import com.pip.studio.module.content.model.dto.ContentBodyCapabilityRefDTO;
import com.pip.studio.module.content.model.dto.ContentCreationCapabilityDTO;
import com.pip.studio.module.account.model.dto.PlatformMediaPolicyDTO;
import com.pip.studio.module.publish.model.dto.PublishCapabilityDetailDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;

/** 能力查询 HTTP 契约；ID/CAS 均为十进制字符串，不带秘密或原始规则。 */
public record PublishCapabilityDetailVO(
        @Schema(description = "明确空间 ID") String workspaceId,
        @Schema(description = "明确账号 ID") String accountId,
        @Schema(description = "真实发布平台键") String platformKey,
        @Schema(description = "目录 CAS 版本，目录不存在时为空") String platformVersion,
        @Schema(description = "账号 CAS 版本") String accountVersion,
        @Schema(description = "身份业务版本") int identityVersion,
        @Schema(description = "授权业务版本") int authVersion,
        @Schema(description = "凭据存储 CAS 版本，未配置时为空") String credentialVersion,
        @Schema(description = "本次查询时间，UTC；此响应不得作为执行授权") Instant evaluatedAt,
        @Schema(description = "目录缺口，没有场景时也可展示") List<ReasonVO> directoryBlockers,
        @Schema(description = "可变正文的归属和版本，不是冻结或成品校验结果") ContentRefVO content,
        @Schema(description = "与来源类型无关的四形式本地生产条件") List<CreationFormVO> creationForms,
        @Schema(description = "本页真实场景；不组合形式与通道") List<SceneVO> records,
        @Schema(description = "符合查询条件的场景总数") long totalCount) {

    /** 转换无秘密 DTO；保留空版本为 null，不产生字符串 null。 */
    public static PublishCapabilityDetailVO from(PublishCapabilityDetailDTO value) {
        return new PublishCapabilityDetailVO(id(value.workspaceId()), id(value.accountId()), value.platformKey(),
                id(value.platformVersion()), id(value.accountVersion()), value.identityVersion(), value.authVersion(),
                id(value.credentialVersion()), value.evaluatedAt(), reasons(value.directoryBlockers()),
                ContentRefVO.from(value.content()), value.creationForms().stream().map(CreationFormVO::from).toList(),
                value.records().stream().map(SceneVO::from).toList(), value.totalCount());
    }

    /** 中文文案只用于展示，流程判断使用稳定 code。 */
    public record ReasonVO(
            @Schema(description = "稳定缺口代码") String code,
            @Schema(description = "缺口中文说明，不含平台原始错误或秘密") String message) {
    }

    /** 每阶段独立表达阻断和待完成条件。 */
    public record CheckVO(
            @Schema(description = "ready/conditional/blocked；ready 仅代表本地前置检查") PublishCapabilityStatusEnum status,
            @Schema(description = "确定的阻断原因") List<ReasonVO> blockedReasons,
            @Schema(description = "尚待完成或核实的条件") List<ReasonVO> conditions) {
        private static CheckVO from(PublishCapabilityDetailDTO.CheckDTO value) {
            return new CheckVO(value.status(), reasons(value.blockedReasons()), reasons(value.conditions()));
        }
    }

    /** 本地生产配置检查；模型配额、输入检查及外部服务状态仍在生成时核实。 */
    public record CreationFormVO(
            @Schema(description = "目标形式 article/image/video/audio，不是来源类型") CreationContentTypeEnum contentType,
            @Schema(description = "是否已有生产实现；视频/音频为 false") boolean productionImplemented,
            @Schema(description = "当前成员能创作且已有必要模型配置，不保证模型调用成功") boolean canCreate,
            @Schema(description = "创作缺口") List<ReasonVO> blockedReasons) {
        private static CreationFormVO from(ContentCreationCapabilityDTO value) {
            return new CreationFormVO(value.contentType(), value.productionImplemented(), value.canCreate(),
                    reasons(value.blockedReasons()));
        }
    }

    /** 当前可变正文版本引用；不包含文章或素材内容。 */
    public record ContentRefVO(
            @Schema(description = "作品 ID") String contentItemId,
            @Schema(description = "正文 ID") String contentBodyId,
            @Schema(description = "规范化内容形式；未知历史值不推断成图文") String contentType,
            @Schema(description = "作品 CAS 版本") String itemVersion,
            @Schema(description = "正文 CAS 版本") String bodyVersion,
            @Schema(description = "正文业务版本，可空") Integer versionNo) {
        private static ContentRefVO from(ContentBodyCapabilityRefDTO value) {
            return value == null ? null : new ContentRefVO(id(value.contentItemId()), id(value.contentBodyId()),
                    value.contentType(), id(value.itemVersion()), id(value.bodyVersion()), value.versionNo());
        }
    }

    /** 当前 API 实例的代码摘要；worker 状态另由 submit.conditions 表达。 */
    public record AdapterVO(
            @Schema(description = "当前实例适配器键") String adapterKey,
            @Schema(description = "当前实例契约版本") int version,
            @Schema(description = "是否接入版本化平台准备") boolean preparationIntegrated,
            @Schema(description = "是否接入冻结包执行") boolean submissionIntegrated,
            @Schema(description = "是否接入标准 HTML 正文的完整冻结审阅") boolean articleHtmlPreviewSupported,
            @Schema(description = "是否实现平台结果查询") boolean resultQuerySupported,
            @Schema(description = "是否使用供应商投递幂等") boolean providerIdempotencySupported,
            @Schema(description = "是否实现平台侧撤回") boolean revokeSupported) {
        private static AdapterVO from(PublishCapabilityDetailDTO.AdapterDTO value) {
            return value == null ? null : new AdapterVO(value.adapterKey(), value.version(),
                    value.preparationIntegrated(), value.submissionIntegrated(), value.articleHtmlPreviewSupported(),
                    value.resultQuerySupported(),
                    value.providerIdempotencySupported(), value.revokeSupported());
        }
    }

    /** 场景是目录的真实组合，三类可用性不能合并成一个 supported。 */
    public record SceneVO(
            @Schema(description = "真实场景稳定键") String sceneKey,
            @Schema(description = "场景中文名称") String name,
            @Schema(description = "成品形式") String contentType,
            @Schema(description = "表现子型，可空") String presentationSubtype,
            @Schema(description = "实际交付通道 serverApi/clientHandoff/export") String deliveryMode,
            @Schema(description = "实际动作 saveDraft/submit/handoff/export") String deliveryAction,
            @Schema(description = "动作同步成功能证明的事实，不推断已公开") String successMeaning,
            @Schema(description = "当前场景是否停用") boolean disabled,
            @Schema(description = "场景 CAS 版本") String sceneVersion,
            @Schema(description = "目录指向的规则 ID，可空；是否有效见阶段判断") String ruleBundleId,
            @Schema(description = "规则业务版本，可空") Integer ruleVersionNo,
            @Schema(description = "规范化规则摘要，可空") String ruleHash,
            @Schema(description = "规则要求的适配器键，不代表已部署") String ruleAdapterKey,
            @Schema(description = "当前实例匹配的代码能力，可空") AdapterVO adapter,
            @Schema(description = "当前规则生效的媒体策略摘要") List<MediaPolicyVO> mediaPolicies,
            @Schema(description = "当前成员及本地生成配置允许创作，不要求账号已授权") boolean canCreate,
            @Schema(description = "全部本地准备检查通过；conditional 时为 false") boolean canPrepare,
            @Schema(description = "全部提交条件通过；未冻结确认包时为 false，不是发送授权") boolean canSubmit,
            @Schema(description = "创作检查") CheckVO create,
            @Schema(description = "平台准备检查") CheckVO prepare,
            @Schema(description = "平台提交检查") CheckVO submit) {
        private static SceneVO from(PublishCapabilityDetailDTO.SceneDTO value) {
            var scene = value.scene();
            return new SceneVO(scene.sceneKey(), scene.name(), scene.contentType(), scene.presentationSubtype(),
                    scene.deliveryMode(), scene.deliveryAction(), scene.successMeaning(), scene.disabled(),
                    id(scene.version()), id(scene.currentRuleBundleId()), value.ruleVersionNo(), value.ruleHash(),
                    value.ruleAdapterKey(), AdapterVO.from(value.adapter()),
                    value.mediaPolicies().stream().map(MediaPolicyVO::from).toList(),
                    value.create().status() == PublishCapabilityStatusEnum.READY,
                    value.prepare().status() == PublishCapabilityStatusEnum.READY,
                    value.submit().status() == PublishCapabilityStatusEnum.READY,
                    CheckVO.from(value.create()), CheckVO.from(value.prepare()), CheckVO.from(value.submit()));
        }
    }

    /** 平台媒体限制的无秘密结构化摘要；硬校验仍在发布包准备阶段执行。 */
    public record MediaPolicyVO(
            String role, String mimeTypesJson, String containerTypesJson, String codecsJson,
            Integer minCount, Integer maxCount, Long maxBytes,
            Integer minWidthPx, Integer maxWidthPx, Integer minHeightPx, Integer maxHeightPx,
            Long minDurationMs, Long maxDurationMs, Integer minBitrateKbps, Integer maxBitrateKbps,
            String acquisitionMode, String processingPolicyJson, String rightsPolicyJson) {
        private static MediaPolicyVO from(PlatformMediaPolicyDTO value) {
            return new MediaPolicyVO(value.role(), value.mimeTypesJson(), value.containerTypesJson(),
                    value.codecsJson(), value.minCount(), value.maxCount(), value.maxBytes(),
                    value.minWidthPx(), value.maxWidthPx(), value.minHeightPx(), value.maxHeightPx(),
                    value.minDurationMs(), value.maxDurationMs(), value.minBitrateKbps(),
                    value.maxBitrateKbps(), value.acquisitionMode(), value.processingPolicyJson(),
                    value.rightsPolicyJson());
        }
    }

    private static List<ReasonVO> reasons(List<PublishCapabilityReasonEnum> values) {
        return values.stream().map(value -> new ReasonVO(value.getValue(), value.getDesc())).toList();
    }

    private static String id(Long value) {
        return value == null ? null : value.toString();
    }
}
