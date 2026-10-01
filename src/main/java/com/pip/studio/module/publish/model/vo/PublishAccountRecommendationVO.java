package com.pip.studio.module.publish.model.vo;

import com.pip.studio.module.account.model.dto.PlatformAccountSummaryDTO;
import com.pip.studio.module.publish.model.dto.PublishCapabilityDetailDTO;

import java.util.List;

/** 冻结成品的只读账号建议，不是选择、授权或投递凭证。 */
public record PublishAccountRecommendationVO(String accountId, String platformKey, String platformName,
        String accountName, String audienceSummary, String sceneKey, String sceneName,
        boolean needsAttention, List<String> reasons, List<String> blockers) {
    /** 从同一空间的画像摘要和实时场景检查生成展示字段，不暴露凭据与正文。 */
    public static PublishAccountRecommendationVO from(PlatformAccountSummaryDTO account,
            PublishCapabilityDetailDTO.SceneDTO scene, List<String> reasons) {
        return new PublishAccountRecommendationVO(String.valueOf(account.id()), account.platformKey(),
                account.platformName(), account.name(), account.audienceSummary(), scene.scene().sceneKey(),
                scene.scene().name(), !scene.submit().blockedReasons().isEmpty(), reasons,
                scene.submit().blockedReasons().stream().map(value -> value.getDesc()).toList());
    }
}
