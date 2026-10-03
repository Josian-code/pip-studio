package com.pip.studio.config.redis;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.config.security.CredentialCipher;
import lombok.Value;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * 平台短期 Token 的共享加密缓存和互斥封装，不拥有账号授权事实。
 * Redis 不可用时拒绝，不使用单机缓存或无锁刷新兜底。
 */
@Component
public class PlatformTokenCache {
    /** 命名空间由协议客户端按稳定身份构造，不包含 Token 或 Secret。 */
    private static final Pattern NAMESPACE_PATTERN = Pattern.compile("[a-zA-Z0-9:_-]{1,240}");
    /** Redis 缓存载荷上限，单位：字符。 */
    private static final int MAX_ENVELOPE_LENGTH = 100_000;
    /** 防止 Token 在传输途中临近过期，提前失效窗口，单位：秒。 */
    private static final long EXPIRY_SKEW_SECONDS = 30;
    /** 短期平台 Token 最长存储期限，单位：秒；更长的授权不属于此缓存。 */
    private static final long MAX_TTL_SECONDS = 86_400;
    /** 缓存加密上下文用途，不与数据库凭据上下文互换。 */
    private static final String CACHE_CONTEXT = "pip-studio.platform-access-token";

    private final ObjectProvider<RedissonClient> redisProvider;
    private final CredentialCipher cipher;

    public PlatformTokenCache(ObjectProvider<RedissonClient> redisProvider, CredentialCipher cipher) {
        this.redisProvider = redisProvider;
        this.cipher = cipher;
    }

    /**
     * 读取当前命名空间的未过期 Token；只接受当前加密协议，不读取旧明文缓存。
     *
     * @param namespace 包含策略、空间、账号及授权版本的无秘密命名空间
     * @return 短暂内部 Token，未命中或已过期时为空
     */
    public CachedToken get(String namespace) {
        requireNamespace(namespace);
        String value;
        try {
            value = redis().<String>getBucket(RedisConstant.PLATFORM_ACCESS_TOKEN + namespace).get();
        } catch (BusinessException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new BusinessException(Code.SHARED_TOKEN_CACHE_UNAVAILABLE);
        }
        if (value == null) {
            return null;
        }
        if (value.length() > MAX_ENVELOPE_LENGTH) {
            throw new BusinessException(Code.SECRET_CIPHERTEXT_INVALID);
        }
        JsonNode envelope = JsonPayloads.parseJson(value);
        if (envelope == null || !envelope.isObject()
                || !CredentialCipher.FORMAT.equals(envelope.path("format").asText())
                || !envelope.path("keyId").isTextual() || !envelope.path("ciphertext").isTextual()
                || !envelope.path("expiresAt").isIntegralNumber()
                || !envelope.path("expiresAt").canConvertToLong()) {
            throw new BusinessException(Code.SECRET_CIPHERTEXT_INVALID);
        }
        Instant expiresAt = Instant.ofEpochMilli(envelope.path("expiresAt").asLong());
        if (expiresAt.isAfter(Instant.now().plusSeconds(MAX_TTL_SECONDS))) {
            throw new BusinessException(Code.SECRET_CIPHERTEXT_INVALID);
        }
        if (!expiresAt.isAfter(Instant.now().plusSeconds(EXPIRY_SKEW_SECONDS))) {
            return null;
        }
        String keyId = envelope.path("keyId").asText();
        String token = cipher.decrypt(envelope.path("ciphertext").asText(), keyId, context(namespace, keyId, expiresAt));
        if (token == null || token.isBlank()) {
            throw new BusinessException(Code.SECRET_CIPHERTEXT_INVALID);
        }
        CachedToken result = new CachedToken(token, expiresAt);
        return result.isUsable() ? result : null;
    }

