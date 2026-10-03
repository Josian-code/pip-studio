package com.pip.studio.module.external.account.client;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.common.rest.BoundedResponseBody;
import com.pip.studio.config.redis.PlatformTokenCache;
import com.pip.studio.module.external.account.config.WechatAccountApiProperties;
import com.pip.studio.module.external.account.model.dto.PlatformCredentialContextDTO;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

/**
 * 微信 AppID/Secret 稳定版 Token 协议，统一供连接验证和发布客户端使用。
 * 普通刷新只重新取得有效 Token，永不传 force_refresh=true，也不推导草稿写入等 scope。
 */
@Component
public class WechatAccessTokenClient {
    /** 协议缓存版本，不能与旧 GET Token 或其他授权策略复用。 */
    private static final String CACHE_NAMESPACE = "wechat_app_secret_stable_v1";
    /** 微信 AppID 格式，不用用户昵称当外部身份。 */
    private static final Pattern APP_ID_PATTERN = Pattern.compile("wx[a-zA-Z0-9]{16}");
    /** 官方当前凭据最长有效期，单位：秒，异常响应拒绝兜底。 */
    private static final long MAX_TOKEN_SECONDS = 7200;
    /** 响应与 Token 长度上限，单位：字节/字符。 */
    private static final int MAX_RESPONSE_BYTES = 65_536;
    /** AppSecret 入参上限，只用于防止异常配置体量，不代替外部验证。 */
    private static final int MAX_SECRET_LENGTH = 1024;
    /** 当前凭据授予方式。 */
    private static final String GRANT_TYPE = "client_credential";
    /** 成功 HTTP 状态。 */
    private static final int HTTP_OK = 200;
    /** 刷新锁需额外覆盖校验及缓存写入，单位：秒。 */
    private static final long LOCK_MARGIN_SECONDS = 5;
    /** 协议超时及刷新锁的部署配置上限，避免误配置形成无界等待。 */
    private static final Duration MAX_DURATION = Duration.ofMinutes(5);
    /** 超时及锁租约至少为一毫秒，不接受换算后变成零的值。 */
    private static final Duration MIN_DURATION = Duration.ofMillis(1);

    private final PlatformTokenCache tokenCache;
    private final HttpClient httpClient;
    private final URI tokenUri;
    private final Duration requestTimeout;
    private final Duration lockWait;
    private final Duration lockLease;

    public WechatAccessTokenClient(PlatformTokenCache tokenCache, WechatAccountApiProperties properties) {
        this.tokenCache = tokenCache;
        this.tokenUri = validatedTokenUri(properties);
        this.requestTimeout = properties.getRequestTimeout();
        this.lockWait = properties.getLockWait();
        this.lockLease = properties.getLockLease();
        this.httpClient = HttpClient.newBuilder().connectTimeout(properties.getConnectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER).build();
    }

