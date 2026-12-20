package com.pip.studio.module.external.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.ai.model.dto.ModelCatalogItemDTO;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 模型列表外部 HTTP 客户端，负责请求第三方 /models 端点并解析 OpenAI 兼容响应。
 */
@Component
public class ModelCatalogClient {

    /**
     * 模型列表请求超时时间。
     */
    private static final int MODEL_CATALOG_TIMEOUT_SECONDS = 15;
    /**
     * 拉取模型列表时默认使用的 User-Agent，避免部分上游拒绝 Java 默认客户端标识。
     */
    private static final String DEFAULT_USER_AGENT = "PipStudio/ModelCatalog";
    /**
     * 模型列表错误响应体最大保留长度，对齐 cc-switch，避免 HTML 错误页撑大 message。
     */
    private static final int ERROR_BODY_MAX_CHARS = 512;
    /**
     * 需要继续尝试下一个候选端点的 HTTP 404。
     */
    private static final int HTTP_NOT_FOUND = 404;
    /**
     * 需要继续尝试下一个候选端点的 HTTP 405。
     */
    private static final int HTTP_METHOD_NOT_ALLOWED = 405;
    /**
     * API Key 无效或无权限。
     */
    private static final int HTTP_UNAUTHORIZED = 401;
    /**
     * API Key 无权限或供应商拒绝访问。
     */
    private static final int HTTP_FORBIDDEN = 403;

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(MODEL_CATALOG_TIMEOUT_SECONDS))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    /**
     * 按候选端点顺序获取模型列表。
     *
     * @param candidates 模型列表候选端点
     * @param apiKey     API Key
     * @param userAgent  自定义 User-Agent
     * @return 模型列表
     */
    public List<ModelCatalogItemDTO> fetchModels(List<String> candidates, String apiKey, String userAgent) {
        String lastUnavailableError = "";
        for (String candidate : candidates == null ? List.<String>of() : candidates) {
            ModelCatalogFetchResult result = requestModels(candidate, apiKey, userAgent);
            if (result.endpointUnavailable()) {
                lastUnavailableError = result.unavailableError();
                continue;
            }
            return result.models();
        }
        if (!lastUnavailableError.isBlank()) {
            throw new BusinessException(Code.MODEL_CATALOG_ENDPOINT_UNAVAILABLE, "All candidates failed: " + lastUnavailableError);
        }
        return List.of();
    }

    private ModelCatalogFetchResult requestModels(String url, String apiKey, String userAgent) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(MODEL_CATALOG_TIMEOUT_SECONDS))
                    .GET()
                    .header("Accept", "application/json")
                    .header("User-Agent", JsonPayloads.text(userAgent).isBlank() ? DEFAULT_USER_AGENT : userAgent)
                    .header("Authorization", "Bearer " + apiKey);
            HttpResponse<String> response = ModelNetworkScope.http(httpClient).send(builder.build(), HttpResponse.BodyHandlers.ofString());
            int statusCode = response.statusCode();
            if (statusCode == HTTP_NOT_FOUND || statusCode == HTTP_METHOD_NOT_ALLOWED) {
                return ModelCatalogFetchResult.unavailable(httpErrorMessage(statusCode, response.body()));
            }
            if (statusCode == HTTP_UNAUTHORIZED || statusCode == HTTP_FORBIDDEN) {
                throw new BusinessException(Code.MODEL_CATALOG_AUTH_FAILED, httpErrorMessage(statusCode, response.body()));
            }
            if (statusCode < 200 || statusCode >= 300) {
                throw new BusinessException(Code.MODEL_CATALOG_REQUEST_FAILED, httpErrorMessage(statusCode, response.body()));
            }
            return ModelCatalogFetchResult.success(parseModels(response.body()));
        } catch (BusinessException ex) {
            throw ex;
        } catch (HttpTimeoutException ex) {
            throw new BusinessException(Code.MODEL_CATALOG_TIMEOUT, "Request failed: " + JsonPayloads.text(ex.getMessage()), ex);
        } catch (Exception ex) {
            throw new BusinessException(Code.MODEL_CATALOG_REQUEST_FAILED, "Request failed: " + JsonPayloads.text(ex.getMessage()), ex);
        }
    }

    List<ModelCatalogItemDTO> parseModels(String body) {
        try {
            JsonNode root = OBJECT_MAPPER.readTree(JsonPayloads.text(body));
            JsonNode data = root.get("data");
            if (data == null || data.isNull()) {
                return List.of();
            }
            if (!data.isArray()) {
                throw new BusinessException(Code.MODEL_CATALOG_PARSE_FAILED, "Failed to parse response: data must be an array");
            }
            List<ModelCatalogItemDTO> result = new ArrayList<>();
            for (JsonNode item : data) {
                String id = JsonPayloads.nodeText(item.get("id"));
                if (id.isBlank()) {
                    continue;
                }
                result.add(new ModelCatalogItemDTO(id, JsonPayloads.nodeText(item.get("owned_by"))));
            }
            result.sort(Comparator.comparing(ModelCatalogItemDTO::id));
            return result;
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(Code.MODEL_CATALOG_PARSE_FAILED, "Failed to parse response: " + JsonPayloads.text(ex.getMessage()), ex);
        }
    }

    private String httpErrorMessage(int statusCode, String body) {
        HttpStatus status = HttpStatus.resolve(statusCode);
        String statusText = status == null ? String.valueOf(statusCode) : statusCode + " " + status.getReasonPhrase();
        return "HTTP " + statusText + ": " + truncateBody(body);
    }

    private String truncateBody(String body) {
        String text = JsonPayloads.text(body);
        if (text.codePointCount(0, text.length()) <= ERROR_BODY_MAX_CHARS) {
            return text;
        }
        return text.codePoints()
                .limit(ERROR_BODY_MAX_CHARS)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                .append("...")
                .toString();
    }

    private record ModelCatalogFetchResult(List<ModelCatalogItemDTO> models, String unavailableError) {

        private static ModelCatalogFetchResult success(List<ModelCatalogItemDTO> models) {
            return new ModelCatalogFetchResult(models, "");
        }

        private static ModelCatalogFetchResult unavailable(String unavailableError) {
            return new ModelCatalogFetchResult(List.of(), unavailableError);
        }

        private boolean endpointUnavailable() {
            return !unavailableError.isBlank();
        }
    }
}
