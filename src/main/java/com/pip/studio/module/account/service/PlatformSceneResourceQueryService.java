package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.PublishCapabilityReasonEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.entity.TbPlatformDictionarySnapshot;
import com.pip.studio.module.account.entity.TbPlatformMediaPolicy;
import com.pip.studio.module.account.entity.TbPlatformStyleTemplate;
import com.pip.studio.module.account.mapper.TbPlatformDictionarySnapshotMapper;
import com.pip.studio.module.account.mapper.TbPlatformMediaPolicyMapper;
import com.pip.studio.module.account.mapper.TbPlatformStyleTemplateMapper;
import com.pip.studio.module.account.model.dto.PlatformResourceDependencyDTO;
import com.pip.studio.module.account.model.dto.PlatformConfigManifestDTO;
import com.pip.studio.module.account.model.dto.PlatformMediaPolicyDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.model.dto.PlatformStyleTemplateDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 将后台维护的字典、媒体策略和样式模板接入规则依赖检查。
 *
 * <p>历史规则没有外部资源行时继续使用规则内嵌的字段/媒体/样式声明；
 * 一旦管理员为该规则建立资源快照，快照就成为必须满足的附加约束。</p>
 */
@Service
@RequiredArgsConstructor
public class PlatformSceneResourceQueryService {
    private static final String ACTIVE = "active";
    private final TbPlatformDictionarySnapshotMapper dictionaries;
    private final TbPlatformMediaPolicyMapper mediaPolicies;
    private final TbPlatformStyleTemplateMapper styleTemplates;
    private final ObjectMapper objectMapper;
    private final PlatformStyleTemplateSchemaService styleTemplateSchemas;
    private final PlatformMediaPolicySchemaService mediaPolicySchemas;

    public PlatformResourceDependencyDTO inspect(PlatformSceneRefDTO scene, Long ruleBundleId,
            PlatformRuleSpecDTO rule) {
        return inspect(scene, ruleBundleId, rule, null);
    }

    /**
     * 返回当前场景实际生效的媒体策略摘要，供能力查询和创作前台展示。
     * 该摘要不包含凭据、脚本或对象存储地址；发布包校验仍以本服务的硬校验为准。
     */
    public List<PlatformMediaPolicyDTO> mediaPolicies(PlatformSceneRefDTO scene, Long ruleBundleId) {
        if (scene == null) return List.of();
        List<TbPlatformMediaPolicy> rows = effectiveMediaPolicies(scene, ruleBundleId);
        if (rows == null) return List.of();
        return rows.stream().map(row -> new PlatformMediaPolicyDTO(row.getId(), row.getSceneKey(),
                row.getRuleBundleId(), row.getRole(), row.getMimeTypesJson(), row.getContainerTypesJson(),
                row.getCodecsJson(), row.getMinCount(), row.getMaxCount(), row.getMaxBytes(),
                row.getMinWidthPx(), row.getMaxWidthPx(), row.getMinHeightPx(), row.getMaxHeightPx(),
                row.getMinDurationMs(), row.getMaxDurationMs(), row.getMinBitrateKbps(),
                row.getMaxBitrateKbps(), row.getAcquisitionMode(), row.getProcessingPolicyJson(),
                row.getRightsPolicyJson(), row.getStatus(), row.getVersion())).toList();
    }

    public PlatformResourceDependencyDTO inspect(PlatformSceneRefDTO scene, Long ruleBundleId,
            PlatformRuleSpecDTO rule, PlatformConfigManifestDTO.ResourcesDTO incomingResources) {
        if (scene == null || rule == null) {
            return new PlatformResourceDependencyDTO(List.of(
                    PublishCapabilityReasonEnum.PLATFORM_RESOURCE_UNAVAILABLE));
        }
        List<PublishCapabilityReasonEnum> blockers = new ArrayList<>();
        inspectMedia(scene, ruleBundleId, rule, incomingResources, blockers);
        inspectStyle(scene, rule, incomingResources, blockers);
        inspectDictionaries(scene, rule, incomingResources, blockers);
        return new PlatformResourceDependencyDTO(blockers);
    }

