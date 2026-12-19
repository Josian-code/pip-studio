package com.pip.studio.module.inspiration.service.subscription;

import org.springframework.stereotype.Component;

import com.pip.studio.module.external.hotspot.RssHubPublicFeed;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

/**
 * 用户订阅来源共享性判定。含凭据、签名或租户语义的 URL 只能在当前 Workspace 内复用。
 */
@Component
public class InspirationSubscriptionSourceScopePolicy {

    private static final Set<String> SENSITIVE_PARAMETER_NAMES = Set.of(
            "accesstoken",
            "apikey",
            "authorization",
            "authtoken",
            "bearertoken",
            "clientsecret",
            "code",
            "cookie",
            "credential",
            "credentials",
            "jwt",
            "oauth",
            "password",
            "passwd",
            "refreshtoken",
            "secret",
            "session",
            "sessionid",
            "sig",
            "sign",
            "signature",
            "token",
            "xamzcredential",
            "xamzsecuritytoken",
            "xamzsignature",
            "xgoogcredential",
            "xgoogsignature"
    );

    private static final Set<String> TENANT_PARAMETER_NAMES = Set.of(
            "organizationid",
            "orgid",
            "tenant",
            "tenantid",
            "workspace",
            "workspaceid"
    );

    /**
     * 判断 URL 是否必须保存为 Workspace 私有频道。
     *
     * @param sourceUrl 规范化后的订阅地址
     * @return 是否禁止创建全局共享 system 频道
     */
    public boolean requiresWorkspaceScope(String sourceUrl) {
        URI uri;
        try {
            uri = URI.create(clean(sourceUrl));
            if (sourceUrl.startsWith("rsshub://")) {
                String nested = RssHubPublicFeed.target("/" + sourceUrl.substring("rsshub://".length()));
                if (!nested.isEmpty() && requiresWorkspaceScope(nested)) return true;
            }
        } catch (Exception ignored) {
            return true;
        }
        if (!clean(uri.getRawUserInfo()).isBlank()) {
            return true;
        }
        String rawQuery = clean(uri.getRawQuery());
        if (rawQuery.isBlank()) {
            return false;
        }
        for (String pair : rawQuery.split("&")) {
            String rawName = pair == null ? "" : pair.split("=", 2)[0];
            String parameterName = normalizedParameterName(rawName);
            if (SENSITIVE_PARAMETER_NAMES.contains(parameterName)
                    || TENANT_PARAMETER_NAMES.contains(parameterName)
                    || parameterName.endsWith("token")
                    || parameterName.endsWith("secret")
                    || parameterName.endsWith("signature")) {
                return true;
            }
        }
        return false;
    }

    private String normalizedParameterName(String value) {
        String decoded;
        try {
            decoded = URLDecoder.decode(clean(value), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            decoded = clean(value);
        }
        return decoded.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
