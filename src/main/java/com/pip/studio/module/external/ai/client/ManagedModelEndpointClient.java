package com.pip.studio.module.external.ai.client;

import cn.hutool.crypto.digest.DigestUtil;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.ModelConnectionProtocolEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.ai.model.dto.ManagedModelEndpointRefDTO;
import com.pip.studio.module.external.ai.config.ManagedModelEndpointProperties;
import com.pip.studio.module.external.ai.config.SystemModelBindings;
import com.pip.studio.module.external.ai.model.dto.ManagedTextCallRequestDTO;
import com.pip.studio.module.external.ai.model.dto.ManagedTextCallResultDTO;
import com.pip.studio.module.external.ai.model.dto.ManagedImageCallRequestDTO;
import com.pip.studio.module.external.ai.model.dto.ManagedImageCallResultDTO;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.net.URI;

/** 描述固定部署绑定并执行显式托管协议，不保存业务默认、不接受任意目标地址或业务账本凭证。 */
@Component
@RequiredArgsConstructor
public class ManagedModelEndpointClient {
    /** 部署引用与规范化身份摘要的格式版本。 */
    private static final String IDENTITY_FORMAT = "managed-model-endpoint-v1";
    /** 稳定引用格式，避免配置路径或秘密被用作引用。 */
    private static final String REFERENCE_PATTERN = "[a-z][a-z0-9_.-]{0,63}";
    /** 基础地址的字符上限。 */
    private static final int MAX_BASE_URL_LENGTH = 2048;
    /** 有效网络端口上限。 */
    private static final int MAX_PORT = 65535;

    private final ManagedModelEndpointProperties properties;
    private final SystemModelBindings bindings;
    private final ManagedTextModelTransport textTransport;
    private final ManagedImageModelTransport imageTransport;
    private final Validator validator;

    /**
     * 获取一个端点的非秘密本地描述；没有部署时拒绝，不回退到默认供应商。
     *
     * @param endpointRef 由策略绑定的稳定部署引用
     * @return 端点身份及配置完整度；不会解析 DNS、请求供应商或返回密钥
     */
    public ManagedModelEndpointRefDTO describe(String endpointRef) {
        if (SystemModelBindings.owns(endpointRef)) {
            var meta=bindings.describe(endpointRef);
            var protocol=ModelConnectionProtocolEnum.fromValue(meta.protocol());
            return descriptor(endpointRef, protocol, normalizedBaseUrl(meta.baseUrl()), meta.keyConfigured() && (!protocol.isSecretRequired() || meta.secretConfigured()));
        }
        return describe(endpointRef, endpoint(endpointRef));
    }

    /**
     * 使用已批准调用的固定部署引用发送一次非流式文本请求，不重试或跨模型回退。
     *
     * @param request AI Owner 绑定的明确输入，调用前必须提交步骤许可
     * @return 文本和终态证据，协议失败同样返回证据；配置拒绝发生在发送之前
     */
    public ManagedTextCallResultDTO invokeText(ManagedTextCallRequestDTO request) {
        if (request == null || !validator.validate(request).isEmpty()
                || (long) request.systemPrompt().length() + request.userPrompt().length() > request.maxInputCharacters()
                || (request.temperature() != null && !Double.isFinite(request.temperature()))) {
            throw new BusinessException(Code.MODEL_SELECTION_INVALID);
        }
        var endpoint = endpoint(request.endpointRef());
        var descriptor = describe(request.endpointRef(), endpoint);
        if (descriptor.protocol() != ModelConnectionProtocolEnum.TEXT_OPENAI || !descriptor.credentialConfigured()
                || !descriptor.identityHash().equals(request.endpointIdentityHash())) {
            throw new BusinessException(Code.MANAGED_MODEL_ENDPOINT_UNAVAILABLE);
        }
        return textTransport.call(request, endpoint.baseUrl(), endpoint.apiKey());
    }