    /**
     * 在平台字段已经由投影器生成后，复核动态字典中的实际取值。
     * 字典只约束明确声明了 dictionaryKey 的字段，不把普通文本字段误判为平台枚举。
     */
    public PlatformResourceDependencyDTO inspectFields(PlatformSceneRefDTO scene, Long ruleBundleId,
            PlatformRuleSpecDTO rule, JsonNode fields) {
        List<PublishCapabilityReasonEnum> blockers = new ArrayList<>(
                inspect(scene, ruleBundleId, rule).blockers());
        if (scene == null || rule == null || fields == null || !fields.isObject()) {
            return new PlatformResourceDependencyDTO(blockers);
        }
        List<DictionaryBinding> bindings = new ArrayList<>();
        // 从完整 Schema 根节点开始遍历；直接传 properties 映射会漏掉根字段项。
        collectDictionaryBindings(rule.fieldsSchema(), List.of(), bindings);
        bindings.forEach(binding -> {
            JsonNode actual = fieldValue(fields, binding.path());
            if (actual == null || actual.isNull()) return;
            TbPlatformDictionarySnapshot snapshot = latestDictionary(scene, binding.dictionaryKey());
            if (snapshot == null || !flatten(actual).stream()
                    .allMatch(value -> containsDictionaryValue(snapshot.getValuesJson(), value))) {
                blockers.add(PublishCapabilityReasonEnum.PLATFORM_RESOURCE_UNAVAILABLE);
            }
        });
        return new PlatformResourceDependencyDTO(blockers);
    }

    /**
     * 复核冻结媒体清单是否同时满足后台维护的媒体策略。
     * 规则 JSON 是适配器的基础能力，后台策略只能收紧它，不能放宽它。
     */
    public PlatformResourceDependencyDTO inspectMediaManifest(PlatformSceneRefDTO scene, Long ruleBundleId,
            PlatformRuleSpecDTO rule, JsonNode manifest) {
        List<PublishCapabilityReasonEnum> blockers = new ArrayList<>(
                inspect(scene, ruleBundleId, rule).blockers());
        if (scene == null || rule == null || manifest == null || !manifest.isObject()) {
            return new PlatformResourceDependencyDTO(blockers);
        }
        List<TbPlatformMediaPolicy> policies = effectiveMediaPolicies(scene, ruleBundleId);
        if (policies == null) {
            blockers.add(PublishCapabilityReasonEnum.PLATFORM_RESOURCE_UNAVAILABLE);
            return new PlatformResourceDependencyDTO(blockers);
        }
        Map<String, PlatformRuleSpecDTO.MediaRuleDTO> rules = new HashMap<>();
        rule.mediaRules().forEach(value -> rules.put(value.role(), value));
        for (TbPlatformMediaPolicy policy : policies) {
            JsonNode items = manifest.get(policy.getRole());
            int count = items != null && items.isArray() ? items.size() : 0;
            int minCount = policy.getMinCount() == null ? 0 : policy.getMinCount();
            int maxCount = policy.getMaxCount() == null ? 0 : policy.getMaxCount();
            if (count < minCount || count > maxCount) {
                blockers.add(PublishCapabilityReasonEnum.PLATFORM_RESOURCE_UNAVAILABLE);
                continue;
            }
            if (items == null || !items.isArray()) continue;
            for (JsonNode item : items) {
                if (!validMediaItem(item, policy)) {
                    blockers.add(PublishCapabilityReasonEnum.PLATFORM_RESOURCE_UNAVAILABLE);
                }
            }
            if (!rules.containsKey(policy.getRole())) {
                blockers.add(PublishCapabilityReasonEnum.PLATFORM_RESOURCE_UNAVAILABLE);
            }
        }
        return new PlatformResourceDependencyDTO(blockers);
    }

