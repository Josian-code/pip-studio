package com.pip.studio.module.external.ai.model.dto;

/**
 * 文本模型外部调用请求，承载外部协议适配层需要的最小参数。
 *
 * @param protocol       已由业务模块解析的外部协议，例如 openai / anthropic
 * @param baseUrl        模型服务 Base URL
 * @param model          模型名称
 * @param apiKey         模型 API Key
 * @param systemPrompt   系统提示词
 * @param userPrompt     用户提示词
 * @param temperature    采样温度
 * @param maxTokens      最大输出 token 数
 * @param timeoutSeconds 调用超时时间，单位秒
 * @param stream         是否使用流式输出
 */
public record TextModelCallRequestDTO(
        String protocol,
        String baseUrl,
        String model,
        String apiKey,
        String systemPrompt,
        String userPrompt,
        double temperature,
        int maxTokens,
        int timeoutSeconds,
        boolean stream,
        boolean webSearch
) {
    public TextModelCallRequestDTO(String protocol, String baseUrl, String model, String apiKey,
            String systemPrompt, String userPrompt, double temperature, int maxTokens, int timeoutSeconds, boolean stream) {
        this(protocol, baseUrl, model, apiKey, systemPrompt, userPrompt, temperature, maxTokens, timeoutSeconds, stream, false);
    }

    public TextModelCallRequestDTO withWebSearch(boolean enabled) {
        return new TextModelCallRequestDTO(protocol, baseUrl, model, apiKey, systemPrompt, userPrompt,
                temperature, maxTokens, timeoutSeconds, stream, enabled);
    }

    public TextModelCallRequestDTO withoutWebSearch(String instruction) {
        return new TextModelCallRequestDTO(protocol, baseUrl, model, apiKey, systemPrompt + "\n" + instruction,
                userPrompt, temperature, maxTokens, timeoutSeconds, stream, false);
    }

    /**
     * 复制请求并改写流式标记。
     *
     * @param stream 是否流式输出
     * @return 新请求
     */
    public TextModelCallRequestDTO withStream(boolean stream) {
        return new TextModelCallRequestDTO(
                protocol,
                baseUrl,
                model,
                apiKey,
                systemPrompt,
                userPrompt,
                temperature,
                maxTokens,
                timeoutSeconds,
                stream,
                webSearch
        );
    }
}
