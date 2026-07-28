package com.pip.studio.module.external.ai.model.dto;

/**
 * 文本模型连通性探测请求，承载外部协议层发起最小真实请求需要的参数。
 *
 * @param protocol       已由业务模块解析的 API 协议，openai 或 anthropic
 * @param baseUrl        模型服务 Base URL
 * @param model          模型名称
 * @param apiKey         模型 API Key
 * @param timeoutSeconds 探测超时时间，单位秒
 */
public record TextModelConnectionProbeRequestDTO(
        String protocol,
        String baseUrl,
        String model,
        String apiKey,
        int timeoutSeconds
) {
}
