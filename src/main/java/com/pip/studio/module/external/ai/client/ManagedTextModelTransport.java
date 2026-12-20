package com.pip.studio.module.external.ai.client;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.ModelCallObservationStatusEnum;
import com.pip.studio.module.external.ai.model.dto.ManagedTextCallRequestDTO;
import com.pip.studio.module.external.ai.model.dto.ManagedTextCallResultDTO;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.transport.HttpRequest;
import io.agentscope.core.model.transport.HttpTransportConfig;
import io.agentscope.core.model.transport.OkHttpTransport;
import io.agentscope.extensions.model.openai.dto.OpenAIMessage;
import io.agentscope.extensions.model.openai.dto.OpenAIRequest;
import io.agentscope.extensions.model.openai.dto.OpenAIResponse;
import io.agentscope.extensions.model.openai.formatter.OpenAIChatFormatter;
import jakarta.annotation.PreDestroy;
import okhttp3.Authenticator;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.ResponseBody;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.Proxy;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 复用 AgentScope 的选项格式器、DTO 和 OkHttpTransport，限制托管请求的发送次数与体量。
 * 不直接使用 OpenAIClient/ChatModel：当前依赖会记录原始正文，并附加模型层重试；
 * 纯文本直接构造标准消息 DTO，不经过会将原始消息交给全局 tracer 的 format 入口。
 */
@Component
final class ManagedTextModelTransport {
    /** 成功响应解压后最多 2MB，与现有证据采集字符上限配合；错误响应不读取正文。 */
    private static final int MAX_RESPONSE_BYTES = 2_000_000;
    /** 此实现只接受标准 OpenAI 文本协议，不猜测其他供应商变体。 */
    private static final String PROTOCOL = "openai";
    /** 仅接受完整非流式响应对象。 */
    private static final String COMPLETION_OBJECT = "chat.completion";
    /** 标准文本响应角色。 */
    private static final String ASSISTANT_ROLE = "assistant";
    /** 冻结的系统消息角色，不由用户自报。 */
    private static final String SYSTEM_ROLE = "system";
    /** 冻结的用户消息角色，不提升为系统指令。 */
    private static final String USER_ROLE = "user";
    /** 标准 JSON 请求和响应媒体类型。 */
    private static final String JSON_CONTENT_TYPE = "application/json";
    /** 所有底层失败只返回固定说明，不能记录 URL、正文、请求头或供应商错误。 */
    private static final String TRANSPORT_FAILURE = "托管模型传输失败";
    /** 同一次调用不允许第二个 HTTP exchange，包括服务端 503/421 引导的重发。 */
    private static final String REPEATED_EXCHANGE = "托管模型拒绝重复发送";

    private final ObjectMapper objectMapper;
    private final OkHttpClient client;

    ManagedTextModelTransport(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        client = new OkHttpClient.Builder()
                .retryOnConnectionFailure(false)
                .followRedirects(false)
                .followSslRedirects(false)
                .authenticator(Authenticator.NONE)
                .proxyAuthenticator(Authenticator.NONE)
                .proxy(Proxy.NO_PROXY)
                .build();
    }

