package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;

import java.util.Map;

/**
 * 热点读模型组装所需的平台和渠道上下文。
 */
record HotspotReadContext(
        Map<Long, TbInspirationChannel> channels,
        Map<Long, TbInspirationPlatform> platforms
) {

    static HotspotReadContext empty() {
        return new HotspotReadContext(Map.of(), Map.of());
    }
}
