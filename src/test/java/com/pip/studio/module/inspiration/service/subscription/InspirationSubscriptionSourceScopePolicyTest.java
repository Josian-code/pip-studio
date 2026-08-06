package com.pip.studio.module.inspiration.service.subscription;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InspirationSubscriptionSourceScopePolicyTest {

    private final InspirationSubscriptionSourceScopePolicy policy =
            new InspirationSubscriptionSourceScopePolicy();

    @Test
    void keepsOrdinaryPublicFeedGloballyShareable() {
        assertThat(policy.requiresWorkspaceScope(
                "https://example.com/feed.xml?category=technology&page=1"
        )).isFalse();
    }

    @Test
    void isolatesCredentialSignedAndTenantUrls() {
        assertThat(policy.requiresWorkspaceScope(
                "https://user:password@example.com/feed.xml"
        )).isTrue();
        assertThat(policy.requiresWorkspaceScope(
                "https://example.com/feed.xml?access_token=secret-value"
        )).isTrue();
        assertThat(policy.requiresWorkspaceScope(
                "https://example.com/feed.xml?X-Amz-Signature=abcdef"
        )).isTrue();
        assertThat(policy.requiresWorkspaceScope(
                "https://example.com/feed.xml?workspace_id=1001"
        )).isTrue();
    }
}