    private void inspectMedia(PlatformSceneRefDTO scene, Long ruleBundleId, PlatformRuleSpecDTO rule,
            PlatformConfigManifestDTO.ResourcesDTO incomingResources,
            List<PublishCapabilityReasonEnum> blockers) {
        boolean localHandoff = "clientHandoff".equals(scene.deliveryMode()) && "handoff".equals(scene.deliveryAction())
                && ControlledDelivery.localHandoff(scene.platformKey(), rule.adapterKey());
        if (incomingResources != null && incomingResources.mediaPolicies().stream()
                .anyMatch(value -> scene.sceneKey().equals(value.sceneKey()))) {
            var all = incomingResources.mediaPolicies().stream()
                    .filter(value -> scene.sceneKey().equals(value.sceneKey()))
                    .toList();
            var scopedRules = ruleBundleId == null ? List.<PlatformConfigManifestDTO.MediaPolicyDTO>of()
                    : all.stream().filter(value -> "rule".equals(value.scope())).toList();
            var scoped = scopedRules.isEmpty()
                    ? all.stream().filter(value -> "default".equals(value.scope())).toList()
                    : scopedRules;
            if (scoped.isEmpty()) {
                blockers.add(PublishCapabilityReasonEnum.PLATFORM_RESOURCE_UNAVAILABLE);
                return;
            }
            Map<String, PlatformRuleSpecDTO.MediaRuleDTO> rules = new HashMap<>();
            rule.mediaRules().forEach(value -> rules.put(value.role(), value));
            scoped.forEach(row -> {
                var media = rules.get(row.role());
                if (media == null || !ACTIVE.equals(row.status()) || !validMediaPolicy(row, media, localHandoff)) {
                    blockers.add(PublishCapabilityReasonEnum.PLATFORM_RESOURCE_UNAVAILABLE);
                }
            });
            return;
        }
        List<TbPlatformMediaPolicy> rows = effectiveMediaPolicies(scene, ruleBundleId);
        if (rows == null) {
            blockers.add(PublishCapabilityReasonEnum.PLATFORM_RESOURCE_UNAVAILABLE);
            return;
        }
        if (rows.isEmpty()) return;
        Map<String, PlatformRuleSpecDTO.MediaRuleDTO> rules = new HashMap<>();
        rule.mediaRules().forEach(value -> rules.put(value.role(), value));
        for (TbPlatformMediaPolicy row : rows) {
            PlatformRuleSpecDTO.MediaRuleDTO media = rules.get(row.getRole());
            if (media == null || !validMediaPolicy(row, media, localHandoff)) {
                blockers.add(PublishCapabilityReasonEnum.PLATFORM_RESOURCE_UNAVAILABLE);
            }
        }
    }

    private void inspectStyle(PlatformSceneRefDTO scene, PlatformRuleSpecDTO rule,
            PlatformConfigManifestDTO.ResourcesDTO incomingResources,
            List<PublishCapabilityReasonEnum> blockers) {
        if (incomingResources != null && incomingResources.styleTemplates().stream()
                .anyMatch(value -> scene.sceneKey().equals(value.sceneKey()))) {
            boolean compatible = incomingResources.styleTemplates().stream()
                    .filter(value -> scene.sceneKey().equals(value.sceneKey()))
                    .anyMatch(value -> rule.stylePolicyKey().equals(value.templateKey())
                            && rule.stylePolicyVersion() == value.templateVersion()
                            && scene.platformKey().equals(value.platformKey())
                            && scene.contentType().equals(value.contentType().getValue())
                            && rule.adapterKey().equals(value.adapterKey())
                            && value.minAdapterVersion() <= rule.maxAdapterVersion()
                            && value.maxAdapterVersion() >= rule.minAdapterVersion()
                            && ACTIVE.equals(value.status())
                            && validStyleSchema(value.schemaJson(), value.contentType().getValue()));
            if (!compatible) blockers.add(PublishCapabilityReasonEnum.PLATFORM_RESOURCE_UNAVAILABLE);
            return;
        }
        List<TbPlatformStyleTemplate> rows = styleTemplateRows(scene, rule);
        if (rows.isEmpty()) {
            boolean managed = styleTemplates.selectCount(Wrappers.<TbPlatformStyleTemplate>lambdaQuery()
                    .eq(TbPlatformStyleTemplate::getSceneKey, scene.sceneKey())
                    .eq(TbPlatformStyleTemplate::getTemplateKey, rule.stylePolicyKey())) > 0;
            if (managed) blockers.add(PublishCapabilityReasonEnum.PLATFORM_RESOURCE_UNAVAILABLE);
            return;
        }
        boolean compatible = rows.stream().anyMatch(row -> rule.adapterKey().equals(row.getAdapterKey())
                && row.getMinAdapterVersion() <= rule.maxAdapterVersion()
                && row.getMaxAdapterVersion() >= rule.minAdapterVersion()
                && scene.contentType().equals(row.getContentType())
                && validStyleSchema(row));
        if (!compatible) blockers.add(PublishCapabilityReasonEnum.PLATFORM_RESOURCE_UNAVAILABLE);
    }

