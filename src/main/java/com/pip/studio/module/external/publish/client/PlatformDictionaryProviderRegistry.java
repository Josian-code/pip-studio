package com.pip.studio.module.external.publish.client;

import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 已部署动态字典 Provider 索引；未知 source 不回退到其他平台或空结果。
 */
@Service
public class PlatformDictionaryProviderRegistry {
    private final Map<String, PlatformDictionaryProvider> providers;

    public PlatformDictionaryProviderRegistry(List<PlatformDictionaryProvider> definitions) {
        this.providers = (definitions == null ? List.<PlatformDictionaryProvider>of() : definitions).stream()
                .filter(Objects::nonNull)
                .collect(Collectors.toUnmodifiableMap(PlatformDictionaryProvider::source, Function.identity()));
    }

    /** 按受控 source 查找已部署 Provider。 */
    public PlatformDictionaryProvider find(String source) {
        return source == null ? null : providers.get(source);
    }
}
