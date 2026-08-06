package com.pip.studio.module.inspiration.service.subscription;

import com.pip.studio.module.inspiration.entity.TbInspirationChannel;

import java.util.Set;

/**
 * 灵感渠道统一运行和目录状态判定。
 */
public final class InspirationChannelStatePolicy {

    private static final String EXECUTABLE = "executable_channel";
    private static final Set<String> TEMPLATES = Set.of("route_template", "account_template", "bridge_template");
    private static final Set<String> COLLECT_MODES = Set.of("rss", "json", "html", "adapter");

    private InspirationChannelStatePolicy() {
    }

    public static State evaluate(TbInspirationChannel channel) {
        if (channel == null) {
            return unavailable("channel_missing");
        }
        return evaluate(
                channel.getEntryType(),
                channel.getCollectMode(),
                channel.getHotlistEnabled(),
                channel.getSubscriptionEnabled(),
                channel.getHotlistCatalogVisible(),
                channel.getSubscriptionCatalogVisible(),
                channel.getFollowable(),
                channel.getLifecycleStatus(),
                channel.getConfigStatus(),
                channel.getComplianceStatus(),
                channel.getManualRequired(),
                channel.getManualRequiredReason()
        );
    }

    public static State evaluate(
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
            Boolean manualRequired,
            String manualRequiredReason
    ) {
        String entry = clean(entryType);
        String lifecycle = clean(lifecycleStatus);
        String config = clean(configStatus);
        String compliance = clean(complianceStatus);
        String collectReason = collectBlockReason(
                entry,
                collectMode,
                lifecycle,
                config,
                compliance,
                manualRequired,
                manualRequiredReason
        );
        String hotlistDiscoverReason = hotlistDiscoverBlockReason(
                entry,
                hotlistEnabled,
                hotlistCatalogVisible,
                lifecycle,
                compliance
        );
        String subscriptionDiscoverReason = subscriptionDiscoverBlockReason(
                entry,
                subscriptionEnabled,
                subscriptionCatalogVisible,
                lifecycle,
                config,
                compliance,
                manualRequired
        );
        String followReason = followBlockReason(
                entry,
                subscriptionEnabled,
                followable,
                lifecycle,
                config,
                compliance,
                manualRequired
        );
        String readReason = readBlockReason(entry, lifecycle, compliance);
        return new State(
                isAllowed(collectReason),
                collectReason,
                isAllowed(hotlistDiscoverReason),
                hotlistDiscoverReason,
                isAllowed(subscriptionDiscoverReason),
                subscriptionDiscoverReason,
                isAllowed(followReason),
                followReason,
                isAllowed(readReason),
                readReason
        );
    }

    private static String collectBlockReason(
            String entryType,
            String collectMode,
            String lifecycleStatus,
            String configStatus,
            String complianceStatus,
            Boolean manualRequired,
            String manualRequiredReason
    ) {
        if (!EXECUTABLE.equals(entryType)) {
            return TEMPLATES.contains(entryType) ? "template_not_collectable" : "entry_not_executable";
        }
        if (!"allowed".equals(complianceStatus)) {
            return "compliance_" + defaultText(complianceStatus, "review");
        }
        if ("disabled".equals(lifecycleStatus)) {
            return "lifecycle_disabled";
        }
        if ("paused".equals(lifecycleStatus)) {
            return "lifecycle_paused";
        }
        if ("restricted".equals(lifecycleStatus)) {
            return "lifecycle_restricted";
        }
        if (!"active".equals(lifecycleStatus) && !TEMPLATES.contains(entryType)) {
            return "lifecycle_" + defaultText(lifecycleStatus, "candidate");
        }
        if (!"ready".equals(configStatus)) {
            return "config_" + defaultText(configStatus, "incomplete");
        }
        if (Boolean.TRUE.equals(manualRequired)) {
            return defaultText(clean(manualRequiredReason), "manual_required");
        }
        if (!COLLECT_MODES.contains(clean(collectMode))) {
            return "collect_mode_unsupported";
        }
        return "none";
    }

