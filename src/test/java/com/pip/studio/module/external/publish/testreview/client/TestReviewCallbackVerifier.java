package com.pip.studio.module.external.publish.testreview.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PublishProviderStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.publish.model.dto.PublishProviderStatusEventDTO;
import org.springframework.core.env.Environment;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;

/** 测试协议验签与字段解码；生产连接器必须在自己的 external 协议边界实现验签。 */
@Component
@Profile("test & !prod")
public class TestReviewCallbackVerifier {
    /** 本地测试协议允许的单次回调字节上限。 */
    private static final int MAX_BODY_BYTES = 4096;
    /** 测试平台身份只来自已注册协议实现。 */
    private static final String PLATFORM = "test_review";
    private static final String ADAPTER = "test_review_adapter";
    /** 与 fixture 投稿后生成的引用前缀一致。 */
    private static final String REFERENCE_PREFIX = "test-submission:";
    /** 回调签名采用 HMAC-SHA256。 */
    private static final String HMAC_ALGORITHM = "HmacSHA256";
    /** 测试回调最大允许延迟；旧事件仍可能乱序，但必须是近期已签署的真实请求。 */
    private static final long MAX_AGE_HOURS = 24;
    /** 允许测试机时钟前移的最大分钟数。 */
    private static final long MAX_FUTURE_MINUTES = 5;

    private final Environment environment;
    private final ObjectMapper mapper;

    public TestReviewCallbackVerifier(Environment environment, ObjectMapper mapper) {
        this.environment = environment;
        this.mapper = mapper;
    }

    /**
     * 验证原始 body 的 HMAC 和事件时间，返回已认证的协议事实；不读取生产账号 Secret。
     */
    public PublishProviderStatusEventDTO verify(String body, String signature) {
        String secret = environment.getProperty("pip.test-review.callback-secret");
        if (secret == null || secret.isBlank() || body == null
                || body.getBytes(StandardCharsets.UTF_8).length > MAX_BODY_BYTES
                || signature == null || !signature.matches("[a-f0-9]{64}")) {
            throw invalid();
        }
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            if (!MessageDigest.isEqual(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)),
                    HexFormat.of().parseHex(signature))) {
                throw invalid();
            }
            JsonNode event = mapper.readTree(body);
            if (event == null || !event.isObject()
                    || !event.path("workspaceId").isIntegralNumber()
                    || !event.path("workspaceId").canConvertToLong()
                    || !event.path("attemptId").isIntegralNumber()
                    || !event.path("attemptId").canConvertToLong()
                    || !event.path("platformAccountId").isIntegralNumber()
                    || !event.path("platformAccountId").canConvertToLong()
                    || !event.path("providerSequence").isIntegralNumber()
                    || !event.path("providerSequence").canConvertToLong()
                    || !event.path("submissionRef").isTextual()
                    || !event.path("providerEventId").isTextual()
                    || !event.path("status").isTextual()
                    || !event.path("occurredAtUtc").isTextual()) {
                throw invalid();
            }
            String ref = event.path("submissionRef").textValue();
            if (!ref.startsWith(REFERENCE_PREFIX)) {
                throw invalid();
            }
            Instant occurred = Instant.parse(event.path("occurredAtUtc").textValue());
            Instant now = Instant.now();
            if (occurred.isBefore(now.minus(MAX_AGE_HOURS, ChronoUnit.HOURS))
                    || occurred.isAfter(now.plus(MAX_FUTURE_MINUTES, ChronoUnit.MINUTES))) {
                throw invalid();
            }
            PublishProviderStatusEnum status = null;
            for (var value : PublishProviderStatusEnum.values()) {
                if (value.getValue().equals(event.path("status").textValue())) {
                    status = value;
                    break;
                }
            }
            if (status == null || event.path("workspaceId").longValue() <= 0
                    || event.path("attemptId").longValue() <= 0 || event.path("platformAccountId").longValue() <= 0
                    || event.path("providerSequence").longValue() <= 0
                    || event.path("providerEventId").textValue().isBlank()) throw invalid();
            return new PublishProviderStatusEventDTO(
                    event.path("workspaceId").longValue(),
                    event.path("attemptId").longValue(),
                    event.path("platformAccountId").longValue(),
                    PLATFORM, ADAPTER, ref, event.path("providerEventId").textValue(),
                    event.path("providerSequence").longValue(), status,
                    LocalDateTime.ofInstant(occurred.truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC), "callback");
        } catch (BusinessException exception) {
            throw exception;
        } catch (Exception exception) {
            throw invalid();
        }
    }

    private BusinessException invalid() {
        return new BusinessException(Code.PUBLISH_PROVIDER_STATUS_INVALID);
    }
}
