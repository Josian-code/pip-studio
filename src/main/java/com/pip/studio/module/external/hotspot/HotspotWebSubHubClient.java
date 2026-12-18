package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * WebSub hub 协议客户端，复用热点统一 HTTP 连接池、代理、SSRF 和硬超时能力。
 */
@Component
@RequiredArgsConstructor
public class HotspotWebSubHubClient {

    private final HotspotFetchClient hotspotFetchClient;

    /**
     * 请求订阅或取消一个 WebSub topic。
     *
     * @param hubUrl       hub 地址
     * @param mode         subscribe 或 unsubscribe
     * @param topicUrl     topic/self 地址
     * @param callbackUrl  hub 可访问的回调地址
     * @param secret       派生签名密钥
     * @param leaseSeconds 请求租约秒数
     * @return hub 请求结果
     */
    public HubRequestResult request(
            String hubUrl,
            String mode,
            String topicUrl,
            String callbackUrl,
            String secret,
            int leaseSeconds
    ) {
        String safeMode = clean(mode).toLowerCase(Locale.ROOT);
        if (!"subscribe".equals(safeMode) && !"unsubscribe".equals(safeMode)) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, "WebSub hub mode 非法");
        }
        if (clean(hubUrl).isBlank()
                || clean(topicUrl).isBlank()
                || clean(callbackUrl).isBlank()
                || clean(secret).isBlank()) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, "WebSub hub 请求参数不完整");
        }
        LinkedHashMap<String, String> form = new LinkedHashMap<>();
        form.put("hub.callback", clean(callbackUrl));
        form.put("hub.mode", safeMode);
        form.put("hub.topic", clean(topicUrl));
        form.put("hub.verify", "async");
        form.put("hub.secret", clean(secret));
        if ("subscribe".equals(safeMode)) {
            form.put("hub.lease_seconds", String.valueOf(Math.max(300, leaseSeconds)));
        }
        HotspotConfiguredRequest.Response response = hotspotFetchClient.submitWebSubHubForm(
                clean(hubUrl),
                form.entrySet().stream()
                        .map(field -> field.getKey() + "=" + URLEncoder.encode(field.getValue(), StandardCharsets.UTF_8))
                        .collect(Collectors.joining("&"))
        );
        return new HubRequestResult(
                response.statusCode(),
                response.finalUrl(),
                response.durationMillis()
        );
    }

    private String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).strip();
    }

    /**
     * WebSub hub 请求结果。
     *
     * @param statusCode     HTTP 状态码
     * @param finalUrl       最终 hub 地址
     * @param durationMillis 请求耗时
     */
    public record HubRequestResult(int statusCode, String finalUrl, long durationMillis) {
    }
}
