package com.pip.studio.module.publish.model.vo;

/** 当前平台分发占用观测；历史来源和新目标分别表达，均不代表已公开。 */
public record LegacyPublishClaimVO(String claimId, String status, String accountId,
        String legacyResolutionId, String ownerTargetId) { }
