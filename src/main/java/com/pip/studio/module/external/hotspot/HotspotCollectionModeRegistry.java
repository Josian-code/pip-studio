package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 热点采集协议处理器注册表。
 */
public final class HotspotCollectionModeRegistry {

    private final Map<String, HotspotCollectionModeHandler> handlers;

    public HotspotCollectionModeRegistry(List<HotspotCollectionModeHandler> handlers) {
        LinkedHashMap<String, HotspotCollectionModeHandler> registered = new LinkedHashMap<>();
        for (HotspotCollectionModeHandler handler : handlers == null ? List.<HotspotCollectionModeHandler>of() : handlers) {
            if (handler == null) {
                continue;
            }
            String mode = normalize(handler.collectMode());
            if (mode.isBlank()) {
                throw new IllegalArgumentException("热点采集协议处理器必须声明 collectMode");
            }
            HotspotCollectionModeHandler previous = registered.putIfAbsent(mode, handler);
            if (previous != null) {
                throw new IllegalStateException("热点采集模式重复注册，collectMode=" + mode);
            }
        }
        this.handlers = Map.copyOf(registered);
    }

    public HotspotCollectionModeHandler require(String collectMode) {
        String mode = normalize(collectMode);
        HotspotCollectionModeHandler handler = handlers.get(mode);
        if (handler == null) {
            throw new BusinessException(
                    Code.HOTSPOT_SOURCE_REQUEST_FAILED,
                    "不支持的热点采集模式，collectMode=" + mode
            );
        }
        return handler;
    }

    public boolean supports(String collectMode) {
        return handlers.containsKey(normalize(collectMode));
    }

    private String normalize(String value) {
        return JsonPayloads.valueOrEmpty(value).strip().toLowerCase(Locale.ROOT);
    }
}
