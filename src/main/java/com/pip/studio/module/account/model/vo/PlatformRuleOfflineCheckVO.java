package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformRuleOfflineCheckDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** 离线字段样例与当前实例适配器声明的检查结果，不授予 validated/active 状态。 */
public record PlatformRuleOfflineCheckVO(
        @Schema(description = "受检查的规则 ID，十进制字符串") String ruleBundleId,
        @Schema(description = "场景 CAS，十进制字符串") String sceneVersion,
        @Schema(description = "规则 CAS，十进制字符串") String ruleVersion,
        @Schema(description = "规则规范摘要") String ruleHash,
        @Schema(description = "样例均符合预期且本实例声明无缺口；不证明真实账号或平台可用") boolean passed,
        @Schema(description = "连接器明确认可平台身份") boolean platformIdentitySupported,
        @Schema(description = "本 API 实例的适配器版本，未部署为空") Integer adapterVersion,
        @Schema(description = "声明的静态能力缺口代码") List<String> missingCapabilities,
        @Schema(description = "是否逐例执行合成图片元数据检查；false 表示仅检查字段") boolean mediaChecked,
        @Schema(description = "是否执行当前实例的合成平台投影门禁") boolean projectionChecked,
        @Schema(description = "不含样例字段原文的逐例结果") List<Sample> samples
) {
    /** 将 Owner 的只读结论转为 HTTP 响应。 */
    public static PlatformRuleOfflineCheckVO from(PlatformRuleOfflineCheckDTO value) {
        return new PlatformRuleOfflineCheckVO(String.valueOf(value.ruleBundleId()),
                String.valueOf(value.sceneVersion()), String.valueOf(value.ruleVersion()), value.ruleHash(),
                value.passed(), value.platformIdentitySupported(), value.adapterVersion(),
                value.missingCapabilities(), value.mediaChecked(), value.projectionChecked(), value.samples().stream()
                        .map(sample -> new Sample(sample.name(), sample.expectedAccepted(), sample.accepted(),
                                sample.expectedMediaAccepted(), sample.mediaAccepted()))
                        .toList());
    }

    /** expectedAccepted 与 accepted 不同表示当前样例没有达到预期。 */
    public record Sample(
            @Schema(description = "合成样例名称；持久化记录仅保存编号") String name,
            @Schema(description = "预期 Schema 是否接受") boolean expectedAccepted,
            @Schema(description = "实际 Schema 是否接受") boolean accepted,
            @Schema(description = "预期媒体元数据是否符合规格；未提供则为空") Boolean expectedMediaAccepted,
            @Schema(description = "实际媒体元数据是否符合规格；未提供则为空") Boolean mediaAccepted
    ) {}
}
