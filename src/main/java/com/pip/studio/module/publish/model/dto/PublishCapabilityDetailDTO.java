package com.pip.studio.module.publish.model.dto;

import com.pip.studio.common.enums.PublishCapabilityReasonEnum;
import com.pip.studio.common.enums.PublishCapabilityStatusEnum;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.model.dto.PlatformMediaPolicyDTO;
import com.pip.studio.module.content.model.dto.ContentBodyCapabilityRefDTO;
import com.pip.studio.module.content.model.dto.ContentCreationCapabilityDTO;

import java.time.Instant;
import java.util.List;

/**
 * 一个明确账号的实时只读能力分页；不冻结任何资源，不是执行授权凭证。
 *
 * @param workspaceId 空间 ID
 * @param accountId 明确账号 ID
 * @param platformKey 真实平台稳定键
 * @param platformVersion 目录版本，目录缺失时为空
 * @param accountVersion 账号行版本
 * @param identityVersion 身份版本
 * @param authVersion 授权版本
 * @param credentialVersion 存储版本，可空
 * @param evaluatedAt 本次读取时间，UTC
 * @param directoryBlockers 目录级缺口；没有场景时也能给出原因
 * @param content 当前正文引用，可空，不是冻结成品
 * @param creationForms 与平台授权无关的四形式本地生产条件
 * @param records 数据库分页中的真实场景，不组合伪场景
 * @param totalCount 场景总数
 */
public record PublishCapabilityDetailDTO(Long workspaceId, Long accountId, String platformKey, Long platformVersion,
        Long accountVersion, int identityVersion, int authVersion, Long credentialVersion, Instant evaluatedAt,
        List<PublishCapabilityReasonEnum> directoryBlockers, ContentBodyCapabilityRefDTO content,
        List<ContentCreationCapabilityDTO> creationForms, List<SceneDTO> records, long totalCount) {

    /**
     * 真实场景及其分阶段判断；未选成品时 prepare 只能是 conditional 或 blocked。
     *
     * @param scene 目录场景
     * @param ruleVersionNo 指向的规则业务版本，可空
     * @param ruleHash 指向的规则摘要，可空
     * @param ruleAdapterKey 规则要求的适配器，可空，不等于已部署
     * @param adapter 当前 API 实例匹配到的能力摘要，可空
     * @param create 本地创作配置条件
     * @param prepare 版本化平台准备条件，不要求先获得账号发送授权
     * @param submit 外部投递条件，不以创作权限代替发布权限
     */
    public record SceneDTO(PlatformSceneRefDTO scene, Integer ruleVersionNo, String ruleHash, String ruleAdapterKey,
            AdapterDTO adapter, List<PlatformMediaPolicyDTO> mediaPolicies,
            CheckDTO create, CheckDTO prepare, CheckDTO submit) {
        public SceneDTO(PlatformSceneRefDTO scene, Integer ruleVersionNo, String ruleHash, String ruleAdapterKey,
                AdapterDTO adapter, CheckDTO create, CheckDTO prepare, CheckDTO submit) {
            this(scene, ruleVersionNo, ruleHash, ruleAdapterKey, adapter, List.of(), create, prepare, submit);
        }
    }

    /**
     * 分开表达阻断与待完成条件，空 blockers 不等于已检查成品。
     *
     * @param status ready/conditional/blocked
     * @param blockedReasons 已知缺口
     * @param conditions 待完成的成品、确认等检查，不是永久不支持
     */
    public record CheckDTO(PublishCapabilityStatusEnum status, List<PublishCapabilityReasonEnum> blockedReasons,
            List<PublishCapabilityReasonEnum> conditions) {
        /** 根据实际检查结果派生状态，不让调用者单独设置与缺口矛盾的状态。 */
        public static CheckDTO of(List<PublishCapabilityReasonEnum> blockers,
                List<PublishCapabilityReasonEnum> pending) {
            return new CheckDTO(!blockers.isEmpty() ? PublishCapabilityStatusEnum.BLOCKED
                    : pending.isEmpty() ? PublishCapabilityStatusEnum.READY : PublishCapabilityStatusEnum.CONDITIONAL,
                    blockers.stream().distinct().toList(), pending.stream().distinct().toList());
        }
    }

    /**
     * 本地代码摘要，不能据此推断整个部署集群都能执行。
     *
     * @param adapterKey 当前实例适配器键
     * @param version 当前实例契约版本
     * @param preparationIntegrated 是否接入版本化准备
     * @param submissionIntegrated 是否接入冻结包执行
     * @param articleHtmlPreviewSupported 是否已接入标准 HTML 正文的冻结审阅
     * @param resultQuerySupported 是否实现平台结果查询
     * @param providerIdempotencySupported 是否使用供应商幂等
     * @param revokeSupported 是否实现平台撤回
     */
    public record AdapterDTO(String adapterKey, int version, boolean preparationIntegrated,
            boolean submissionIntegrated, boolean articleHtmlPreviewSupported, boolean resultQuerySupported,
            boolean providerIdempotencySupported, boolean revokeSupported) {
    }
}
