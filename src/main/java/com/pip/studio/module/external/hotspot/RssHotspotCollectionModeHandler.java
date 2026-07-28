package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.enums.HotspotCollectModeEnum;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * RSS、Atom、JSON Feed 及 Bridge Feed 采集处理器。
 */
@Component
@RequiredArgsConstructor
public class RssHotspotCollectionModeHandler implements HotspotCollectionModeHandler {

    private final HotspotFetchClient hotspotFetchClient;

    @Override
    public String collectMode() {
        return HotspotCollectModeEnum.RSS.getValue();
    }

    @Override
    public boolean hasExecutableEndpoint(HotspotFetchChannelDTO channel) {
        HotspotFetchChannelDTO safeChannel = channel == null ? new HotspotFetchChannelDTO("") : channel;
        JsonNode config = JsonPayloads.parseJson(safeChannel.rawConfigJson());
        String endpoint = isBridgeFeedConfig(safeChannel.rawConfigJson())
                ? HotspotConfiguredEndpointResolver.resolveBridgeEndpointUrl(config)
                : HotspotConfiguredEndpointResolver.resolveFeedEndpointUrl(config, safeChannel.homeUrl());
        return !JsonPayloads.text(endpoint).isBlank();
    }

    @Override
    public HotspotFetchResult fetch(HotspotFetchChannelDTO channel, int limit) {
        return isBridgeFeedConfig(channel == null ? "" : channel.rawConfigJson())
                ? hotspotFetchClient.fetchBridgeFeed(channel, limit)
                : hotspotFetchClient.fetchFeed(channel, limit);
    }

    private boolean isBridgeFeedConfig(String rawConfigJson) {
        String config = JsonPayloads.text(rawConfigJson);
        return config.contains("\"bridgeType\"")
                || config.contains("\"bridgeBaseUrl\"")
                || config.contains("\"route\"")
                || config.contains("\"sampleRoute\"")
                || config.contains("\"sampleRouteTemplate\"")
                || config.contains("\"bridgeInstance\"");
    }
}