    /**
     * 执行一次固定 OpenAI 图片协议；调用方必须先持久取得预算步骤许可。
     * 本方法不授予调用许可、保存原图或结算费用，也不提供 HTTP 创作入口。
     *
     * @param request 原策略冻结的输入及部署身份
     * @return 一张原图及无正文观测；失败或缺字节时不得据此判定免费
     */
    public ManagedImageCallResultDTO invokeImage(ManagedImageCallRequestDTO request) {
        if (request == null || !validator.validate(request).isEmpty()
                || request.prompt().length() > request.maxInputCharacters()
                || (request.referenceImage() == null) != (request.referenceContentType() == null)
                || request.referenceImage() != null && (request.referenceImage().length == 0
                    || request.referenceImage().length > 10_000_000)) {
            throw new BusinessException(Code.MODEL_SELECTION_INVALID);
        }
        var endpoint = endpoint(request.endpointRef());
        var descriptor = describe(request.endpointRef(), endpoint);
        if (descriptor.protocol() != ModelConnectionProtocolEnum.IMAGE_OPENAI || !descriptor.credentialConfigured()
                || !descriptor.identityHash().equals(request.endpointIdentityHash())) {
            throw new BusinessException(Code.MANAGED_MODEL_ENDPOINT_UNAVAILABLE);
        }
        return imageTransport.call(request, endpoint.baseUrl(), endpoint.apiKey());
    }

    private BoundEndpoint endpoint(String endpointRef) {
        if (SystemModelBindings.owns(endpointRef)) {
            var bound = bindings.read(endpointRef);
            var protocol = ModelConnectionProtocolEnum.fromValue(bound.protocol());
            return new BoundEndpoint(protocol, normalizedBaseUrl(bound.baseUrl()), bound.apiKey(), bound.apiSecret());
        }
        if (endpointRef == null || !endpointRef.matches(REFERENCE_PATTERN) || properties.getEndpoints() == null) {
            throw new BusinessException(Code.MANAGED_MODEL_ENDPOINT_UNAVAILABLE);
        }
        var endpoint = properties.getEndpoints().get(endpointRef);
        if (endpoint == null || endpoint.getProtocol() == null) {
            throw new BusinessException(Code.MANAGED_MODEL_ENDPOINT_UNAVAILABLE);
        }
        return new BoundEndpoint(endpoint.getProtocol(), normalizedBaseUrl(endpoint.getBaseUrl()),
                endpoint.getApiKey(), endpoint.getApiSecret());
    }

    private ManagedModelEndpointRefDTO describe(String endpointRef, BoundEndpoint endpoint) {
        String baseUrl = endpoint.baseUrl();
        var protocol = endpoint.protocol();
        boolean configured = present(endpoint.apiKey()) && (!protocol.isSecretRequired() || present(endpoint.apiSecret()));
        return descriptor(endpointRef, protocol, baseUrl, configured);
    }

    private ManagedModelEndpointRefDTO descriptor(String endpointRef, ModelConnectionProtocolEnum protocol, String baseUrl, boolean configured) {
        String identity = IDENTITY_FORMAT + "\n" + endpointRef + "\n" + protocol.getValue() + "\n" + baseUrl;
        return new ManagedModelEndpointRefDTO(endpointRef, protocol, DigestUtil.sha256Hex(identity), configured);
    }

    /** 只做部署地址结构校验，不能当作普通用户 URL 的 SSRF 防护器。 */
    private String normalizedBaseUrl(String value) {
        if (value == null || value.length() > MAX_BASE_URL_LENGTH || !value.equals(value.strip())) {
            throw new BusinessException(Code.MANAGED_MODEL_ENDPOINT_UNAVAILABLE);
        }
        try {
            URI uri = URI.create(value);
            if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getHost().isBlank()
                    || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
                    || uri.getPort() == 0 || uri.getPort() > MAX_PORT || uri.isOpaque()) {
                throw new BusinessException(Code.MANAGED_MODEL_ENDPOINT_UNAVAILABLE);
            }
            return uri.normalize().toASCIIString().replaceAll("/+$", "");
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(Code.MANAGED_MODEL_ENDPOINT_UNAVAILABLE);
        }
    }

    private boolean present(String value) {
        return value != null && !value.isBlank();
    }

    /** 单次解析后不再读取可变配置；秘密和校验过的目标只在 external 内部使用。 */
    private record BoundEndpoint(ModelConnectionProtocolEnum protocol, String baseUrl, String apiKey, String apiSecret) {
        @Override
        public String toString() {
            return "BoundEndpoint[redacted]";
        }
    }
}
