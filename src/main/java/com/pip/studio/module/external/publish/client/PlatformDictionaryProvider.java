package com.pip.studio.module.external.publish.client;

import com.pip.studio.module.external.publish.model.dto.PlatformDictionaryFetchRequestDTO;
import com.pip.studio.module.external.publish.model.dto.PlatformDictionaryFetchResultDTO;

/**
 * 平台动态字典 Provider 的协议边界。
 *
 * <p>Provider 只能由已部署代码实现，不能由后台配置任意 HTTP 地址或脚本。
 * 凭据、签名、限流和第三方协议细节由具体 external 实现负责。</p>
 */
public interface PlatformDictionaryProvider {
    /** 返回后台字典快照中的受控 source 标识。 */
    String source();

    /** 向平台读取一个已登记的动态字典快照。 */
    PlatformDictionaryFetchResultDTO fetch(PlatformDictionaryFetchRequestDTO request)
            throws InterruptedException;
}