    /**
     * 将 Token 加密后写入共享缓存；TTL 不超过其真实有效期，不持久化账号状态。
     *
     * @param namespace 无秘密命名空间
     * @param token 仅在调用期间可见的明文 Token
     * @param expiresAt 平台返回的实际 Token 过期时间
     */
    public void put(String namespace, String token, Instant expiresAt) {
        requireNamespace(namespace);
        if (expiresAt == null || expiresAt.isAfter(Instant.now().plusSeconds(MAX_TTL_SECONDS))) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        String keyId = cipher.activeKeyId();
        String encrypted = cipher.encrypt(token, keyId, context(namespace, keyId, expiresAt));
        String envelope = JsonPayloads.objectNode().put("format", CredentialCipher.FORMAT)
                .put("keyId", keyId).put("ciphertext", encrypted).put("expiresAt", expiresAt.toEpochMilli()).toString();
        long ttlSeconds = Duration.between(Instant.now(), expiresAt).getSeconds() - EXPIRY_SKEW_SECONDS;
        if (ttlSeconds <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        try {
            redis().<String>getBucket(RedisConstant.PLATFORM_ACCESS_TOKEN + namespace).set(envelope, ttlSeconds, TimeUnit.SECONDS);
        } catch (BusinessException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new BusinessException(Code.SHARED_TOKEN_CACHE_UNAVAILABLE);
        }
    }

    /**
     * 清除指定版本缓存，不撤销平台授权；失效后不能继续使用该版本发起新业务。
     *
     * @param namespace 明确的无秘密命名空间
     */
    public void invalidate(String namespace) {
        requireNamespace(namespace);
        try {
            redis().getBucket(RedisConstant.PLATFORM_ACCESS_TOKEN + namespace).delete();
        } catch (BusinessException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new BusinessException(Code.SHARED_TOKEN_CACHE_UNAVAILABLE);
        }
    }

    /**
     * 获取跨实例刷新锁。外部调用超时必须短于租约，不允许锁失败后绕过执行。
     *
     * @param namespace 当前 Token 命名空间
     * @param waitMillis 等待上限，单位：毫秒
     * @param leaseMillis 锁租约，单位：毫秒
     * @return 必须通过 try-with-resources 释放的租约
     * @throws InterruptedException 等待被取消时抛出
     */
    public RefreshLease acquire(String namespace, long waitMillis, long leaseMillis) throws InterruptedException {
        requireNamespace(namespace);
        cipher.activeKeyId();
        if (waitMillis < 0 || leaseMillis <= waitMillis) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        try {
            RLock lock = redis().getLock(RedisConstant.PLATFORM_ACCESS_TOKEN_LOCK + namespace);
            if (!lock.tryLock(waitMillis, leaseMillis, TimeUnit.MILLISECONDS)) {
                throw new BusinessException(Code.PLATFORM_TOKEN_REFRESH_BUSY);
            }
            return new RefreshLease(lock);
        } catch (BusinessException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new BusinessException(Code.SHARED_TOKEN_CACHE_UNAVAILABLE);
        }
    }

    private RedissonClient redis() {
        RedissonClient client = redisProvider.getIfAvailable();
        if (client == null) {
            throw new BusinessException(Code.SHARED_TOKEN_CACHE_UNAVAILABLE);
        }
        return client;
    }

    private byte[] context(String namespace, String keyId, Instant expiresAt) {
        return JsonPayloads.toJsonString(List.of(CACHE_CONTEXT, namespace, CredentialCipher.FORMAT, keyId, expiresAt.toEpochMilli()))
                .getBytes(StandardCharsets.UTF_8);
    }

    private void requireNamespace(String namespace) {
        if (namespace == null || !NAMESPACE_PATTERN.matcher(namespace).matches()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
    }

    /** 缓存读取的短生命周期结果；日志和 JSON 不输出 Token。 */
    @Value
    public static class CachedToken {
        @JsonIgnore
        @lombok.ToString.Exclude
        String token;
        Instant expiresAt;

        /** 仅判断传输安全余量，不表示账号授权有效；不作为 JSON 业务字段。 */
        @JsonIgnore
        public boolean isUsable() {
            return token != null && !token.isBlank() && expiresAt != null
                    && expiresAt.isAfter(Instant.now().plusSeconds(EXPIRY_SKEW_SECONDS));
        }
    }

    /** 不将 Redisson SDK 对象暴露给业务或协议客户端。 */
    public static final class RefreshLease implements AutoCloseable {
        private final RLock lock;

        private RefreshLease(RLock lock) {
            this.lock = lock;
        }

        /** 校验锁仍属于本次刷新，租约丢失后不能写入缓存。 */
        public void requireHeld() {
            try {
                if (!lock.isHeldByCurrentThread()) {
                    throw new BusinessException(Code.PLATFORM_TOKEN_REFRESH_BUSY);
                }
            } catch (BusinessException exception) {
                throw exception;
            } catch (RuntimeException exception) {
                throw new BusinessException(Code.SHARED_TOKEN_CACHE_UNAVAILABLE);
            }
        }

        /** 仅释放自己的锁；清理失败由有限 TTL 回收，不覆盖原始协议异常。 */
        @Override
        public void close() {
            try {
                if (lock.isHeldByCurrentThread()) {
                    lock.unlock();
                }
            } catch (RuntimeException ignored) {
                // 有限租约自动回收，不能以清理异常覆盖主业务的结果。
            }
        }
    }
}
