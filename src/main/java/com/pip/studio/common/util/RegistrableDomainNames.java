package com.pip.studio.common.util;

import com.google.common.net.InternetDomainName;

import java.net.IDN;
import java.util.Locale;

/**
 * 基于 Public Suffix List 计算注册域，用于按 eTLD+1 执行来源并发隔离。
 */
public final class RegistrableDomainNames {

    private RegistrableDomainNames() {
    }

    /**
     * 将完整主机名收敛为可注册域；IP、无后缀主机和异常输入保持规范化原值。
     *
     * @param host 完整主机名或 IP
     * @return 注册域或规范化原值
     */
    public static String resolve(String host) {
        String normalized = normalizeHost(host);
        if (normalized.isBlank() || isIpLiteral(normalized)) {
            return normalized;
        }
        try {
            InternetDomainName domain = InternetDomainName.from(normalized);
            if (domain.isUnderPublicSuffix() || domain.isTopPrivateDomain()) {
                return domain.topPrivateDomain().toString();
            }
            if (domain.isUnderRegistrySuffix() || domain.isTopDomainUnderRegistrySuffix()) {
                return domain.topDomainUnderRegistrySuffix().toString();
            }
        } catch (IllegalArgumentException ignored) {
            return normalized;
        }
        return normalized;
    }

    private static String normalizeHost(String host) {
        String value = JsonPayloads.valueOrEmpty(host).strip().toLowerCase(Locale.ROOT);
        if (value.startsWith("[") && value.endsWith("]")) {
            value = value.substring(1, value.length() - 1);
        }
        if (value.isBlank() || value.contains(":")) {
            return value;
        }
        try {
            return IDN.toASCII(value);
        } catch (IllegalArgumentException ignored) {
            return value;
        }
    }

    private static boolean isIpLiteral(String host) {
        return host.contains(":") || host.matches("\\d+\\.\\d+\\.\\d+\\.\\d+");
    }
}
