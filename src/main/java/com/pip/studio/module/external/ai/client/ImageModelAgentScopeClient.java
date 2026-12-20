package com.pip.studio.module.external.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import io.agentscope.extensions.model.openai.OpenAIClient;
import io.agentscope.extensions.model.openai.exception.OpenAIException;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.Locale;
import java.util.Objects;

/**
 * 图片模型 AgentScope 外部客户端，负责 OpenAI 兼容图片 SDK 调用和异常转换。
 */
@Component
public class ImageModelAgentScopeClient {

    private final ImageModelHttpClient imageModelHttpClient;
    private final OpenAIClient agentScopeOpenAIClient = new OpenAIClient();

    public ImageModelAgentScopeClient(ImageModelHttpClient imageModelHttpClient) {
        this.imageModelHttpClient = imageModelHttpClient;
    }

    /**
     * 调用 AgentScope OpenAI 兼容图片接口并返回 JSON 响应。
     *
     * @param apiKey       API Key
     * @param baseUrl      Base URL
     * @param endpoint     接口路径
     * @param payload      请求体
     * @param providerName 服务商名称
     * @param model        模型名称
     * @return 响应 JSON
     */
    public ObjectNode callImageJson(String apiKey, String baseUrl, String endpoint, JsonNode payload, String providerName, String model) {
        try {
            var client = ModelNetworkScope.proxy() == null ? agentScopeOpenAIClient : new OpenAIClient(ModelNetworkScope.transport());
            String body = client.callApi(
                    JsonPayloads.text(apiKey),
                    trimTrailingSlash(baseUrl),
                    endpoint,
                    JsonPayloads.toJsonString(payload)
            );
            return imageModelHttpClient.parseJsonBody(body, providerName, 200);
        } catch (OpenAIException ex) {
            ObjectNode data = imageModelHttpClient.parseJsonBodyOrEmpty(ex.getResponseBody());
            String message = imageModelHttpClient.errorMessage(data);
            if ("OpenAI".equals(providerName)) {
                message = openAiGatewayMessageIfNeeded(baseUrl, model, message);
            }
            Integer statusCode = ex.getStatusCode();
            throw new BusinessException(Code.IMAGE_MODEL_REQUEST_FAILED, ex);
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(Code.IMAGE_MODEL_REQUEST_FAILED, ex);
        }
    }

    /**
     * 为 OpenAI 兼容图片网关错误补充解释。
     *
     * @param baseUrl Base URL
     * @param model   模型名称
     * @param message 原始错误
     * @return 错误文案
     */
    String openAiGatewayMessageIfNeeded(String baseUrl, String model, String message) {
        if (!JsonPayloads.text(message).contains("Tool choice 'image_generation' not found in 'tools' parameter")) {
            return message;
        }
        String safeBaseUrl = JsonPayloads.text(baseUrl);
        if (looksLikeCliProxyApi(safeBaseUrl)) {
            return "当前图片请求走的是 CLIProxyAPI 的 OpenAI 兼容图片接口，但这条接口返回了 image_generation/tool_choice 错误。"
                    + " Codex 自己能出图，走的是另一条原生 Codex 链路，不等于这个 /v1/images/generations 兼容接口当前可用。"
                    + " 当前配置是 model=" + JsonPayloads.text(model) + "，base_url=" + safeBaseUrl + "。"
                    + " 请优先升级或修复这台 CLIProxyAPI 的图片兼容链路，或者给图片单独配置一个真正可用的图片服务。";
        }
        return "当前图片网关声明支持该模型，但它的 /v1/images/generations 实际不可用。"
                + " 当前配置是 model=" + JsonPayloads.text(model) + "，base_url=" + safeBaseUrl + "。"
                + " 这通常是本地/中转网关没有真正实现 OpenAI 图片接口。请改成真正支持图片生成的 OpenAI 兼容地址，或切换到别的图片服务商。";
    }

    private boolean looksLikeCliProxyApi(String baseUrl) {
        String normalized = JsonPayloads.text(baseUrl).toLowerCase(Locale.ROOT);
        String host = "";
        try {
            host = URI.create(normalized).getAuthority();
        } catch (Exception ignored) {
            // 无法解析 URI 时使用全文匹配。
        }
        return normalized.contains("cli-proxy") || Objects.equals(host, "localhost:8317") || Objects.equals(host, "127.0.0.1:8317");
    }

    private String trimTrailingSlash(String value) {
        String result = JsonPayloads.text(value);
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }
}