    /**
     * 读取当前规则绑定的生效样式模板；没有受管模板时返回空，兼容历史内嵌样式规则。
     *
     * @param scene 当前平台场景
     * @param rule 当前规则规格
     * @return 唯一兼容的生效模板，或历史规则的空引用
     */
    public PlatformStyleTemplateDTO activeStyleTemplate(PlatformSceneRefDTO scene, PlatformRuleSpecDTO rule) {
        if (scene == null || rule == null) return null;
        return styleTemplateRows(scene, rule).stream()
                .filter(this::validStyleSchema)
                .filter(row -> rule.adapterKey().equals(row.getAdapterKey()))
                .filter(row -> row.getMinAdapterVersion() <= rule.maxAdapterVersion()
                        && row.getMaxAdapterVersion() >= rule.minAdapterVersion())
                .filter(row -> scene.contentType().equals(row.getContentType()))
                .findFirst()
                .map(row -> new PlatformStyleTemplateDTO(row.getId(), row.getPlatformKey(), row.getSceneKey(),
                        row.getContentType(), row.getTemplateKey(), row.getTemplateVersion(), row.getSchemaJson(),
                        row.getPreviewJson(), row.getAdapterKey(), row.getMinAdapterVersion(),
                        row.getMaxAdapterVersion(), row.getStatus(), row.getVersion()))
                .orElse(null);
    }

    private List<TbPlatformStyleTemplate> styleTemplateRows(PlatformSceneRefDTO scene,
            PlatformRuleSpecDTO rule) {
        return styleTemplates.selectList(
                Wrappers.<TbPlatformStyleTemplate>lambdaQuery()
                        .eq(TbPlatformStyleTemplate::getSceneKey, scene.sceneKey())
                        .eq(TbPlatformStyleTemplate::getTemplateKey, rule.stylePolicyKey())
                        .eq(TbPlatformStyleTemplate::getTemplateVersion, rule.stylePolicyVersion())
                        .eq(TbPlatformStyleTemplate::getStatus, ACTIVE));
    }

    private boolean validStyleSchema(TbPlatformStyleTemplate row) {
        try {
            return validStyleSchema(row.getSchemaJson(), row.getContentType());
        } catch (BusinessException exception) {
            return false;
        }
    }

    private boolean validStyleSchema(String schemaJson, String contentType) {
        try {
            styleTemplateSchemas.allowedBlocks(schemaJson, contentType);
            return styleTemplateSchemas.supportedByCurrentProjection(schemaJson, contentType);
        } catch (BusinessException exception) {
            return false;
        }
    }

    private void inspectDictionaries(PlatformSceneRefDTO scene, PlatformRuleSpecDTO rule,
            PlatformConfigManifestDTO.ResourcesDTO incomingResources,
            List<PublishCapabilityReasonEnum> blockers) {
        Set<String> keys = new HashSet<>();
        collectDictionaryKeys(rule.fieldsSchema(), keys);
        if (incomingResources != null && incomingResources.dictionaries().stream()
                .anyMatch(value -> value.sceneKey() == null || scene.sceneKey().equals(value.sceneKey()))) {
            for (String key : keys) {
                boolean usable = incomingDictionary(incomingResources, scene.sceneKey(), key)
                        .map(value -> ACTIVE.equals(value.status())
                                && notExpired(value.expiresAt())
                                && validDictionary(value.valuesJson()))
                        .orElse(false);
                if (!usable) blockers.add(PublishCapabilityReasonEnum.PLATFORM_RESOURCE_UNAVAILABLE);
            }
            return;
        }
        for (String key : keys) {
            TbPlatformDictionarySnapshot snapshot = latestDictionary(scene, key);
            if (snapshot == null || !validDictionary(snapshot.getValuesJson())) {
                blockers.add(PublishCapabilityReasonEnum.PLATFORM_RESOURCE_UNAVAILABLE);
            }
        }
    }

