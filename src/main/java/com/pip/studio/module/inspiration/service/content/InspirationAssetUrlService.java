package com.pip.studio.module.inspiration.service.content;

import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.material.service.ObjectStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 灵感模块媒体地址解析服务。
 */
@Service
@RequiredArgsConstructor
public class InspirationAssetUrlService {

    private final ObjectStorageService objectStorageService;

    /**
     * 优先将稳定对象存储 Key 转成运行时地址，否则返回外部或静态资源来源地址。
     *
     * @param sourceUrl  来源地址
     * @param storageKey 对象存储 Key
     * @return 当前可访问地址
     */
    public String resolve(String sourceUrl, String storageKey) {
        String key = clean(storageKey);
        return key.isBlank() ? clean(sourceUrl) : objectStorageService.resolvePublicUrl(key);
    }

    private String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).trim();
    }
}
