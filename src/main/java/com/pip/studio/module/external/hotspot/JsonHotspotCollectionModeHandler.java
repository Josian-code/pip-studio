package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.enums.HotspotCollectModeEnum;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 配置化 JSON API 采集处理器。
 */
@Component
@RequiredArgsConstructor
public class JsonHotspotCollectionModeHandler implements HotspotCollectionModeHandler {

    private final HotspotFetchClient hotspotFetchClient;

    @Override
    public String collectMode() {
        return HotspotCollectModeEnum.JSON.getValue();
    }

    @Override
    public boolean hasExecutableEndpoint(HotspotFetchChannelDTO channel) {
        String endpoint = HotspotConfiguredEndpointResolver.resolveJsonEndpointUrl(
                JsonPayloads.parseJson(channel == null ? "{}" : channel.rawConfigJson())
        );
        return !JsonPayloads.text(endpoint).isBlank();
    }

    @Override
    public HotspotFetchResult fetch(HotspotFetchChannelDTO channel, int limit) {
        return hotspotFetchClient.fetchJsonApi(channel, limit);
    }
}