    private List<TbPlatformMediaPolicy> effectiveMediaPolicies(PlatformSceneRefDTO scene, Long ruleBundleId) {
        var scopedQuery = Wrappers.<TbPlatformMediaPolicy>lambdaQuery()
                .eq(TbPlatformMediaPolicy::getSceneKey, scene.sceneKey());
        if (ruleBundleId == null) {
            scopedQuery.isNull(TbPlatformMediaPolicy::getRuleBundleId);
        } else {
            scopedQuery.eq(TbPlatformMediaPolicy::getRuleBundleId, ruleBundleId);
        }
        List<TbPlatformMediaPolicy> scoped = mediaPolicies.selectList(scopedQuery.orderByDesc(TbPlatformMediaPolicy::getId));
        if (ruleBundleId != null && !scoped.isEmpty()) {
            return activeRowsOrNull(scoped);
        }
        List<TbPlatformMediaPolicy> defaults = mediaPolicies.selectList(
                Wrappers.<TbPlatformMediaPolicy>lambdaQuery()
                        .eq(TbPlatformMediaPolicy::getSceneKey, scene.sceneKey())
                        .isNull(TbPlatformMediaPolicy::getRuleBundleId)
                        .orderByDesc(TbPlatformMediaPolicy::getId));
        return activeRowsOrNull(defaults);
    }

    private List<TbPlatformMediaPolicy> activeRowsOrNull(List<TbPlatformMediaPolicy> rows) {
        if (rows.isEmpty()) return List.of();
        // 资源版本是独立事实：退役/草稿版本不应污染同场景下仍然有效的 active 版本。
        // 同一角色若出现多个 active 版本，选择最新一条，避免历史重复行造成重复约束。
        Map<String, TbPlatformMediaPolicy> latestByRole = new HashMap<>();
        for (TbPlatformMediaPolicy row : rows) {
            if (!ACTIVE.equals(row.getStatus())) continue;
            latestByRole.putIfAbsent(row.getRole(), row);
        }
        return new ArrayList<>(latestByRole.values());
    }

    private boolean validMediaPolicy(TbPlatformMediaPolicy row, PlatformRuleSpecDTO.MediaRuleDTO rule, boolean localHandoff) {
        if (row.getMinCount() == null || row.getMaxCount() == null
                || row.getMinCount() > row.getMaxCount()
                || row.getMinCount() < rule.minCount() || row.getMaxCount() > rule.maxCount()
                || row.getMinWidthPx() != null && rule.minWidthPx() != null
                    && row.getMinWidthPx() < rule.minWidthPx()
                || row.getMaxWidthPx() != null && rule.maxWidthPx() != null
                    && row.getMaxWidthPx() > rule.maxWidthPx()
                || row.getMinHeightPx() != null && rule.minHeightPx() != null
                    && row.getMinHeightPx() < rule.minHeightPx()
                || row.getMaxHeightPx() != null && rule.maxHeightPx() != null
                    && row.getMaxHeightPx() > rule.maxHeightPx()
                || row.getMaxBytes() != null && rule.maxBytes() != null
                    && row.getMaxBytes() > rule.maxBytes()) {
            return false;
        }
        if (!mediaPolicySchemas.valid(row.getAcquisitionMode(), row.getProcessingPolicyJson(),
                row.getRightsPolicyJson())) {
            return false;
        }
        if (!mediaPolicySchemas.supportedByCurrentRuntime(row.getAcquisitionMode(),
                row.getProcessingPolicyJson(), row.getRightsPolicyJson(), localHandoff)) {
            return false;
        }
        JsonNode mimeTypes = parse(row.getMimeTypesJson());
        if (mimeTypes == null || !mimeTypes.isArray() || mimeTypes.isEmpty()) return false;
        Set<String> allowed = new HashSet<>(rule.mimeTypes());
        for (JsonNode mime : mimeTypes) {
            if (!mime.isTextual() || !allowed.contains(mime.textValue())) return false;
        }
        return true;
    }