    private static String hotlistDiscoverBlockReason(
            String entryType,
            Boolean hotlistEnabled,
            Boolean catalogVisible,
            String lifecycleStatus,
            String complianceStatus
    ) {
        if (!Boolean.TRUE.equals(hotlistEnabled)) {
            return "hotlist_capability_disabled";
        }
        if (!Boolean.TRUE.equals(catalogVisible)) {
            return "hotlist_catalog_hidden";
        }
        if (!EXECUTABLE.equals(entryType)) {
            return "entry_not_executable";
        }
        String governanceReason = discoverGovernanceBlockReason(lifecycleStatus, complianceStatus);
        return governanceReason.isBlank() ? "none" : governanceReason;
    }

    private static String subscriptionDiscoverBlockReason(
            String entryType,
            Boolean subscriptionEnabled,
            Boolean catalogVisible,
            String lifecycleStatus,
            String configStatus,
            String complianceStatus,
            Boolean manualRequired
    ) {
        if (!Boolean.TRUE.equals(subscriptionEnabled)) {
            return "subscription_capability_disabled";
        }
        if (!Boolean.TRUE.equals(catalogVisible)) {
            return "subscription_catalog_hidden";
        }
        boolean template = TEMPLATES.contains(entryType);
        if (!EXECUTABLE.equals(entryType) && !template) {
            return "entry_not_subscribable";
        }
        String governanceReason = discoverGovernanceBlockReason(lifecycleStatus, complianceStatus);
        if (!governanceReason.isBlank()) {
            return governanceReason;
        }
        if (template && !"ready".equals(configStatus)) {
            return "config_" + defaultText(configStatus, "incomplete");
        }
        if (template && Boolean.TRUE.equals(manualRequired)) {
            return "manual_required";
        }
        return "none";
    }

    private static String followBlockReason(
            String entryType,
            Boolean subscriptionEnabled,
            Boolean followable,
            String lifecycleStatus,
            String configStatus,
            String complianceStatus,
            Boolean manualRequired
    ) {
        if (!Boolean.TRUE.equals(subscriptionEnabled)) {
            return "subscription_capability_disabled";
        }
        boolean template = TEMPLATES.contains(entryType);
        if (!EXECUTABLE.equals(entryType) && !template) {
            return "entry_not_subscribable";
        }
        String governanceReason = discoverGovernanceBlockReason(lifecycleStatus, complianceStatus);
        if (!governanceReason.isBlank()) {
            return governanceReason;
        }
        if (!"ready".equals(configStatus)) {
            return "config_" + defaultText(configStatus, "incomplete");
        }
        if (Boolean.TRUE.equals(manualRequired)) {
            return "manual_required";
        }
        if (!template && !Boolean.TRUE.equals(followable)) {
            return "follow_disabled";
        }
        return "none";
    }

    private static String readBlockReason(
            String entryType,
            String lifecycleStatus,
            String complianceStatus
    ) {
        if (!EXECUTABLE.equals(entryType)) {
            return TEMPLATES.contains(entryType) ? "template_has_no_content" : "entry_not_executable";
        }
        if ("blocked".equals(complianceStatus)) {
            return "compliance_blocked";
        }
        if ("restricted".equals(lifecycleStatus)) {
            return "lifecycle_restricted";
        }
        if (!Set.of("active", "paused", "disabled").contains(lifecycleStatus)) {
            return "lifecycle_" + defaultText(lifecycleStatus, "candidate");
        }
        return "none";
    }

    private static String discoverGovernanceBlockReason(String lifecycleStatus, String complianceStatus) {
        if (!"allowed".equals(complianceStatus)) {
            return "compliance_" + defaultText(complianceStatus, "review");
        }
        if (!Set.of("active", "paused").contains(lifecycleStatus)) {
            return "lifecycle_" + defaultText(lifecycleStatus, "candidate");
        }
        return "";
    }

    private static boolean isAllowed(String reason) {
        return "none".equals(reason);
    }

    private static State unavailable(String reason) {
        return new State(
                false,
                reason,
                false,
                reason,
                false,
                reason,
                false,
                reason,
                false,
                reason
        );
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim().toLowerCase();
    }

    private static String defaultText(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    public record State(
            boolean collectable,
            String collectBlockReasonCode,
            boolean hotlistDiscoverable,
            String hotlistDiscoverBlockReasonCode,
            boolean subscriptionDiscoverable,
            String subscriptionDiscoverBlockReasonCode,
            boolean followable,
            String followBlockReasonCode,
            boolean existingUserReadable,
            String readBlockReasonCode
    ) {
    }
}
