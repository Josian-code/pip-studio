package com.pip.studio.module.publish.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import com.pip.studio.module.material.service.MediaReferenceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 发布媒体清单的结构性门禁。只验证清单和受控引用，不在数据库写事务中读取对象存储。
 */
@Service
@RequiredArgsConstructor
public class PublishMediaManifestValidationService {
    /** 冻结图片资产清单版本；不同于正文 Schema 版本。 */
    public static final int ASSET_MANIFEST_VERSION = 1;
    private static final int MAX_ROLES = 64;
    private static final int MAX_ITEMS_PER_ROLE = 200;
    private final MediaReferenceService mediaReferenceService;

    /**
     * 校验角色、数量、引用和声明 MIME 是否落在平台规则内。
     *
     * @param workspaceId 发布目标所在空间
     * @param manifest 发布包媒体清单，根节点为角色到数组的对象
     * @param rules 当前生效平台规则
     */
    public void validate(Long workspaceId, JsonNode manifest, PlatformRuleSpecDTO rules) {
        if (workspaceId == null || workspaceId <= 0 || manifest == null || !manifest.isObject() || rules == null) {
            throw invalid("媒体清单必须是 JSON 对象");
        }
        Map<String, PlatformRuleSpecDTO.MediaRuleDTO> ruleByRole = new HashMap<>();
        for (PlatformRuleSpecDTO.MediaRuleDTO rule : rules.mediaRules()) {
            ruleByRole.put(rule.role(), rule);
        }
        if (manifest.size() > MAX_ROLES) throw invalid("媒体角色数量超出限制");
        Set<String> seenRefs = new HashSet<>();
        manifest.fields().forEachRemaining(entry -> {
            PlatformRuleSpecDTO.MediaRuleDTO rule = ruleByRole.get(entry.getKey());
            if (rule == null || !entry.getValue().isArray() || entry.getValue().size() > MAX_ITEMS_PER_ROLE) {
                throw invalid("媒体角色或清单结构不符合平台规则");
            }
            int count = entry.getValue().size();
            if (count < rule.minCount() || count > rule.maxCount()) {
                throw invalid("媒体数量不符合平台规则");
            }
            for (JsonNode item : entry.getValue()) {
                String ref = item.isTextual() ? item.asText() : item.path("ref").asText("");
                String contentType = item.isObject() ? item.path("contentType").asText("") : "";
                if (ref.isBlank() || !seenRefs.add(ref)
                        || !mediaReferenceService.isWorkspaceManagedMediaReference(workspaceId, ref)) {
                    throw invalid("媒体引用必须来自当前平台受控对象存储");
                }
                if (!contentType.isBlank() && !rule.mimeTypes().contains(contentType)) {
                    throw invalid("媒体 MIME 不符合平台规则");
                }
            }
        });
        for (PlatformRuleSpecDTO.MediaRuleDTO rule : rules.mediaRules()) {
            if (!manifest.has(rule.role()) && rule.minCount() > 0) {
                throw invalid("缺少必需媒体角色");
            }
        }
    }