    private boolean validMediaPolicy(PlatformConfigManifestDTO.MediaPolicyDTO row,
            PlatformRuleSpecDTO.MediaRuleDTO rule, boolean localHandoff) {
        if (row.minCount() < 0 || row.maxCount() < row.minCount()
                || row.minCount() < rule.minCount() || row.maxCount() > rule.maxCount()
                || row.minWidthPx() != null && rule.minWidthPx() != null && row.minWidthPx() < rule.minWidthPx()
                || row.maxWidthPx() != null && rule.maxWidthPx() != null && row.maxWidthPx() > rule.maxWidthPx()
                || row.minHeightPx() != null && rule.minHeightPx() != null && row.minHeightPx() < rule.minHeightPx()
                || row.maxHeightPx() != null && rule.maxHeightPx() != null && row.maxHeightPx() > rule.maxHeightPx()
                || row.maxBytes() != null && rule.maxBytes() != null && row.maxBytes() > rule.maxBytes()) {
            return false;
        }
        if (!mediaPolicySchemas.valid(row.acquisitionMode(), row.processingPolicyJson(), row.rightsPolicyJson())) {
            return false;
        }
        if (!mediaPolicySchemas.supportedByCurrentRuntime(row.acquisitionMode(),
                row.processingPolicyJson(), row.rightsPolicyJson(), localHandoff)) {
            return false;
        }
        JsonNode mimeTypes = parse(row.mimeTypesJson());
        if (mimeTypes == null || !mimeTypes.isArray() || mimeTypes.isEmpty()) return false;
        Set<String> allowed = new HashSet<>(rule.mimeTypes());
        for (JsonNode mime : mimeTypes) {
            if (!mime.isTextual() || !allowed.contains(mime.textValue())) return false;
        }
        return true;
    }

    private boolean validMediaItem(JsonNode item, TbPlatformMediaPolicy policy) {
        if (item == null || !item.isObject()) return false;
        String mime = item.path("contentType").asText("");
        JsonNode mimeTypes = parse(policy.getMimeTypesJson());
        if (mime.isBlank() || mimeTypes == null || !mimeTypes.isArray()
                || !containsText(mimeTypes, mime)) return false;
        long sizeBytes = item.path("sizeBytes").asLong(-1);
        int width = item.path("width").asInt(-1);
        int height = item.path("height").asInt(-1);
        long durationMs = item.path("durationMs").asLong(-1);
        int bitrateKbps = item.path("bitrateKbps").asInt(-1);
        if (policy.getMaxBytes() != null && (sizeBytes <= 0 || sizeBytes > policy.getMaxBytes())) return false;
        if ((policy.getMinWidthPx() != null || policy.getMaxWidthPx() != null)
                && (width <= 0 || policy.getMinWidthPx() != null && width < policy.getMinWidthPx()
                || policy.getMaxWidthPx() != null && width > policy.getMaxWidthPx())) return false;
        if ((policy.getMinHeightPx() != null || policy.getMaxHeightPx() != null)
                && (height <= 0 || policy.getMinHeightPx() != null && height < policy.getMinHeightPx()
                || policy.getMaxHeightPx() != null && height > policy.getMaxHeightPx())) return false;
        if ((policy.getMinDurationMs() != null || policy.getMaxDurationMs() != null)
                && (durationMs <= 0 || policy.getMinDurationMs() != null && durationMs < policy.getMinDurationMs()
                || policy.getMaxDurationMs() != null && durationMs > policy.getMaxDurationMs())) return false;
        if ((policy.getMinBitrateKbps() != null || policy.getMaxBitrateKbps() != null)
                && (bitrateKbps <= 0 || policy.getMinBitrateKbps() != null && bitrateKbps < policy.getMinBitrateKbps()
                || policy.getMaxBitrateKbps() != null && bitrateKbps > policy.getMaxBitrateKbps())) return false;
        return true;
    }

    private boolean containsText(JsonNode values, String expected) {
        for (JsonNode value : values) {
            if (value.isTextual() && expected.equals(value.textValue())) return true;
        }
        return false;
    }

