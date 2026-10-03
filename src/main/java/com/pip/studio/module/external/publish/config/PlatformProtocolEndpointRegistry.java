package com.pip.studio.module.external.publish.config;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.publish.model.dto.PlatformProtocolEndpointDescriptorDTO;
import com.pip.studio.module.external.publish.model.dto.PlatformProtocolTargetDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 本地部署目标解析，不请求 DNS/供应商；实际协议继续复用既有 HTTP 安全和固定路径。 */
@Component
@RequiredArgsConstructor
public class PlatformProtocolEndpointRegistry {
    /** 与规则稳定键一致的部署引用格式。 */
    private static final String KEY_PATTERN = "[a-zA-Z][a-zA-Z0-9_.-]{0,127}";
    /** 基础地址字符和路径前缀条数预算。 */
    private static final int MAX_URI_LENGTH = 2048;
    private static final int MAX_PATH_PREFIXES = 64;
    /** 可用 TCP 端口上限。 */
    private static final int MAX_PORT = 65535;
    /** 沿规则编码的有序 Map 规范，不使用字符串拼接身份。 */
    private static final ObjectMapper MAPPER = new ObjectMapper().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);
    private final PlatformProtocolEndpointProperties properties;
    private final Environment environment;
    private final List<PlatformProtocolTestEndpointPolicy> testPolicies;

    /** 返回无秘密代码依赖描述；允许描述停用配置，但不授予任何调用许可。 */
    public PlatformProtocolEndpointDescriptorDTO describe(String profileKey) {
        return resolve(profileKey).descriptor();
    }

    /** 调用前核对原精确协议/端点身份与当前启用控制；不执行网络或按当前默认地址兜底。 */
    public PlatformProtocolTargetDTO requireTarget(String profileKey, String protocolKey, int contractVersion,
            String expectedProfileHash) {
        var target = resolve(profileKey);
        var descriptor = target.descriptor();
        if (!descriptor.enabled() || !descriptor.protocolKey().equals(protocolKey)
                || descriptor.contractVersion() != contractVersion) throw unavailable();
        if (!descriptor.endpointProfileHash().equals(expectedProfileHash)) {
            throw new BusinessException(Code.PLATFORM_PROTOCOL_BINDING_CHANGED);
        }
        return target;
    }

    private PlatformProtocolTargetDTO resolve(String profileKey) {
        if (profileKey == null || !profileKey.matches(KEY_PATTERN) || properties.getEndpoints() == null) throw unavailable();
        var endpoint = properties.getEndpoints().get(profileKey);
        if (endpoint == null || !profileKey.equals(endpoint.getProfileKey()) || endpoint.getProtocolKey() == null
                || !endpoint.getProtocolKey().matches(KEY_PATTERN) || endpoint.getContractVersion() <= 0) throw unavailable();
        URI uri = normalizedUri(profileKey, endpoint.getBaseUri());
        var prefixes = endpoint.getAllowedPathPrefixes();
        if (prefixes == null || prefixes.isEmpty() || prefixes.size() > MAX_PATH_PREFIXES) throw unavailable();
        for (String prefix : prefixes) {
            if (prefix == null || prefix.length() > MAX_URI_LENGTH || !prefix.matches("/[a-zA-Z0-9._~/-]*")
                    || !prefix.endsWith("/") || prefix.contains("%") || prefix.contains("\\")
                    || prefix.contains("?") || prefix.contains("#") || prefix.startsWith("//")
                    || !URI.create(prefix).normalize().toString().equals(prefix)) throw unavailable();
        }
        var ordered = prefixes.stream().distinct().sorted().toList();
        if (ordered.size() != prefixes.size()) throw unavailable();
        String hash;
        try {
            var identity = Map.of("protocolKey", endpoint.getProtocolKey(),
                    "contractVersion", endpoint.getContractVersion(), "normalizedBaseUri", uri.toASCIIString(),
                    "orderedAllowedPathPrefixes", ordered);
            hash = DigestUtil.sha256Hex(MAPPER.writeValueAsString(identity));
        } catch (JsonProcessingException exception) { throw unavailable(); }
        var descriptor = new PlatformProtocolEndpointDescriptorDTO(profileKey, endpoint.getProtocolKey(),
                endpoint.getContractVersion(), hash, endpoint.isEnabled());
        return new PlatformProtocolTargetDTO(descriptor, uri, ordered);
    }

    private URI normalizedUri(String profileKey, String value) {
        if (value == null || value.length() > MAX_URI_LENGTH || !value.equals(value.strip())) throw unavailable();
        try {
            URI uri = URI.create(value);
            if ((!"https".equals(uri.getScheme()) && !"http".equals(uri.getScheme()))
                    || uri.isOpaque() || uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                    || uri.getRawFragment() != null || uri.getPort() == 0 || uri.getPort() > MAX_PORT
                    || uri.getRawPath().contains("%") || !uri.normalize().equals(uri)) throw unavailable();
            boolean test = environment.acceptsProfiles(Profiles.of("test & !prod"))
                    && testPolicies.stream().anyMatch(policy -> policy.allows(profileKey, uri));
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            boolean explicitDomain = host.matches("[a-z0-9][a-z0-9.-]*[a-z0-9]") && host.contains(".")
                    && host.chars().anyMatch(character -> character >= 'a' && character <= 'z');
            if (!test && (!"https".equals(uri.getScheme()) || !explicitDomain || host.contains(".."))) throw unavailable();
            return new URI(uri.getScheme().toLowerCase(Locale.ROOT), null, host, uri.getPort(), uri.getPath(), null, null);
        } catch (IllegalArgumentException | java.net.URISyntaxException exception) { throw unavailable(); }
    }

    private BusinessException unavailable() { return new BusinessException(Code.PLATFORM_PROTOCOL_ENDPOINT_UNAVAILABLE); }
}
