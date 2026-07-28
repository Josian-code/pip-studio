package com.pip.studio.module.external.ai.model.dto;

/**
 * 图片模型外部生成请求，承载外部协议适配层需要的最小参数。
 *
 * @param provider  图片模型供应商或协议标识
 * @param baseUrl   模型服务 Base URL
 * @param model     模型名称
 * @param deployment Azure OpenAI 部署名称
 * @param apiKey    模型 API Key 或 Access Key
 * @param apiSecret 模型 API Secret 或 Secret Key
 * @param prompt    图片提示词
 * @param size      图片尺寸或比例
 */
public record ImageModelGenerationRequestDTO(
        String provider,
        String baseUrl,
        String model,
        String deployment,
        String apiKey,
        String apiSecret,
        String prompt,
        String size
) {
}
