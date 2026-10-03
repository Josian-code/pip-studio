package com.pip.studio.module.external.publish.wechat.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BaseException;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.account.client.WechatAccessTokenClient;
import com.pip.studio.module.external.publish.client.PlatformApplicationProbe;
import com.pip.studio.module.external.publish.model.dto.PlatformApplicationProbeRequestDTO;
import com.pip.studio.module.external.publish.model.dto.PlatformApplicationProbeResultDTO;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.regex.Pattern;

/**
 * 微信公众号平台级接入应用探测器。
 *
 * <p>平台应用使用受控的 {@code env:NAME} 引用，环境变量值必须是
 * {@code {"appId":"wx...","secret":"..."}}。探测只验证官方 Token 握手，
 * 不返回 Token、不写租户账号、不把 Secret 写入日志或诊断结果。</p>
 */
@Component
public final class WechatPlatformApplicationProbe implements PlatformApplicationProbe {
    private static final String PLATFORM_KEY = "wechat_mp";
    private static final String AUTH_TYPE = "appCredential";
    private static final String ENV_PREFIX = "env:";
    private static final Pattern ENV_NAME = Pattern.compile("[A-Z][A-Z0-9_]{1,127}");

    private final WechatAccessTokenClient tokens;
    private final Environment environment;

    public WechatPlatformApplicationProbe(WechatAccessTokenClient tokens, Environment environment) {
        this.tokens = tokens;
        this.environment = environment;
    }

    @Override
    public String probeKey() {
        return "wechat_mp_app_secret";
    }

    @Override
    public boolean supports(String platformKey, String authType) {
        return PLATFORM_KEY.equals(platformKey) && AUTH_TYPE.equals(authType);
    }

    @Override
    public PlatformApplicationProbeResultDTO probe(PlatformApplicationProbeRequestDTO request)
            throws InterruptedException {
        LocalDateTime checkedAt = utcNow();
        if (request == null || !supports(request.platformKey(), request.authType())) {
            return result("unavailable", "wechat_probe_not_supported", "当前应用授权方式不适用微信公众号",
                    checkedAt);
        }
        Credentials credentials = resolve(request.credentialRef());
        if (credentials == null) {
            return result("fault", "wechat_probe_credential_missing",
                    "微信公众号应用凭据引用不可用，请配置受控环境凭据", checkedAt);
        }
        try {
            Instant expiresAt = tokens.probe(credentials.appId(), credentials.secret());
            String suffix = expiresAt == null ? "" : "，Token 握手有效期至 " + expiresAt;
            return result("healthy", "wechat_probe_succeeded", "微信公众号官方 Token 握手成功" + suffix, checkedAt);
        } catch (BusinessException failure) {
            return result(status(failure), reason(failure), message(failure), checkedAt);
        } catch (RuntimeException failure) {
            return result("unknown", "wechat_probe_failed", "微信公众号应用探测执行失败", checkedAt);
        }
    }

    static Credentials parseCredentials(String raw) {
        JsonNode node = JsonPayloads.parseJson(raw);
        if (node == null || !node.isObject()) {
            return null;
        }
        String appId = firstText(node, "appId", "appid");
        String secret = firstText(node, "secret", "appSecret", "appsecret");
        if (appId.isBlank() || secret.isBlank()) {
            return null;
        }
        return new Credentials(appId, secret);
    }

    private Credentials resolve(String credentialRef) {
        if (credentialRef == null || !credentialRef.startsWith(ENV_PREFIX)) {
            return null;
        }
        String name = credentialRef.substring(ENV_PREFIX.length()).strip();
        if (!ENV_NAME.matcher(name).matches()) {
            return null;
        }
        String raw = environment.getProperty(name);
        if (raw == null || raw.isBlank()) {
            raw = System.getenv(name);
        }
        return parseCredentials(raw);
    }

    private String status(BaseException failure) {
        if (failure.getCodeInt() != null && failure.getCodeInt() == Code.ACCOUNT_CREDENTIAL_REJECTED.getCode()) {
            return "fault";
        }
        if (failure.getCodeInt() != null
                && (failure.getCodeInt() == Code.WECHAT_AUTH_RATE_LIMITED.getCode()
                || failure.getCodeInt() == Code.WECHAT_AUTH_APPROVAL_REQUIRED.getCode())) {
            return "degraded";
        }
        return "unknown";
    }

    private String reason(BaseException failure) {
        if (failure.getCodeInt() == null) {
            return "wechat_probe_unknown";
        }
        if (failure.getCodeInt() == Code.ACCOUNT_CREDENTIAL_REJECTED.getCode()) {
            return "wechat_probe_credential_rejected";
        }
        if (failure.getCodeInt() == Code.WECHAT_IP_NOT_ALLOWED.getCode()) {
            return "wechat_probe_ip_not_allowed";
        }
        if (failure.getCodeInt() == Code.WECHAT_AUTH_RATE_LIMITED.getCode()) {
            return "wechat_probe_rate_limited";
        }
        if (failure.getCodeInt() == Code.WECHAT_AUTH_APPROVAL_REQUIRED.getCode()) {
            return "wechat_probe_approval_required";
        }
        return "wechat_probe_api_failed";
    }

    private String message(BaseException failure) {
        if (failure.getCodeInt() != null && failure.getCodeInt() == Code.ACCOUNT_CREDENTIAL_REJECTED.getCode()) {
            return "微信公众号拒绝当前应用凭据";
        }
        if (failure.getCodeInt() != null && failure.getCodeInt() == Code.WECHAT_IP_NOT_ALLOWED.getCode()) {
            return "微信公众号拒绝当前服务端 IP";
        }
        if (failure.getCodeInt() != null
                && failure.getCodeInt() == Code.WECHAT_AUTH_RATE_LIMITED.getCode()) {
            return "微信公众号 Token 探测触发平台限流";
        }
        if (failure.getCodeInt() != null
                && failure.getCodeInt() == Code.WECHAT_AUTH_APPROVAL_REQUIRED.getCode()) {
            return "微信公众号应用仍需平台审核或授权";
        }
        return "微信公众号应用探测未能确认平台状态";
    }

    private PlatformApplicationProbeResultDTO result(String status, String reason, String message,
            LocalDateTime checkedAt) {
        return new PlatformApplicationProbeResultDTO(status, reason, message, checkedAt);
    }

    private static String firstText(JsonNode node, String... names) {
        for (String name : names) {
            JsonNode value = node.path(name);
            if (value.isTextual() && !value.asText().strip().isBlank()) {
                return value.asText().strip();
            }
        }
        return "";
    }

    private static LocalDateTime utcNow() {
        return LocalDateTime.ofInstant(Instant.now(), ZoneOffset.UTC);
    }

    record Credentials(String appId, String secret) {
    }
}
