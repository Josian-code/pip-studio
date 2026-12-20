package com.pip.studio.module.account.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.Set;

/**
 * 平台媒体策略的受限 Schema 校验器。
 *
 * <p>媒体策略只声明允许的获取、处理和权利边界，不包含脚本、命令、URL 模板或任意表达式。
 * 实际转码/裁切仍由已部署的媒体处理器或发布适配器执行。</p>
 */
@Service
public class PlatformMediaPolicySchemaService {
    private static final Set<String> ACQUISITION_MODES = Set.of(
            "platformUpload", "temporaryUpload", "permanentAsset", "platformPull", "clientFetch");
    private static final Set<String> PROCESSING_KEYS = Set.of(
            "allowedOperations", "confirmationRequired", "preserveOriginal", "maxDerivedBytes");
    private static final Set<String> OPERATIONS = Set.of(
            "normalizeMime", "losslessCompress", "resizeDown", "pad", "crop",
            "transcode", "trim", "removeAudio", "addSubtitles");
    private static final Set<String> RIGHTS_KEYS = Set.of(
            "requiresEvidence", "requiresUserConfirmation", "allowExternalFetch", "copyrightNotice");
    private static final int MAX_OPERATIONS = 16;
    private static final long MAX_DERIVED_BYTES = 200L * 1024 * 1024;

    private final ObjectMapper objectMapper;

    public PlatformMediaPolicySchemaService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 校验并规范化媒体获取方式。
     *
     * @param acquisitionMode 媒体获取方式
     * @return 去除首尾空白后的稳定值
     */
    public String normalizeAcquisitionMode(String acquisitionMode) {
        String normalized = acquisitionMode == null ? "" : acquisitionMode.strip();
        if (!ACQUISITION_MODES.contains(normalized)) {
            throw invalid("媒体获取方式不受支持");
        }
        return normalized;
    }

    /**
     * 校验并规范化媒体处理策略。
     *
     * @param value 处理策略 JSON
     * @return 规范化 JSON
     */
    public String normalizeProcessingPolicy(String value) {
        JsonNode node = parseObjectOrEmpty(value, "处理策略");
        validateOperations(node);
        return node.toString();
    }

    /**
     * 校验并规范化媒体权利策略。
     *
     * @param value 权利策略 JSON
     * @return 规范化 JSON
     */
    public String normalizeRightsPolicy(String value) {
        JsonNode node = parseObjectOrEmpty(value, "权利策略");
        node.fieldNames().forEachRemaining(key -> {
            if (!RIGHTS_KEYS.contains(key)) throw invalid("权利策略包含不支持的配置项：" + key);
        });
        booleanValue(node, "requiresEvidence");
        booleanValue(node, "requiresUserConfirmation");
        booleanValue(node, "allowExternalFetch");
        JsonNode notice = node.get("copyrightNotice");
        if (notice != null && (!notice.isTextual() || notice.asText().length() > 500)) {
            throw invalid("copyrightNotice 必须是 500 字以内文本");
        }
        return node.toString();
    }

    /**
     * 判断已保存的策略是否仍符合受控 Schema。
     *
     * @param acquisitionMode 获取方式
     * @param processingPolicyJson 处理策略
     * @param rightsPolicyJson 权利策略
     * @return 是否有效
     */
    public boolean valid(String acquisitionMode, String processingPolicyJson, String rightsPolicyJson) {
        try {
            normalizeAcquisitionMode(acquisitionMode);
            normalizeProcessingPolicy(processingPolicyJson);
            normalizeRightsPolicy(rightsPolicyJson);
            return true;
        } catch (BusinessException exception) {
            return false;
        }
    }

    /**
     * 当前已部署 article/image 发布链路可实际兑现的策略子集。
     *
     * <p>后台可以先保存更丰富的策略草稿，但只有平台上传/受控素材引用、
     * 无需媒体变换且不要求额外权利确认的策略才能进入当前有效能力。
     * 这样“已配置”不会被误报成“运行时已支持”。</p>
     */
    public boolean supportedByCurrentRuntime(String acquisitionMode, String processingPolicyJson,
            String rightsPolicyJson) {
        return supportedByCurrentRuntime(acquisitionMode, processingPolicyJson, rightsPolicyJson, false);
    }

    public boolean supportedByCurrentRuntime(String acquisitionMode, String processingPolicyJson,
            String rightsPolicyJson, boolean localGallery) {
        try {
            String mode = normalizeAcquisitionMode(acquisitionMode);
            JsonNode processing = parseObjectOrEmpty(processingPolicyJson, "处理策略");
            JsonNode rights = parseObjectOrEmpty(rightsPolicyJson, "权利策略");
            validateOperations(processing);
            if (!(localGallery ? "clientFetch" : "platformUpload").equals(mode)) {
                return false;
            }
            JsonNode operations = processing.get("allowedOperations");
            if (operations != null && operations.isArray() && !operations.isEmpty()) return false;
            if (rights.path("requiresEvidence").asBoolean(false)
                    || rights.path("requiresUserConfirmation").asBoolean(false)
                    || rights.path("allowExternalFetch").asBoolean(false)) {
                return false;
            }
            return true;
        } catch (BusinessException exception) {
            return false;
        }
    }

    private JsonNode parseObjectOrEmpty(String value, String label) {
        if (value == null || value.isBlank()) return objectMapper.createObjectNode();
        try {
            JsonNode node = objectMapper.readTree(value);
            if (node == null || !node.isObject()) throw invalid(label + "必须是 JSON 对象");
            return node;
        } catch (BusinessException exception) {
            throw exception;
        } catch (Exception exception) {
            throw invalid(label + "不是合法 JSON");
        }
    }

    private void validateOperations(JsonNode node) {
        node.fieldNames().forEachRemaining(key -> {
            if (!PROCESSING_KEYS.contains(key)) throw invalid("处理策略包含不支持的配置项：" + key);
        });
        Set<String> allowed = operationSet(node.get("allowedOperations"), "allowedOperations");
        Set<String> confirmation = operationSet(node.get("confirmationRequired"), "confirmationRequired");
        if (!allowed.containsAll(confirmation)) {
            throw invalid("confirmationRequired 必须是 allowedOperations 的子集");
        }
        JsonNode preserve = node.get("preserveOriginal");
        if (preserve != null && !preserve.isBoolean()) throw invalid("preserveOriginal 必须是布尔值");
        JsonNode maxDerivedBytes = node.get("maxDerivedBytes");
        if (maxDerivedBytes != null && (!maxDerivedBytes.isIntegralNumber()
                || maxDerivedBytes.asLong() <= 0 || maxDerivedBytes.asLong() > MAX_DERIVED_BYTES)) {
            throw invalid("maxDerivedBytes 超出受支持范围");
        }
    }

    private Set<String> operationSet(JsonNode value, String name) {
        if (value == null || value.isNull()) return Set.of();
        if (!value.isArray() || value.size() > MAX_OPERATIONS) {
            throw invalid(name + " 必须是有限 JSON 数组");
        }
        Set<String> result = new HashSet<>();
        for (JsonNode item : value) {
            if (!item.isTextual() || !OPERATIONS.contains(item.asText()) || !result.add(item.asText())) {
                throw invalid(name + " 包含重复或不支持的处理操作");
            }
        }
        return result;
    }

    private void booleanValue(JsonNode node, String key) {
        JsonNode value = node.get(key);
        if (value != null && !value.isBoolean()) throw invalid(key + " 必须是布尔值");
    }

    private BusinessException invalid(String message) {
        return new BusinessException(Code.PARAM_VERIFY_FAILED, message);
    }
}
