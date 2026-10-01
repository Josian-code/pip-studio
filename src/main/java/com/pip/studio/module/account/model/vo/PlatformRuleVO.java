package com.pip.studio.module.account.model.vo;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRuleRefDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** 后台规则编辑响应；spec 是经过固定版本结构校验的 JSON，不是任意执行配置。 */
public record PlatformRuleVO(
        @Schema(description = "规则 ID，十进制字符串") String ruleBundleId,
        @Schema(description = "所属稳定场景") String sceneKey,
        @Schema(description = "规则业务版本号") int versionNo,
        @Schema(description = "CAS 版本，十进制字符串") String version,
        @Schema(description = "生命周期状态") String status,
        @Schema(description = "规范化规则 SHA-256") String ruleHash,
        @Schema(description = "带 schemaVersion 的受限规则结构", implementation = PlatformRuleSpecDTO.class) JsonNode spec
) {
    /** 转换已校验的规则快照，不暴露 Entity。 */
    public static PlatformRuleVO from(PlatformSceneRuleRefDTO ref) {
        return new PlatformRuleVO(String.valueOf(ref.ruleBundleId()), ref.sceneKey(), ref.versionNo(),
                String.valueOf(ref.version()), ref.status(), ref.ruleHash(), JsonPayloads.toJsonNode(ref.spec()));
    }
}