    private TbPlatformDictionarySnapshot latestDictionary(PlatformSceneRefDTO scene, String dictionaryKey) {
        List<TbPlatformDictionarySnapshot> scoped = dictionaries.selectList(
                Wrappers.<TbPlatformDictionarySnapshot>lambdaQuery()
                        .eq(TbPlatformDictionarySnapshot::getPlatformKey, scene.platformKey())
                        .eq(TbPlatformDictionarySnapshot::getSceneKey, scene.sceneKey())
                        .eq(TbPlatformDictionarySnapshot::getDictionaryKey, dictionaryKey)
                        .orderByDesc(TbPlatformDictionarySnapshot::getId));
        if (!scoped.isEmpty()) return usableDictionary(scoped.getFirst());
        List<TbPlatformDictionarySnapshot> global = dictionaries.selectList(
                Wrappers.<TbPlatformDictionarySnapshot>lambdaQuery()
                        .eq(TbPlatformDictionarySnapshot::getPlatformKey, scene.platformKey())
                        .isNull(TbPlatformDictionarySnapshot::getSceneKey)
                        .eq(TbPlatformDictionarySnapshot::getDictionaryKey, dictionaryKey)
                        .orderByDesc(TbPlatformDictionarySnapshot::getId));
        return global.isEmpty() ? null : usableDictionary(global.getFirst());
    }

    private TbPlatformDictionarySnapshot usableDictionary(TbPlatformDictionarySnapshot row) {
        if (!ACTIVE.equals(row.getStatus())) return null;
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        return row.getExpiresAt() == null || row.getExpiresAt().isAfter(now) ? row : null;
    }

    private java.util.Optional<PlatformConfigManifestDTO.DictionaryDTO> incomingDictionary(
            PlatformConfigManifestDTO.ResourcesDTO resources, String sceneKey, String dictionaryKey) {
        List<PlatformConfigManifestDTO.DictionaryDTO> scoped = resources.dictionaries().stream()
                .filter(value -> sceneKey.equals(value.sceneKey()) && dictionaryKey.equals(value.dictionaryKey()))
                .toList();
        if (!scoped.isEmpty()) return scoped.stream().max(java.util.Comparator.comparing(
                PlatformConfigManifestDTO.DictionaryDTO::externalVersion));
        return resources.dictionaries().stream()
                .filter(value -> value.sceneKey() == null && dictionaryKey.equals(value.dictionaryKey()))
                .max(java.util.Comparator.comparing(PlatformConfigManifestDTO.DictionaryDTO::externalVersion));
    }

