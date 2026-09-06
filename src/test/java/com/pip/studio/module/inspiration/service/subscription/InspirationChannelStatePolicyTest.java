package com.pip.studio.module.inspiration.service.subscription;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InspirationChannelStatePolicyTest {

    @Test
    void routesEachCapabilityToItsOwnFrontendEntry() {
        for (String purpose : java.util.List.of("hotlist", "subscription", "dual")) {
            boolean hotlist = !"subscription".equals(purpose);
            boolean subscription = !"hotlist".equals(purpose);
            var state = evaluate("executable_channel", "rss", hotlist, subscription,
                    true, true, true, "active", "ready", "allowed", false);
            assertThat(state.hotlistDiscoverable()).as(purpose).isEqualTo(hotlist);
            assertThat(state.subscriptionDiscoverable()).as(purpose).isEqualTo(subscription);
            assertThat(state.followable()).as(purpose).isEqualTo(subscription);
        }
    }

    @Test
    void derivesIndependentCollectionDiscoveryFollowAndReadStates() {
        InspirationChannelStatePolicy.State active = evaluate(
                "executable_channel", "rss", true, true, true, true, true,
                "active", "ready", "allowed", false
        );
        assertThat(active.collectable()).isTrue();
        assertThat(active.hotlistDiscoverable()).isTrue();
        assertThat(active.subscriptionDiscoverable()).isTrue();
        assertThat(active.followable()).isTrue();
        assertThat(active.existingUserReadable()).isTrue();

        InspirationChannelStatePolicy.State paused = evaluate(
                "executable_channel", "rss", true, true, true, true, true,
                "paused", "ready", "allowed", false
        );
        assertThat(paused.collectable()).isFalse();
        assertThat(paused.collectBlockReasonCode()).isEqualTo("lifecycle_paused");
        assertThat(paused.hotlistDiscoverable()).isTrue();
        assertThat(paused.subscriptionDiscoverable()).isTrue();
        assertThat(paused.followable()).isTrue();
        assertThat(paused.existingUserReadable()).isTrue();
    }

    @Test
    void maintenanceKeepsHistoryReadableButDisabledAndBlockedChannelsDoNot() {
        for (String lifecycle : java.util.List.of("active", "paused", "restricted", "disabled", "candidate")) {
            var state = evaluate(
                    "executable_channel", "rss", false, true, false, false, false,
                    lifecycle, "invalid", "review", true
            );
            assertThat(state.existingUserReadable())
                    .as(lifecycle)
                    .isEqualTo(java.util.Set.of("active", "paused", "restricted").contains(lifecycle));
            var blocked = evaluate(
                    "executable_channel", "rss", false, true, false, false, true,
                    lifecycle, "ready", "blocked", false
            );
            assertThat(blocked.existingUserReadable()).as(lifecycle).isFalse();
            assertThat(blocked.readBlockReasonCode()).isEqualTo("compliance_blocked");
        }
    }

    @Test
    void keepsValidTemplatesDiscoverableAndInstantiableWithoutMakingThemCollectable() {
        InspirationChannelStatePolicy.State template = evaluate(
                "account_template", "rss", false, true, false, true, false,
                "paused", "ready", "allowed", false
        );

        assertThat(template.collectable()).isFalse();
        assertThat(template.collectBlockReasonCode()).isEqualTo("template_not_collectable");
        assertThat(template.subscriptionDiscoverable()).isTrue();
        assertThat(template.followable()).isTrue();
        assertThat(template.existingUserReadable()).isFalse();
        assertThat(template.readBlockReasonCode()).isEqualTo("template_has_no_content");
    }

    @Test
    void separatesConfigurationCatalogAndComplianceBlocks() {
        InspirationChannelStatePolicy.State invalid = evaluate(
                "executable_channel", "rss", true, true, false, false, true,
                "active", "invalid", "allowed", false
        );
        assertThat(invalid.collectable()).isFalse();
        assertThat(invalid.collectBlockReasonCode()).isEqualTo("config_invalid");
        assertThat(invalid.hotlistDiscoverBlockReasonCode()).isEqualTo("hotlist_catalog_hidden");
        assertThat(invalid.subscriptionDiscoverBlockReasonCode()).isEqualTo("subscription_catalog_hidden");

        InspirationChannelStatePolicy.State blocked = evaluate(
                "executable_channel", "rss", true, true, true, true, true,
                "active", "ready", "blocked", false
        );
        assertThat(blocked.collectable()).isFalse();
        assertThat(blocked.followable()).isFalse();
        assertThat(blocked.existingUserReadable()).isFalse();
        assertThat(blocked.readBlockReasonCode()).isEqualTo("compliance_blocked");
    }

    private InspirationChannelStatePolicy.State evaluate(
            String entryType,
            String collectMode,
            Boolean hotlistEnabled,
            Boolean subscriptionEnabled,
            Boolean hotlistCatalogVisible,
            Boolean subscriptionCatalogVisible,
            Boolean followable,
            String lifecycleStatus,
            String configStatus,
            String complianceStatus,
            Boolean manualRequired
    ) {
        return InspirationChannelStatePolicy.evaluate(
                entryType,
                collectMode,
                hotlistEnabled,
                subscriptionEnabled,
                hotlistCatalogVisible,
                subscriptionCatalogVisible,
                followable,
                lifecycleStatus,
                configStatus,
                complianceStatus,
                manualRequired,
                manualRequired ? "manual_required" : ""
        );
    }
}
