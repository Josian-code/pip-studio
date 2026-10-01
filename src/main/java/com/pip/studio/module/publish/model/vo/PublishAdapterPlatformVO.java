package com.pip.studio.module.publish.model.vo;

import com.pip.studio.module.publish.model.dto.PublishAdapterPlatformDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** 一个平台的代码组合；不输出共享连接器所有平台身份或任意执行地址。 */
public record PublishAdapterPlatformVO(
        @Schema(description = "明确连接器键") String adapterKey,
        @Schema(description = "当前 API 实例的代码版本，不是整个 Worker 集群的证明") int version,
        @Schema(description = "明确查询的真实平台") String platformKey,
        @Schema(description = "此连接器是否认可该平台；不表示已授权或可发布") boolean platformIdentitySupported,
        @Schema(description = "仅该平台的精确交付组合，最多 128 项") List<CombinationVO> combinations,
        @Schema(description = "代码已实现结果查询，不等于当前可查询平台") boolean resultQuerySupported,
        @Schema(description = "代码声明已利用供应商幂等") boolean providerIdempotencySupported,
        @Schema(description = "代码已实现平台侧撤回") boolean revokeSupported
) {
    /** 集合均为声明白名单，空集合不表示无限制；字段和媒体的细限额仍由规则提供。 */
    public record CombinationVO(
            @Schema(description = "目标成品形式") String contentType,
            @Schema(description = "可空表现子型") String presentationSubtype,
            @Schema(description = "交付通道") String deliveryMode,
            @Schema(description = "交付动作") String deliveryAction,
            @Schema(description = "动作成功能够证明的事实") String successMeaning,
            @Schema(description = "已实现连接策略键") List<String> connectionStrategyKeys,
            @Schema(description = "内部字段键与受支持 JSON 类型") Map<String, String> fields,
            @Schema(description = "媒体角色对应受支持的 MIME 白名单") Map<String, List<String>> mediaRoles,
            @Schema(description = "样式策略键与已实现版本") Map<String, List<Integer>> stylePolicies,
            @Schema(description = "是否实现版本化准备链路") boolean versionedPreparationSupported,
            @Schema(description = "是否实现冻结发布包投递链路") boolean frozenSubmissionSupported,
            @Schema(description = "fixed 固定身份，configured 需规则受控绑定，不代表已认可查询的平台") String identityMode,
            @Schema(description = "configured 已部署协议族；fixed 可空") String protocolKey,
            @Schema(description = "configured 最低精确协议版本；fixed 为 0") int minProtocolContractVersion,
            @Schema(description = "configured 最高精确协议版本；fixed 为 0") int maxProtocolContractVersion
    ) {}

    /** 只投影当前平台组合，不误发共用连接器的完整身份白名单。 */
    public static PublishAdapterPlatformVO from(PublishAdapterPlatformDTO value) {
        return new PublishAdapterPlatformVO(value.adapterKey(), value.version(), value.platformKey(),
                value.platformIdentitySupported(), value.combinations().stream().map(combination -> new CombinationVO(
                        combination.contentType().getValue(), combination.presentationSubtype(),
                        combination.deliveryMode().getValue(), combination.deliveryAction().getValue(),
                        combination.deliveryAction().getSuccessMeaning(),
                        combination.connectionStrategyKeys().stream().sorted().toList(), new TreeMap<>(combination.fields()),
                        combination.mediaRoles().entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey,
                                entry -> entry.getValue().stream().sorted().toList(), (first, ignored) -> first, TreeMap::new)),
                        combination.stylePolicies().entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey,
                                entry -> entry.getValue().stream().sorted().toList(), (first, ignored) -> first, TreeMap::new)),
                        combination.versionedPreparationSupported(), combination.frozenSubmissionSupported(),
                        combination.identityMode().getValue(), combination.protocolKey(),
                        combination.minProtocolContractVersion(), combination.maxProtocolContractVersion())).toList(),
                value.resultQuerySupported(), value.providerIdempotencySupported(), value.revokeSupported());
    }
}
