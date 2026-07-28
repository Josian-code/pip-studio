package com.pip.studio.module.ai.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.ai.model.dto.ModelCatalogItemDTO;
import com.pip.studio.module.external.ai.client.ModelCatalogClient;
import com.pip.studio.module.ai.model.form.ModelCatalogFetchForm;
import com.pip.studio.module.ai.model.vo.ModelCatalogItemVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 模型列表获取服务，负责通过后端代理查询第三方模型目录。
 */
@Service
@RequiredArgsConstructor
public class ModelCatalogFetchService {

    /**
     * 已知 Anthropic 兼容子路径，顺序和 cc-switch 的 model_fetch.rs 保持一致。
     */
    private static final String[] KNOWN_COMPAT_SUFFIXES = {
            "/api/claudecode",
            "/api/anthropic",
            "/apps/anthropic",
            "/api/coding",
            "/claudecode",
            "/anthropic",
            "/step_plan",
            "/coding",
            "/claude"
    };

    private final ModelCatalogClient modelCatalogClient;

    /**
     * 获取模型列表。请求会携带用户提供的 API Key，但响应只返回模型 ID 和 ownedBy 摘要。
     *
     * @param form 模型列表请求
     * @return 可选模型列表
     */
    public List<ModelCatalogItemVO> fetchModels(ModelCatalogFetchForm form) {
        String baseUrl = text(form == null ? null : form.getBaseUrl()).replaceAll("/+$", "");
        String apiKey = text(form == null ? null : form.getApiKey());
        String userAgent = text(form == null ? null : form.getUserAgent());
        if (baseUrl.isBlank() || apiKey.isBlank()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        requireHttpUrl(baseUrl);
        List<String> candidates = modelEndpointCandidates(form, baseUrl);
        return modelCatalogClient.fetchModels(candidates, apiKey, userAgent)
                .stream()
                .map(this::toVO)
                .toList();
    }

    List<String> modelEndpointCandidates(ModelCatalogFetchForm form, String baseUrl) {
        LinkedHashSet<String> candidates = new LinkedHashSet<>();
        String modelsUrl = text(form == null ? null : form.getModelsUrl());
        String normalizedBaseUrl = text(baseUrl).replaceAll("/+$", "");
        if (!modelsUrl.isBlank()) {
            requireHttpUrl(modelsUrl);
            candidates.add(modelsUrl);
            return candidates.stream().filter((item) -> !item.isBlank()).toList();
        }
        if (Boolean.TRUE.equals(form == null ? null : form.getFullUrl())) {
            candidates.add(deriveModelsUrlFromFullUrl(normalizedBaseUrl));
            return candidates.stream().filter((item) -> !item.isBlank()).toList();
        }
        if (endsWithVersionSegment(normalizedBaseUrl)) {
            candidates.add(appendPath(normalizedBaseUrl, "/models"));
            if (!normalizedBaseUrl.endsWith("/v1")) {
                candidates.add(appendPath(normalizedBaseUrl, "/v1/models"));
            }
        } else {
            candidates.add(appendPath(normalizedBaseUrl, "/v1/models"));
        }
        String stripped = stripKnownCompatibilitySuffix(normalizedBaseUrl);
        if (!stripped.isBlank() && !stripped.equals(normalizedBaseUrl) && stripped.contains("://")) {
            candidates.add(appendPath(stripped, "/v1/models"));
            candidates.add(appendPath(stripped, "/models"));
        }
        return candidates.stream().filter((item) -> !item.isBlank()).toList();
    }

    private String appendPath(String baseUrl, String path) {
        String normalized = text(baseUrl).replaceAll("/+$", "");
        return normalized + path;
    }

    private String stripKnownCompatibilitySuffix(String baseUrl) {
        String normalized = text(baseUrl).replaceAll("/+$", "");
        for (String suffix : KNOWN_COMPAT_SUFFIXES) {
            if (normalized.endsWith(suffix)) {
                return normalized.substring(0, normalized.length() - suffix.length()).replaceAll("/+$", "");
            }
        }
        return normalized;
    }

    private boolean endsWithVersionSegment(String url) {
        String last = text(url).replaceAll("/+$", "");
        int index = last.lastIndexOf('/');
        String segment = index >= 0 ? last.substring(index + 1) : last;
        if (!segment.startsWith("v") || segment.length() <= 1) {
            return false;
        }
        for (int i = 1; i < segment.length(); i++) {
            if (!Character.isDigit(segment.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private String deriveModelsUrlFromFullUrl(String url) {
        String normalized = text(url).replaceAll("/+$", "");
        int v1Index = normalized.indexOf("/v1/");
        if (v1Index >= 0) {
            return normalized.substring(0, v1Index) + "/v1/models";
        }
        int lastSlash = normalized.lastIndexOf('/');
        int schemeIndex = normalized.indexOf("://");
        if (lastSlash > schemeIndex + 2) {
            return normalized.substring(0, lastSlash) + "/v1/models";
        }
        throw new BusinessException(Code.PARAM_VERIFY_FAILED);
    }

    private void requireHttpUrl(String url) {
        try {
            URI uri = URI.create(text(url));
            String scheme = text(uri.getScheme()).toLowerCase();
            if (uri.getHost() == null || (!"http".equals(scheme) && !"https".equals(scheme))) {
                throw new BusinessException(Code.MODEL_CATALOG_URL_INVALID);
            }
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(Code.MODEL_CATALOG_URL_INVALID, ex);
        }
    }

    private String text(Object value) {
        if (value == null) {
            return "";
        }
        return String.valueOf(value).trim();
    }

    private ModelCatalogItemVO toVO(ModelCatalogItemDTO item) {
        return ModelCatalogItemVO.builder()
                .id(item.id())
                .ownedBy(item.ownedBy())
                .build();
    }
}