    /**
     * 取得当前账号版本的 Token；验证时绕过共享缓存，但不强制使平台原 Token 失效。
     *
     * @param context 明确的空间、账号、身份和授权版本
     * @param appId 账号 AppID
     * @param secret 仅在此次协议调用中使用的秘密
     * @param revalidate true 表示向平台重新核实凭据，不能使用旧缓存证明验证成功
     * @return 短生命周期 Token 及其过期时间，禁止进入普通 DTO/日志/Job 输入输出
     * @throws InterruptedException 网络或锁等待被取消时抛出
     */
    public PlatformTokenCache.CachedToken accessToken(PlatformCredentialContextDTO context, String appId, String secret,
                                                     boolean revalidate) throws InterruptedException {
        String namespace = namespace(context, appId);
        if (secret == null || secret.isBlank() || secret.length() > MAX_SECRET_LENGTH) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_UNAVAILABLE);
        }
        if (!revalidate) {
            var cached = tokenCache.get(namespace);
            if (cached != null) {
                return cached;
            }
        }
        try (var lease = tokenCache.acquire(namespace, lockWait.toMillis(), lockLease.toMillis())) {
            if (!revalidate) {
                var cached = tokenCache.get(namespace);
                if (cached != null) {
                    return cached;
                }
            } else {
                // 验证失败时也不能留下此前版本的“验证成功”缓存供后续请求继续使用。
                tokenCache.invalidate(namespace);
            }
            var result = fetchToken(appId, secret);
            lease.requireHeld();
            tokenCache.put(namespace, result.getToken(), result.getExpiresAt());
            lease.requireHeld();
            if (!result.isUsable()) {
                throw new BusinessException(Code.WECHAT_API_FAILED);
            }
            return result;
        }
    }

    /**
     * 验证平台级 AppID/Secret，不写入租户 Token 缓存。
     *
     * <p>后台平台应用没有 Workspace 账号上下文，不能复用账号发布缓存；
     * 这里只执行一次官方 Token 握手，并仅返回过期时间。</p>
     */
    public Instant probe(String appId, String secret) throws InterruptedException {
        String normalizedAppId = appId == null ? null : appId.strip();
        validateAppCredentials(normalizedAppId, secret);
        return fetchToken(normalizedAppId, secret).getExpiresAt();
    }

    /**
     * 清除明确账号授权版本的 Token 缓存，不代表撤销外部授权。
     *
     * @param context 旧授权版本上下文
     * @param appId 该版本对应的 AppID
     */
    public void invalidate(PlatformCredentialContextDTO context, String appId) {
        tokenCache.invalidate(namespace(context, appId));
    }

    /** 容器停止时取消未完成的协议请求，不等待远端正文无限结束。 */
    @PreDestroy
    public void shutdown() {
        httpClient.shutdownNow();
    }

    private PlatformTokenCache.CachedToken fetchToken(String appId, String secret) throws InterruptedException {
        String body = JsonPayloads.objectNode().put("grant_type", GRANT_TYPE)
                .put("appid", appId).put("secret", secret).put("force_refresh", false).toString();
        HttpRequest request = HttpRequest.newBuilder(tokenUri).timeout(requestTimeout)
                .header("Content-Type", "application/json; charset=utf-8").POST(HttpRequest.BodyPublishers.ofString(body)).build();
        Instant started = Instant.now();
        var pending = httpClient.sendAsync(request, BoundedResponseBody.bytes(MAX_RESPONSE_BYTES));
        try {
            // Future 在有界正文读取完成后结束；超时同时取消网络交换，不只停止业务线程等待。
            HttpResponse<byte[]> response = pending.get(requestTimeout.toMillis(), TimeUnit.MILLISECONDS);
            if (response.statusCode() != HTTP_OK) {
                throw new BusinessException(Code.WECHAT_API_FAILED);
            }
            JsonNode result = JsonPayloads.parseJson(new String(response.body(), StandardCharsets.UTF_8));
            if (result == null || !result.isObject()) {
                throw new BusinessException(Code.WECHAT_API_FAILED);
            }
            rejectProviderError(result.path("errcode"));
            JsonNode lifetime = result.path("expires_in");
            String token = result.path("access_token").isTextual() ? result.path("access_token").asText() : "";
            if (token.isBlank() || token.length() > MAX_RESPONSE_BYTES || !lifetime.isIntegralNumber()
                    || !lifetime.canConvertToLong() || lifetime.asLong() <= 0 || lifetime.asLong() > MAX_TOKEN_SECONDS) {
                throw new BusinessException(Code.WECHAT_API_FAILED);
            }
            var fetched = new PlatformTokenCache.CachedToken(token, started.plusSeconds(lifetime.asLong()));
            if (!fetched.isUsable()) {
                throw new BusinessException(Code.WECHAT_API_FAILED);
            }
            return fetched;
        } catch (ExecutionException | TimeoutException exception) {
            // 不持久化网络异常详情，URI/请求体及平台原始响应均不得进入业务错误。
            throw new BusinessException(Code.WECHAT_API_FAILED);
        } finally {
            pending.cancel(true);
        }
    }

    private void validateAppCredentials(String appId, String secret) {
        if (appId == null || !APP_ID_PATTERN.matcher(appId.strip()).matches()
                || secret == null || secret.isBlank() || secret.length() > MAX_SECRET_LENGTH) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_UNAVAILABLE);
        }
    }

    private void rejectProviderError(JsonNode code) {
        if (code.isMissingNode()) {
            return;
        }
        if (!code.isIntegralNumber() || !code.canConvertToInt()) {
            throw new BusinessException(Code.WECHAT_API_FAILED);
        }
        switch (code.asInt()) {
            case 0 -> { }
            case 40001, 40013, 40125, 40243, 41002, 41004, 50007 ->
                    throw new BusinessException(Code.ACCOUNT_CREDENTIAL_REJECTED);
            case 40164 -> throw new BusinessException(Code.WECHAT_IP_NOT_ALLOWED);
            case 45009, 45011 -> throw new BusinessException(Code.WECHAT_AUTH_RATE_LIMITED);
            case 89503, 89506, 89507 -> throw new BusinessException(Code.WECHAT_AUTH_APPROVAL_REQUIRED);
            default -> throw new BusinessException(Code.WECHAT_API_FAILED);
        }
    }

    private String namespace(PlatformCredentialContextDTO context, String appId) {
        if (context == null || !context.isComplete() || appId == null || !APP_ID_PATTERN.matcher(appId).matches()) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_UNAVAILABLE);
        }
        return CACHE_NAMESPACE + ":" + context.workspaceId() + ":" + context.accountId() + ":"
                + context.identityVersion() + ":" + context.authVersion() + ":" + DigestUtil.sha256Hex(appId);
    }

    private URI validatedTokenUri(WechatAccountApiProperties config) {
        URI uri;
        try {
            uri = URI.create(config.getStableTokenUrl());
        } catch (RuntimeException exception) {
            throw new IllegalStateException("微信 Token 服务地址配置无效");
        }
        if (!"https".equals(uri.getScheme()) || !"api.weixin.qq.com".equals(uri.getHost())
                || !"/cgi-bin/stable_token".equals(uri.getPath()) || uri.getUserInfo() != null
                || uri.getQuery() != null || uri.getFragment() != null || (uri.getPort() != -1 && uri.getPort() != 443)
                || !validDuration(config.getConnectTimeout()) || !validDuration(config.getRequestTimeout())
                || !validDuration(config.getLockLease()) || config.getLockWait() == null
                || config.getLockWait().isNegative() || config.getLockWait().compareTo(MAX_DURATION) > 0
                || config.getLockLease().compareTo(config.getLockWait()) <= 0
                || config.getLockLease().compareTo(config.getRequestTimeout().plus(config.getConnectTimeout()).plusSeconds(LOCK_MARGIN_SECONDS)) <= 0) {
            throw new IllegalStateException("微信 Token 超时、锁或官方地址配置无效");
        }
        return uri;
    }

    private boolean validDuration(Duration duration) {
        return duration != null && duration.compareTo(MIN_DURATION) >= 0 && duration.compareTo(MAX_DURATION) <= 0;
    }
}
