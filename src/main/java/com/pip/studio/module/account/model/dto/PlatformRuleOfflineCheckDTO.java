package com.pip.studio.module.account.model.dto;

import java.util.List;

/** 本实例无副作用检查快照；通过也不是规则验证证据或实际投递资格。 */
public record PlatformRuleOfflineCheckDTO(
        Long ruleBundleId, Long sceneVersion, Long ruleVersion, String ruleHash,
        boolean passed, boolean platformIdentitySupported, Integer adapterVersion,
        List<String> missingCapabilities, boolean mediaChecked, boolean projectionChecked, List<Sample> samples
) {
    /** 样例检查只返回名称和布尔值，不泄露字段或媒体元数据。 */
    public record Sample(String name, boolean expectedAccepted, boolean accepted,
            Boolean expectedMediaAccepted, Boolean mediaAccepted) {}
}
