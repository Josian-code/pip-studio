package com.pip.studio.module.external.ai.client;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.ModelCallObservationStatusEnum;
import com.pip.studio.module.external.ai.model.dto.ManagedImageCallEvidenceDTO;
import com.pip.studio.module.external.ai.model.dto.ManagedImageCallRequestDTO;
import com.pip.studio.module.external.ai.model.dto.ManagedImageCallResultDTO;
import jakarta.annotation.PreDestroy;
import okhttp3.Authenticator;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.Proxy;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicBoolean;

/** 受控单图协议传输；与会重定向/下载 URL 的旧图片工具客户端隔离。 */
@Component
final class ManagedImageModelTransport {
    /** 与素材原图体量上限对齐，拒绝不可入库的图片。 */
    private static final int MAX_IMAGE_BYTES = 10_000_000;
    /** base64 最大长度加 JSON 元数据余量；在解析或解码前限制整个解压后响应。 */
    private static final int MAX_RESPONSE_BYTES = 14_000_000;
    /** 固定 JSON 请求和响应媒体类型。 */
    private static final String JSON_CONTENT_TYPE = "application/json";
    /** PNG 固定头及 IHDR 可用于拒绝非 PNG 或不符合冻结画布的返回；完整解码仍由素材 Owner 处理。 */
    private static final byte[] PNG_SIGNATURE = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
    /** PNG 首个 IHDR 块的固定长度，宽高位于字节 16 与 20。 */
    private static final int PNG_HEADER_BYTES = 24;

    private final ObjectMapper objectMapper;
    private final OkHttpClient client;

    ManagedImageModelTransport(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.client = new OkHttpClient.Builder()
                .retryOnConnectionFailure(false)
                .followRedirects(false)
                .followSslRedirects(false)
                .authenticator(Authenticator.NONE)
                .proxyAuthenticator(Authenticator.NONE)
                .proxy(Proxy.NO_PROXY)
                .build();
    }

    /** 只产生一次 HTTP exchange；网络、解析或素材不完整时交回观测，不隐式二次请求。 */
    ManagedImageCallResultDTO call(ManagedImageCallRequestDTO input, String baseUrl, String apiKey) {
        ModelCallObservationStatusEnum status = ModelCallObservationStatusEnum.NOT_STARTED;
        String responseHash = null;
        try {
            boolean reference = input.referenceImage() != null;
            HttpUrl target = imageUrl(baseUrl, reference);
            RequestBody requestBody;
            if (reference) {
                requestBody = new MultipartBody.Builder().setType(MultipartBody.FORM)
                        .addFormDataPart("model", input.model())
                        .addFormDataPart("prompt", input.prompt())
                        .addFormDataPart("size", input.size())
                        .addFormDataPart("n", "1")
                        .addFormDataPart("quality", "high")
                        .addFormDataPart("output_format", "png")
                        .addFormDataPart("image", "reference." + ("image/png".equals(input.referenceContentType()) ? "png" : "jpg"),
                                RequestBody.create(input.referenceImage(), MediaType.get(input.referenceContentType())))
                        .build();
            } else {
                var payload = objectMapper.createObjectNode().put("model", input.model())
                        .put("prompt", input.prompt()).put("size", input.size())
                        .put("n", 1).put("quality", "high").put("output_format", "png");
                requestBody = RequestBody.create(objectMapper.writeValueAsBytes(payload), MediaType.get(JSON_CONTENT_TYPE));
            }
            Duration timeout = Duration.ofSeconds(input.timeoutSeconds());
            AtomicBoolean exchanged = new AtomicBoolean();
            var scoped = client.newBuilder().callTimeout(timeout).connectTimeout(timeout)
                    .readTimeout(timeout).writeTimeout(timeout)
                    .addNetworkInterceptor(chain -> {
                        if (!chain.request().url().equals(target) || !exchanged.compareAndSet(false, true)) {
                            throw new IOException("托管图片拒绝重复发送");
                        }
                        return chain.proceed(chain.request());
                    }).build();
            Request request = new Request.Builder().url(target)
                    .header("Authorization", "Bearer " + apiKey)
                    .post(requestBody).build();
            status = ModelCallObservationStatusEnum.INTERRUPTED;
            try (var response = scoped.newCall(request).execute()) {
                var body = response.body();
                if (!response.isSuccessful() || body == null || body.contentLength() > MAX_RESPONSE_BYTES) {
                    return failed(ModelCallObservationStatusEnum.RETURNED, null);
                }
                byte[] bytes = body.byteStream().readNBytes(MAX_RESPONSE_BYTES + 1);
                if (bytes.length > MAX_RESPONSE_BYTES) {
                    return failed(ModelCallObservationStatusEnum.RETURNED, null);
                }
                status = ModelCallObservationStatusEnum.RETURNED;
                responseHash = DigestUtil.sha256Hex(bytes);
                JsonNode json = objectMapper.readerFor(JsonNode.class)
                        .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                        .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                        .readValue(bytes);
                JsonNode data = json == null ? null : json.path("data");
                if (data == null || !data.isArray() || data.size() != 1
                        || !data.get(0).path("b64_json").isTextual()
                        || data.get(0).hasNonNull("url")) {
                    return failed(status, responseHash);
                }
                String encoded = data.get(0).get("b64_json").textValue();
                if (encoded.length() > ((long) MAX_IMAGE_BYTES + 2) / 3 * 4) {
                    return failed(status, responseHash);
                }
                byte[] image = Base64.getDecoder().decode(encoded);
                if (image.length < PNG_HEADER_BYTES || image.length > MAX_IMAGE_BYTES
                        || !Arrays.equals(image, 0, PNG_SIGNATURE.length, PNG_SIGNATURE, 0, PNG_SIGNATURE.length)
                        || image[12] != 'I' || image[13] != 'H' || image[14] != 'D' || image[15] != 'R'
                        || !input.size().equals(ByteBuffer.wrap(image, 16, 8).getInt() + "x"
                                + ByteBuffer.wrap(image, 20, 4).getInt())) {
                    return failed(status, responseHash);
                }
                var evidence = new ManagedImageCallEvidenceDTO(status, responseHash,
                        DigestUtil.sha256Hex(image), image.length, true);
                return new ManagedImageCallResultDTO(image, evidence, null);
            }
        } catch (Exception ignored) {
            // 分发之后的传输错误或本地解码失败均不能证明供应商没有处理请求。
            return failed(status, responseHash);
        }
    }

    private ManagedImageCallResultDTO failed(ModelCallObservationStatusEnum status, String responseHash) {
        return new ManagedImageCallResultDTO(null,
                new ManagedImageCallEvidenceDTO(status, responseHash, null, null, false),
                Code.IMAGE_MODEL_REQUEST_FAILED);
    }

    private HttpUrl imageUrl(String baseUrl, boolean reference) {
        var url = HttpUrl.get(baseUrl);
        var builder = url.newBuilder();
        if (!url.encodedPath().matches(".*/v[0-9]+")) {
            builder.addPathSegment("v1");
        }
        return builder.addPathSegment("images").addPathSegment(reference ? "edits" : "generations").build();
    }

    /** 容器停止时清理由本客户端持有的连接资源。 */
    @PreDestroy
    void close() {
        client.dispatcher().executorService().shutdown();
        client.connectionPool().evictAll();
    }
}
