package com.pip.studio.module.external.publish.client;

import com.pip.studio.module.external.publish.model.dto.PlatformApplicationProbeRequestDTO;
import com.pip.studio.module.external.publish.model.dto.PlatformApplicationProbeResultDTO;

/**
 * 平台接入应用健康探测协议。
 *
 * <p>具体平台实现只能在 external 模块内使用受控凭据和固定协议。
 * 后台配置、前台请求和规则 JSON 不能注入 URL、脚本或第三方请求模板。</p>
 */
public interface PlatformApplicationProbe {
    /** 已部署探测器的稳定标识。 */
    String probeKey();

    /** 判断当前探测器是否负责指定平台和授权方式。 */
    boolean supports(String platformKey, String authType);

    /**
     * 探测应用的外部可用性；不得把本地配置存在直接当作平台健康。
     *
     * @param request 受控应用摘要
     * @return 脱敏探测结果
     * @throws InterruptedException 探测被中断
     */
    PlatformApplicationProbeResultDTO probe(PlatformApplicationProbeRequestDTO request)
            throws InterruptedException;
}