    /**
     * 对服务端由冻结作品生成的图片清单核对真实证据、角色、顺序数量与平台规格。
     *
     * @param manifest 包内无对象 Key 的交付清单
     * @param rules 当前场景规则
     * @param verified 事务外由素材 Owner 核对过字节的图片证据
     */
    public void validateFrozenImages(JsonNode manifest, PlatformRuleSpecDTO rules,
            Map<Long, ImmutableImageRefDTO> verified) {
        if (manifest == null || !manifest.isObject() || !manifest.path("schemaVersion").isIntegralNumber()
                || manifest.path("schemaVersion").intValue() != ASSET_MANIFEST_VERSION
                || rules == null || verified == null || manifest.size() > MAX_ROLES + 1) {
            throw invalid("冻结媒体清单无效");
        }
        Map<String, PlatformRuleSpecDTO.MediaRuleDTO> byRole = new HashMap<>();
        for (var rule : rules.mediaRules()) byRole.put(rule.role(), rule);
        manifest.fields().forEachRemaining(entry -> {
            if ("schemaVersion".equals(entry.getKey())) return;
            var rule = byRole.get(entry.getKey());
            JsonNode items = entry.getValue();
            if (rule == null || !items.isArray() || items.size() > MAX_ITEMS_PER_ROLE
                    || items.size() < rule.minCount() || items.size() > rule.maxCount()) {
                throw invalid("媒体角色或数量不符合平台规则");
            }
            for (JsonNode item : items) {
                if (!item.isObject() || item.size() != 6 || !item.path("assetId").isIntegralNumber()
                        || !item.path("assetId").canConvertToLong()) {
                    throw invalid("图片证据结构无效");
                }
                var image = verified.get(item.path("assetId").longValue());
                if (image == null || !item.path("checksum").isTextual()
                        || !image.checksum().equals(item.path("checksum").textValue())
                        || !image.contentType().equals(item.path("contentType").asText())
                        || image.sizeBytes() != item.path("sizeBytes").asLong(-1)
                        || image.width() != item.path("width").asInt(-1)
                        || image.height() != item.path("height").asInt(-1)
                        || !acceptsImageMetadata(rule, image.contentType(),
                                image.sizeBytes(), image.width(), image.height())) {
                    throw invalid("图片原件不符合冻结证据或平台规格");
                }
            }
        });
        for (var rule : rules.mediaRules()) {
            if (!manifest.has(rule.role()) && rule.minCount() > 0) {
                throw invalid("缺少必需媒体角色");
            }
        }
    }

    /**
     * 合成图片元数据只检角色、数量、MIME、体量和像素边界，不验证字节、归属或平台上传。
     *
     * @param rules 当前场景规则
     * @param manifest 角色到图片元数据数组，不得包含 assetId、URL、引用或 checksum
     * @return 是否符合可纯计算的媒体规格
     */
    public boolean acceptsSyntheticMedia(PlatformRuleSpecDTO rules, JsonNode manifest) {
        if (rules == null || rules.mediaRules() == null || manifest == null || !manifest.isObject()
                || manifest.size() > MAX_ROLES) return false;
        Map<String, PlatformRuleSpecDTO.MediaRuleDTO> byRole = new HashMap<>();
        for (var rule : rules.mediaRules()) byRole.put(rule.role(), rule);
        var fields = manifest.fields();
        while (fields.hasNext()) {
            var entry = fields.next();
            var rule = byRole.get(entry.getKey());
            var items = entry.getValue();
            if (rule == null || !items.isArray() || items.size() > MAX_ITEMS_PER_ROLE
                    || items.size() < rule.minCount() || items.size() > rule.maxCount()) return false;
            for (var item : items) {
                if (!item.isObject() || item.size() != 4 || !item.path("contentType").isTextual()
                        || !item.path("sizeBytes").isIntegralNumber()
                        || !item.path("sizeBytes").canConvertToLong()
                        || !item.path("width").isIntegralNumber() || !item.path("width").canConvertToInt()
                        || !item.path("height").isIntegralNumber() || !item.path("height").canConvertToInt()
                        || !acceptsImageMetadata(rule, item.path("contentType").textValue(),
                                item.path("sizeBytes").longValue(),
                                item.path("width").intValue(), item.path("height").intValue())) return false;
            }
        }
        for (var rule : rules.mediaRules()) {
            if (rule.minCount() > 0 && !manifest.has(rule.role())) return false;
        }
        return true;
    }

    private boolean acceptsImageMetadata(PlatformRuleSpecDTO.MediaRuleDTO rule,
            String contentType, long sizeBytes, int width, int height) {
        return sizeBytes > 0 && width > 0 && height > 0
                && contentType.startsWith("image/") && rule.mimeTypes().contains(contentType)
                && (rule.maxBytes() == null || sizeBytes <= rule.maxBytes())
                && (rule.minWidthPx() == null || width >= rule.minWidthPx())
                && (rule.maxWidthPx() == null || width <= rule.maxWidthPx())
                && (rule.minHeightPx() == null || height >= rule.minHeightPx())
                && (rule.maxHeightPx() == null || height <= rule.maxHeightPx());
    }

    private BusinessException invalid(String message) {
        return new BusinessException(Code.PUBLISH_PLAN_INVALID, message);
    }
}