    /** 每次创建局部传输约束，共享本 Bean 的连接池，不关闭 AgentScope 默认传输。 */
    ManagedTextCallResultDTO call(ManagedTextCallRequestDTO input, String baseUrl, String apiKey) {
        var collector = new TextModelEvidenceCollector(PROTOCOL, apiKey);
        var observed = ModelCallObservationStatusEnum.NOT_STARTED;
        try {
            var formatter = new OpenAIChatFormatter();
            var request = OpenAIRequest.builder().model(input.model()).stream(false)
                    .messages(List.of(OpenAIMessage.builder().role(SYSTEM_ROLE).content(input.systemPrompt()).build(),
                            OpenAIMessage.builder().role(USER_ROLE).content(input.userPrompt()).build())).build();
            var options = GenerateOptions.builder().maxTokens(input.maxOutputTokens());
            if (input.temperature() != null) {
                options.temperature(input.temperature());
            }
            formatter.applyOptions(request, options.build(), null);
            var target = completionUrl(baseUrl);
            var httpRequest = HttpRequest.builder().url(target.toString()).method("POST")
                    .headers(Map.of("Authorization", "Bearer " + apiKey, "Content-Type", JSON_CONTENT_TYPE))
                    .body(objectMapper.writeValueAsString(request)).build();
            var transport = boundedTransport(input.timeoutSeconds(), target);
            observed = ModelCallObservationStatusEnum.INTERRUPTED;
            var response = transport.execute(httpRequest);
            observed = ModelCallObservationStatusEnum.RETURNED;
            collector.observeCompleteResponse(response.getBody());
            OpenAIResponse body = objectMapper.readerFor(OpenAIResponse.class)
                    .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT).readValue(response.getBody());
            String reply = reply(body);
            return new ManagedTextCallResultDTO(reply, collector.finish(observed),
                    reply.isBlank() ? Code.TEXT_MODEL_NO_CONTENT : null);
        } catch (Exception ignored) {
            // 已发生请求不因本地解析失败重发；把先前采集的证据交回 AI Owner。
            return new ManagedTextCallResultDTO("", collector.finish(observed), Code.TEXT_MODEL_REQUEST_FAILED);
        }
    }

    private OkHttpTransport boundedTransport(int timeoutSeconds, HttpUrl target) {
        var exchanged = new AtomicBoolean();
        Duration timeout = Duration.ofSeconds(timeoutSeconds);
        var scoped = client.newBuilder().callTimeout(timeout).connectTimeout(timeout)
                .readTimeout(timeout).writeTimeout(timeout)
                .addNetworkInterceptor(chain -> {
                    if (!chain.request().url().equals(target) || !exchanged.compareAndSet(false, true)) {
                        throw new IOException(REPEATED_EXCHANGE);
                    }
                    return chain.proceed(chain.request());
                })
                .addInterceptor(chain -> {
                    try (var response = chain.proceed(chain.request())) {
                        var body = response.body();
                        if (!response.isSuccessful() || body == null || body.contentLength() > MAX_RESPONSE_BYTES) {
                            throw new IOException(TRANSPORT_FAILURE);
                        }
                        byte[] bytes = body.byteStream().readNBytes(MAX_RESPONSE_BYTES + 1);
                        if (bytes.length > MAX_RESPONSE_BYTES) {
                            throw new IOException(TRANSPORT_FAILURE);
                        }
                        return response.newBuilder().body(ResponseBody.create(
                                bytes, MediaType.get(JSON_CONTENT_TYPE))).build();
                    }
                }).build();
        return new OkHttpTransport(scoped, HttpTransportConfig.defaults());
    }

    /** 使用成熟 URL 构造器，只附加标准路径；部署 base 已含版本段时不重复附加 v1。 */
    private HttpUrl completionUrl(String baseUrl) {
        var url = HttpUrl.get(baseUrl);
        var builder = url.newBuilder();
        if (!url.encodedPath().matches(".*/v[0-9]+")) {
            builder.addPathSegment("v1");
        }
        return builder.addPathSegment("chat").addPathSegment("completions").build();
    }

    private String reply(OpenAIResponse response) {
        if (response == null || response.isError() || !COMPLETION_OBJECT.equals(response.getObject())
                || response.getChoices() == null || response.getChoices().size() != 1) {
            return "";
        }
        var choice = response.getFirstChoice();
        if (choice == null || choice.getMessage() == null) {
            return "";
        }
        var message = choice.getMessage();
        return ASSISTANT_ROLE.equals(message.getRole()) && message.getContent() instanceof String text
                && (message.getToolCalls() == null || message.getToolCalls().isEmpty())
                && (message.getRefusal() == null || message.getRefusal().isBlank()) ? text : "";
    }

    /** 仅容器关闭时回收本 Bean 拥有的连接池和调度器。 */
    @PreDestroy
    void close() {
        client.dispatcher().executorService().shutdown();
        client.connectionPool().evictAll();
    }
}