    private boolean notExpired(String expiresAt) {
        if (expiresAt == null || expiresAt.isBlank()) return true;
        try {
            return java.time.OffsetDateTime.parse(expiresAt).toInstant().isAfter(java.time.Instant.now());
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private boolean validDictionary(String valuesJson) {
        JsonNode values = parse(valuesJson);
        return values != null && (values.isArray() || values.isObject()) && values.size() > 0;
    }

    private boolean containsDictionaryValue(String valuesJson, JsonNode actual) {
        JsonNode values = parse(valuesJson);
        if (!validDictionary(valuesJson)) return false;
        if (values.isArray()) {
            for (JsonNode candidate : values) {
                if (matchesValue(actual, candidate)) return true;
            }
            return false;
        }
        JsonNode items = values.path("items");
        if (!items.isArray()) items = values.path("values");
        if (items.isArray()) {
            for (JsonNode candidate : items) {
                if (matchesValue(actual, candidate)) return true;
            }
            return false;
        }
        var fields = values.fields();
        while (fields.hasNext()) {
            var entry = fields.next();
            if (matchesValue(actual, objectMapper.getNodeFactory().textNode(entry.getKey()))
                    || matchesValue(actual, entry.getValue())) return true;
        }
        return false;
    }

    private boolean matchesValue(JsonNode actual, JsonNode candidate) {
        if (actual == null || candidate == null || candidate.isNull()) return false;
        if (actual.equals(candidate) || actual.isValueNode() && candidate.isValueNode()
                && Objects.equals(actual.asText(), candidate.asText())) return true;
        if (candidate.isObject()) {
            for (String key : List.of("id", "value", "key", "code")) {
                if (candidate.has(key) && matchesValue(actual, candidate.get(key))) return true;
            }
        }
        return false;
    }

    private JsonNode parse(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return objectMapper.readTree(value);
        } catch (Exception ignored) {
            return null;
        }
    }

    private void collectDictionaryKeys(JsonNode node, Set<String> result) {
        if (node == null || node.isNull()) return;
        if (node.isObject()) {
            JsonNode direct = node.get("dictionaryKey");
            if (direct != null && direct.isTextual() && !direct.asText().isBlank()) {
                result.add(direct.asText());
            }
            JsonNode extension = node.get("x-dictionaryKey");
            if (extension != null && extension.isTextual() && !extension.asText().isBlank()) {
                result.add(extension.asText());
            }
            JsonNode properties = node.get("properties");
            if (properties != null && properties.isObject()) {
                properties.elements().forEachRemaining(value -> collectDictionaryKeys(value, result));
            }
            for (String key : List.of("items", "not", "if", "then", "else")) {
                collectDictionaryKeys(node.get(key), result);
            }
            JsonNode allOf = node.get("allOf");
            if (allOf != null && allOf.isArray()) allOf.forEach(value -> collectDictionaryKeys(value, result));
            for (String key : List.of("anyOf", "oneOf")) {
                JsonNode alternatives = node.get(key);
                if (alternatives != null && alternatives.isArray()) {
                    alternatives.forEach(value -> collectDictionaryKeys(value, result));
                }
            }
        } else if (node.isArray()) {
            node.elements().forEachRemaining(value -> collectDictionaryKeys(value, result));
        }
    }

    private void collectDictionaryBindings(JsonNode node, List<String> path, List<DictionaryBinding> result) {
        if (node == null || node.isNull()) return;
        if (node.isObject()) {
            JsonNode direct = node.get("dictionaryKey");
            if (direct == null) direct = node.get("x-dictionaryKey");
            if (direct != null && direct.isTextual() && !direct.asText().isBlank() && !path.isEmpty()) {
                result.add(new DictionaryBinding(List.copyOf(path), direct.asText()));
            }
            JsonNode properties = node.get("properties");
            if (properties != null && properties.isObject()) {
                properties.fields().forEachRemaining(entry -> {
                    List<String> childPath = new ArrayList<>(path);
                    childPath.add(entry.getKey());
                    collectDictionaryBindings(entry.getValue(), childPath, result);
                });
            }
            JsonNode items = node.get("items");
            if (items != null) collectDictionaryBindings(items, path, result);
            JsonNode allOf = node.get("allOf");
            if (allOf != null && allOf.isArray())
                allOf.forEach(value -> collectDictionaryBindings(value, path, result));
            for (String key : List.of("anyOf", "oneOf")) {
                JsonNode alternatives = node.get(key);
                if (alternatives != null && alternatives.isArray()) {
                    alternatives.forEach(value -> collectDictionaryBindings(value, path, result));
                }
            }
            for (String key : List.of("not", "if", "then", "else")) {
                collectDictionaryBindings(node.get(key), path, result);
            }
        }
    }

    private JsonNode fieldValue(JsonNode fields, List<String> path) {
        JsonNode current = fields;
        for (String part : path) {
            if (current == null) return null;
            if (current.isArray()) {
                List<JsonNode> values = new ArrayList<>();
                current.elements().forEachRemaining(value -> {
                    JsonNode child = fieldValue(value, List.of(part));
                    if (child != null && !child.isNull()) values.add(child);
                });
                current = objectMapper.valueToTree(values);
            } else if (current.isObject()) {
                current = current.get(part);
            } else {
                return null;
            }
        }
        return current;
    }

    private List<JsonNode> flatten(JsonNode value) {
        if (value == null || value.isNull()) return List.of();
        if (!value.isArray()) return List.of(value);
        List<JsonNode> result = new ArrayList<>();
        value.forEach(item -> result.addAll(flatten(item)));
        return result;
    }

    private record DictionaryBinding(List<String> path, String dictionaryKey) {}
}
