package com.pip.studio.module.publish.model.vo;

/** 一条原事实的审阅结果；解除资格仅限安全封存的从未投递包。 */
public record LegacyPublishSourceVO(String recordKind, String recordId, String contentItemId,
        String accountId, String platformKey, String originalStatus, boolean deleted,
        String sourceHash, boolean noEffectAvailable, LegacyPublishResolutionVO latestResolution) { }
