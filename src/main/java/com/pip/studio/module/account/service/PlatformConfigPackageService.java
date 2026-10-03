package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PlatformDeliveryModeEnum;
import com.pip.studio.common.enums.PlatformEvidenceTypeEnum;
import com.pip.studio.common.enums.SocialPlatformStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.entity.TbPlatformConfigImport;
import com.pip.studio.module.account.entity.TbPlatformDictionarySnapshot;
import com.pip.studio.module.account.entity.TbPlatformMediaPolicy;
import com.pip.studio.module.account.entity.TbPlatformScene;
import com.pip.studio.module.account.entity.TbPlatformStyleTemplate;
import com.pip.studio.module.account.entity.TbSocialPlatform;
import com.pip.studio.module.account.mapper.TbPlatformConfigImportMapper;
import com.pip.studio.module.account.mapper.TbPlatformDictionarySnapshotMapper;
import com.pip.studio.module.account.mapper.TbPlatformEvidenceMapper;
import com.pip.studio.module.account.mapper.TbPlatformMediaPolicyMapper;
import com.pip.studio.module.account.mapper.TbPlatformSceneMapper;
import com.pip.studio.module.account.mapper.TbPlatformStyleTemplateMapper;
import com.pip.studio.module.account.mapper.TbSocialPlatformMapper;
import com.pip.studio.module.account.model.dto.PlatformConfigImportResultDTO;
import com.pip.studio.module.account.model.dto.PlatformConfigManifestDTO;
import com.pip.studio.module.account.model.dto.PlatformConfigPackageDTO;
import com.pip.studio.module.account.model.dto.PlatformConfigPreviewDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRuleRefDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO;
import com.pip.studio.module.account.model.dto.SocialPlatformRefDTO;
import com.pip.studio.module.account.model.form.PlatformConfigExportForm;
import com.pip.studio.module.account.model.form.PlatformConfigImportForm;
import com.pip.studio.module.account.model.form.PlatformDictionarySaveForm;
import com.pip.studio.module.account.model.form.PlatformMediaPolicySaveForm;
import com.pip.studio.module.account.model.form.PlatformRuleSaveForm;
import com.pip.studio.module.account.model.form.PlatformSceneSaveForm;
import com.pip.studio.module.account.model.form.SocialPlatformSaveForm;
import com.pip.studio.module.account.model.form.PlatformStyleTemplateSaveForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_CONFIG_EDIT;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_RESOURCE_EDIT;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;

/**
 * 全局配置包 Owner：有界预览、只追加草稿、原子回执恢复和显式版本导出。
 * 不接触租户账号/凭据，不创建 Command/Job，不授予生产发布能力。
 */
@Service
@RequiredArgsConstructor
public class PlatformConfigPackageService {
    /** 配置事务超时，单位秒，避免后台导入无限占用目录行锁。 */
    private static final int TRANSACTION_TIMEOUT_SECONDS = 30;
    /** 配置格式约定的单包场景上限。 */
    private static final int MAX_SCENES = 16;
    /** 单场景公开引用上限，回执读取也复核该约束。 */
    private static final int MAX_REFERENCES = 16;
    /** 全局配置包审计资源类型。 */
    private static final String AUDIT_RESOURCE = "platform_config_import";
    /** 导入审计动作；不是租户发送授权。 */
    private static final String IMPORT_ACTION = "socialPlatform.config.importDrafts";
    /** 配置导出审计动作。 */
    private static final String EXPORT_ACTION = "socialPlatform.config.export";
    private final TbPlatformConfigImportMapper importMapper;
    private final TbPlatformDictionarySnapshotMapper dictionaryMapper;
    private final TbSocialPlatformMapper platformMapper;
    private final TbPlatformMediaPolicyMapper mediaPolicyMapper;
    private final TbPlatformSceneMapper sceneMapper;
    private final TbPlatformStyleTemplateMapper styleTemplateMapper;
    private final TbPlatformEvidenceMapper evidenceMapper;
    private final SocialPlatformCatalogService catalog;
    private final PlatformRuleService rules;
    private final PlatformRuleValidationService ruleValidation;
    private final PlatformConfigPackageCodec codec;
    private final PlatformConfigDependencyQueryService dependencies;
    private final PlatformDictionaryAdminService dictionaries;
    private final PlatformMediaPolicyAdminService mediaPolicies;
    private final PlatformStyleTemplateAdminService styleTemplates;
    private final PlatformMediaPolicySchemaService mediaPolicySchemas;
    private final PlatformStyleTemplateSchemaService styleTemplateSchemas;
    private final AdminPermissionService adminPermissions;
    private final AuditLogService audit;
    private final Validator validator;

    /**
     * 只读预览原始清单、目标目录版本及本实例代码依赖；不保存验证结果。
     *
     * @param actor 服务端认证的全局管理员
     * @param packageJson 原始有限 JSON
     * @return 包摘要、目标 CAS/开关/指针、身份冲突与能力缺口
     */
    public PlatformConfigPreviewDTO preview(CurrentUserIdentity actor, String packageJson) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ);
        return inspect(codec.read(packageJson), false);
    }

    /**
     * 精确预览确认后，按原管理员/requestId 原子追加场景与规则草稿并写不可变回执。
     * 任何拒绝或数据库失败回滚全部写入；已有目录元数据、开关、规则与生效指针不被修改。
     *
     * @param actor 原服务端管理员；重放仍须具备管理员资格
     * @param form 原始清单、预览摘要、接受缺口、原因及永久幂等键
     * @return 原提交回执；成功只表示创建草稿，不表示可准备/可发送
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED,
            timeout = TRANSACTION_TIMEOUT_SECONDS)
    public PlatformConfigImportResultDTO importDrafts(CurrentUserIdentity actor, PlatformConfigImportForm form) {
        // 配置包不仅创建平台/场景/规则草稿，还会追加字段依赖的字典、媒体策略和样式模板。
        // 入口一次性校验全部职责，避免前端隐藏按钮或内部逐资源调用造成半途失败。
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_CONFIG_EDIT,
                SOCIAL_PLATFORM_RESOURCE_EDIT);
        requireForm(form);
        var config = codec.read(form.packageJson());
        String requestHash = codec.hash(Map.of("packageHash", config.packageHash(),
                "previewHash", form.previewHash(), "acceptMissingDependencies", form.acceptMissingDependencies(),
                "reason", form.reason()));
        var existing = importMapper.findRequest(actor.userId(), form.requestId());
        if (existing != null) {
            return replay(existing, requestHash);
        }
        var receipt = new TbPlatformConfigImport();
        receipt.setId(IdWorker.getId());
        receipt.setCreateUserId(actor.userId());
        receipt.setRequestId(form.requestId());
        receipt.setRequestHash(requestHash);
        receipt.setPackageHash(config.packageHash());
        receipt.setPlatformKey(config.manifest().platformKey());
        receipt.setReason(form.reason());
        receipt.setPackageJson(codec.encode(config));
        if (importMapper.reserve(receipt) != 1) {
            // ON CONFLICT 等待原事务；READ COMMITTED 的下一条查询才能看到其完整提交。
            return replay(importMapper.findRequest(actor.userId(), form.requestId()), requestHash);
        }
        var preview = inspect(config, true);
        if (!Objects.equals(form.previewHash(), preview.previewHash())) {
            throw new BusinessException(Code.PLATFORM_CONFIG_PREVIEW_CHANGED);
        }
        if (!preview.importAllowed()) {
            throw new BusinessException(Code.PLATFORM_CONFIG_IDENTITY_UNSUPPORTED);
        }
        if (preview.requiresDependencyAcceptance() && !Boolean.TRUE.equals(form.acceptMissingDependencies())) {
            throw new BusinessException(Code.PLATFORM_CONFIG_DEPENDENCY_CONFIRMATION_REQUIRED);
        }
        var manifest = config.manifest();
        if (preview.existingPlatform() == null) {
            catalog.savePlatform(actor, new SocialPlatformSaveForm(manifest.platformKey(), manifest.name(),
                    SocialPlatformStatusEnum.DISABLED, false, false, false, null, form.reason()));
        }
        var drafts = new ArrayList<PlatformConfigImportResultDTO.DraftDTO>();
        var byKey = preview.scenes().stream().collect(java.util.stream.Collectors.toMap(
                PlatformConfigPreviewDTO.SceneDTO::sceneKey, value -> value));
        for (var scene : orderedScenes(manifest)) {
            boolean creating = byKey.get(scene.sceneKey()).existingScene() == null;
            var currentScene = creating
                    ? catalog.saveScene(actor, new PlatformSceneSaveForm(manifest.platformKey(), scene.sceneKey(),
                        scene.name(), scene.contentType(), scene.presentationSubtype(), scene.deliveryMode(),
                        scene.deliveryAction(), null, form.reason()))
                    : catalog.scene(scene.sceneKey());
            var draft = rules.saveDraft(actor, new PlatformRuleSaveForm(scene.sceneKey(), null, null, scene.rule(),
                    currentScene.version(), form.reason()));
            importResources(actor, manifest.platformKey(), scene.sceneKey(), draft.ruleBundleId(),
                    config.manifest().resources(), form.reason());
            drafts.add(new PlatformConfigImportResultDTO.DraftDTO(scene.sceneKey(), creating,
                    draft.ruleBundleId(), draft.versionNo(), draft.ruleHash(), scene.references()));
        }
        var result = new PlatformConfigImportResultDTO(receipt.getId(), form.requestId(), config.packageHash(),
                manifest.platformKey(), preview.existingPlatform() == null, List.copyOf(drafts));
        if (importMapper.complete(receipt.getId(), actor.userId(), requestHash, codec.encode(result)) != 1) {
            throw new BusinessException(Code.PLATFORM_CONFIG_RECEIPT_INVALID);
        }
        audit.recordSystemAction(actor.userId(), AUDIT_RESOURCE, receipt.getId(), IMPORT_ACTION,
                "previewed", "draftsCreated", "succeeded", String.valueOf(Code.SUCCESS.getCode()),
                JsonPayloads.objectNode().put("platformKey", manifest.platformKey())
                        .put("packageHash", config.packageHash()).put("previewHash", form.previewHash())
                        .put("ruleCount", drafts.size()).put("acceptedMissingDependencies", form.acceptMissingDependencies())
                        .put("reasonHash", codec.hash(Map.of("reason", form.reason()))));
        return result;
    }

    /**
     * 按原管理员与原请求只读回查提交回执；查无记录不证明在途请求已经失败。
     *
     * @param actor 当前认证管理员，不能读取其他管理员的恢复记录
     * @param requestId 原小写 UUID
     * @return 原提交结果，当前尚未看到提交时为空；不自动重新导入
     */
    public PlatformConfigImportResultDTO findImport(CurrentUserIdentity actor, String requestId) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ);
        if (requestId == null || !requestId.matches(
                "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var row = importMapper.findRequest(actor.userId(), requestId);
        return row == null ? null : replay(row, row.getRequestHash());
    }

    /**
     * 在一致数据库快照内导出明确选中的全局版本与公开引用，并写脱敏导出审计。
     * 无 HTTP/文件/模型/平台请求，不自动抓取引用，不导出私有验证内容。
     *
     * @param actor 服务端管理员
     * @param form 平台/场景/规则 CAS、hash 与明确证据 ID
     * @return 规范化配置包，生命周期与本地 ID 不进入包
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.REPEATABLE_READ,
            timeout = TRANSACTION_TIMEOUT_SECONDS)
    public PlatformConfigPackageDTO exportPackage(CurrentUserIdentity actor, PlatformConfigExportForm form) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ);
        requireForm(form);
        var platform = catalog.platform(form.platformKey());
        requireVersion(platform.version(), form.expectedPlatformVersion());
        var selected = new ArrayList<PlatformConfigManifestDTO.SceneDTO>();
        var keys = new HashSet<String>();
        var dictionaries = new LinkedHashSet<PlatformConfigManifestDTO.DictionaryDTO>();
        var mediaPolicies = new LinkedHashSet<PlatformConfigManifestDTO.MediaPolicyDTO>();
        var styleTemplates = new LinkedHashSet<PlatformConfigManifestDTO.StyleTemplateDTO>();
        for (var selection : form.rules()) {
            var rule = rules.rule(selection.ruleBundleId());
            var scene = catalog.scene(rule.sceneKey());
            requireVersion(scene.version(), selection.expectedSceneVersion());
            requireVersion(rule.version(), selection.expectedRuleVersion());
            if (!form.platformKey().equals(scene.platformKey()) || !keys.add(scene.sceneKey())
                    || !rule.ruleHash().equals(selection.ruleHash())) {
                throw new BusinessException(Code.PLATFORM_CONFIG_PACKAGE_INVALID, "规则不属于目标平台、重复或摘要已变化");
            }
            var references = exportReferences(selection, rule);
            collectResources(scene, rule, dictionaries, mediaPolicies, styleTemplates);
            selected.add(new PlatformConfigManifestDTO.SceneDTO(scene.sceneKey(), scene.name(),
                    enumValue(CreationContentTypeEnum.values(), scene.contentType(), CreationContentTypeEnum::getValue),
                    scene.presentationSubtype(),
                    enumValue(PlatformDeliveryModeEnum.values(), scene.deliveryMode(), PlatformDeliveryModeEnum::getValue),
                    enumValue(PlatformDeliveryActionEnum.values(), scene.deliveryAction(), PlatformDeliveryActionEnum::getValue),
                    rule.spec(), references));
        }
        selected.sort(Comparator.comparing(PlatformConfigManifestDTO.SceneDTO::sceneKey));
        int formatVersion = selected.stream().anyMatch(scene -> scene.rule().schemaVersion()
                == PlatformRuleValidationService.PROTOCOL_SCHEMA_VERSION)
                ? PlatformConfigPackageCodec.PROTOCOL_FORMAT_VERSION : PlatformConfigPackageCodec.FORMAT_VERSION;
        var result = codec.create(new PlatformConfigManifestDTO(formatVersion,
                platform.platformKey(), platform.name(), List.copyOf(selected),
                new PlatformConfigManifestDTO.ResourcesDTO(List.copyOf(dictionaries),
                        List.copyOf(mediaPolicies), List.copyOf(styleTemplates))));
        audit.recordSystemAction(actor.userId(), "social_platform", platform.id(), EXPORT_ACTION,
                platform.status(), platform.status(), "succeeded", String.valueOf(Code.SUCCESS.getCode()),
                JsonPayloads.objectNode().put("packageHash", result.packageHash())
                        .put("platformKey", platform.platformKey()).put("ruleCount", selected.size()));
        return result;
    }

    private List<PlatformConfigManifestDTO.ReferenceDTO> exportReferences(PlatformConfigExportForm.Selection selection,
                                                                          PlatformSceneRuleRefDTO rule) {
        if (new HashSet<>(selection.evidenceIds()).size() != selection.evidenceIds().size()) {
            throw new BusinessException(Code.PLATFORM_CONFIG_PACKAGE_INVALID, "不能重复选择证据");
        }
        var references = new HashSet<PlatformConfigManifestDTO.ReferenceDTO>();
        for (Long id : selection.evidenceIds()) {
            var row = evidenceMapper.selectById(id);
            if (row == null || !rule.sceneKey().equals(row.getSceneKey())
                    || (row.getRuleBundleId() != null && (!rule.ruleBundleId().equals(row.getRuleBundleId())
                        || !rule.ruleHash().equals(row.getRuleHash())))) {
                throw new BusinessException(Code.PLATFORM_CONFIG_PACKAGE_INVALID, "公开引用不属于所选场景或规则摘要");
            }
            references.add(new PlatformConfigManifestDTO.ReferenceDTO(
                    enumValue(PlatformEvidenceTypeEnum.values(), row.getSourceType(), PlatformEvidenceTypeEnum::getValue),
                    row.getSourceReference()));
        }
        return references.stream().sorted(Comparator
                .comparing((PlatformConfigManifestDTO.ReferenceDTO value) -> value.sourceType().getValue())
                .thenComparing(PlatformConfigManifestDTO.ReferenceDTO::sourceReference)).toList();
    }

    /** 导出所选规则实际依赖的后台资源，不携带源环境数据库主键。 */
    private void collectResources(PlatformSceneRefDTO scene, PlatformSceneRuleRefDTO rule,
            java.util.Set<PlatformConfigManifestDTO.DictionaryDTO> dictionaries,
            java.util.Set<PlatformConfigManifestDTO.MediaPolicyDTO> mediaPolicies,
            java.util.Set<PlatformConfigManifestDTO.StyleTemplateDTO> styleTemplates) {
        Set<String> requiredDictionaryKeys = new HashSet<>();
        collectDictionaryKeys(rule.spec().fieldsSchema(), requiredDictionaryKeys);
        for (String key : requiredDictionaryKeys) {
            TbPlatformDictionarySnapshot row = latestDictionary(scene, key);
            if (row == null) continue;
            dictionaries.add(new PlatformConfigManifestDTO.DictionaryDTO(
                        row.getSceneKey(), row.getDictionaryKey(), row.getExternalVersion(), row.getSource(),
                        row.getValuesJson(), row.getStatus(),
                        row.getExpiresAt() == null ? null : row.getExpiresAt().atOffset(ZoneOffset.UTC).toString()));
        }

        effectiveMediaRows(scene.sceneKey(), rule.ruleBundleId())
                .forEach(row -> mediaPolicies.add(new PlatformConfigManifestDTO.MediaPolicyDTO(
                        row.getSceneKey(), row.getRuleBundleId() == null ? "default" : "rule",
                        row.getRole(), row.getMimeTypesJson(), row.getContainerTypesJson(), row.getCodecsJson(),
                        row.getMinCount() == null ? 0 : row.getMinCount(),
                        row.getMaxCount() == null ? 1 : row.getMaxCount(), row.getMaxBytes(),
                        row.getMinWidthPx(), row.getMaxWidthPx(), row.getMinHeightPx(), row.getMaxHeightPx(),
                        row.getMinDurationMs(), row.getMaxDurationMs(), row.getMinBitrateKbps(),
                        row.getMaxBitrateKbps(), row.getAcquisitionMode(), row.getProcessingPolicyJson(),
                        row.getRightsPolicyJson(), row.getStatus())));

        if (rule.spec().stylePolicyKey() == null || rule.spec().stylePolicyKey().isBlank()) return;
        styleTemplateMapper.selectList(Wrappers.<TbPlatformStyleTemplate>lambdaQuery()
                        .eq(TbPlatformStyleTemplate::getSceneKey, scene.sceneKey())
                        .eq(TbPlatformStyleTemplate::getTemplateKey, rule.spec().stylePolicyKey())
                        .eq(TbPlatformStyleTemplate::getTemplateVersion, rule.spec().stylePolicyVersion())
                        .orderByDesc(TbPlatformStyleTemplate::getId)
                        .last("LIMIT 1"))
                .forEach(row -> styleTemplates.add(new PlatformConfigManifestDTO.StyleTemplateDTO(
                        row.getSceneKey(), row.getPlatformKey(),
                        enumValue(CreationContentTypeEnum.values(), row.getContentType(),
                                CreationContentTypeEnum::getValue),
                        row.getTemplateKey(), row.getTemplateVersion(), row.getSchemaJson(),
                        row.getPreviewJson(), row.getAdapterKey(), row.getMinAdapterVersion(),
                        row.getMaxAdapterVersion(), row.getStatus())));
    }

    private TbPlatformDictionarySnapshot latestDictionary(PlatformSceneRefDTO scene, String dictionaryKey) {
        var scoped = dictionaryMapper.selectList(Wrappers.<TbPlatformDictionarySnapshot>lambdaQuery()
                .eq(TbPlatformDictionarySnapshot::getPlatformKey, scene.platformKey())
                .eq(TbPlatformDictionarySnapshot::getSceneKey, scene.sceneKey())
                .eq(TbPlatformDictionarySnapshot::getDictionaryKey, dictionaryKey)
                .orderByDesc(TbPlatformDictionarySnapshot::getId)
                .last("LIMIT 1"));
        if (!scoped.isEmpty()) return scoped.getFirst();
        var global = dictionaryMapper.selectList(Wrappers.<TbPlatformDictionarySnapshot>lambdaQuery()
                .eq(TbPlatformDictionarySnapshot::getPlatformKey, scene.platformKey())
                .isNull(TbPlatformDictionarySnapshot::getSceneKey)
                .eq(TbPlatformDictionarySnapshot::getDictionaryKey, dictionaryKey)
                .orderByDesc(TbPlatformDictionarySnapshot::getId)
                .last("LIMIT 1"));
        return global.isEmpty() ? null : global.getFirst();
    }

    private List<TbPlatformMediaPolicy> effectiveMediaRows(String sceneKey, Long ruleBundleId) {
        var ruleRows = ruleBundleId == null ? List.<TbPlatformMediaPolicy>of()
                : mediaPolicyMapper.selectList(Wrappers.<TbPlatformMediaPolicy>lambdaQuery()
                        .eq(TbPlatformMediaPolicy::getSceneKey, sceneKey)
                        .eq(TbPlatformMediaPolicy::getRuleBundleId, ruleBundleId)
                        .orderByDesc(TbPlatformMediaPolicy::getId));
        var selected = ruleRows.isEmpty()
                ? mediaPolicyMapper.selectList(Wrappers.<TbPlatformMediaPolicy>lambdaQuery()
                        .eq(TbPlatformMediaPolicy::getSceneKey, sceneKey)
                        .isNull(TbPlatformMediaPolicy::getRuleBundleId)
                        .orderByDesc(TbPlatformMediaPolicy::getId))
                : ruleRows;
        var byRole = new LinkedHashMap<String, TbPlatformMediaPolicy>();
        selected.forEach(row -> byRole.putIfAbsent(row.getRole(), row));
        return byRole.values().stream()
                .sorted(java.util.Comparator.comparing(TbPlatformMediaPolicy::getRole)).toList();
    }

    private void collectDictionaryKeys(com.fasterxml.jackson.databind.JsonNode node, Set<String> result) {
        if (node == null || node.isNull()) return;
        if (node.isObject()) {
            for (String key : List.of("dictionaryKey", "x-dictionaryKey")) {
                var value = node.get(key);
                if (value != null && value.isTextual() && !value.asText().isBlank()) {
                    result.add(value.asText());
                }
            }
            JsonNode properties = node.get("properties");
            if (properties != null && properties.isObject()) {
                properties.elements().forEachRemaining(value -> collectDictionaryKeys(value, result));
            }
            for (String key : List.of("items", "not", "if", "then", "else")) {
                collectDictionaryKeys(node.get(key), result);
            }
            JsonNode allOf = node.get("allOf");
            if (allOf != null && allOf.isArray()) {
                allOf.forEach(value -> collectDictionaryKeys(value, result));
            }
            for (String key : java.util.List.of("anyOf", "oneOf", "not", "if", "then", "else")) {
                JsonNode branch = node.get(key);
                if (branch != null && branch.isArray()) {
                    branch.forEach(value -> collectDictionaryKeys(value, result));
                } else {
                    collectDictionaryKeys(branch, result);
                }
            }
        } else if (node.isArray()) {
            node.elements().forEachRemaining(value -> collectDictionaryKeys(value, result));
        }
    }

    /** 将配置包资源绑定到刚创建的本地规则版本；冲突资源不静默覆盖。 */
    private void importResources(CurrentUserIdentity actor, String platformKey, String sceneKey,
            Long ruleBundleId, PlatformConfigManifestDTO.ResourcesDTO resources, String reason) {
        resources.dictionaries().stream()
                .filter(value -> value.sceneKey() == null || sceneKey.equals(value.sceneKey())).forEach(value -> {
            var query = Wrappers.<TbPlatformDictionarySnapshot>lambdaQuery()
                    .eq(TbPlatformDictionarySnapshot::getPlatformKey, platformKey)
                    .eq(TbPlatformDictionarySnapshot::getDictionaryKey, value.dictionaryKey())
                    .eq(TbPlatformDictionarySnapshot::getExternalVersion, value.externalVersion())
                    .eq(TbPlatformDictionarySnapshot::getValuesJson, value.valuesJson())
                    .eq(TbPlatformDictionarySnapshot::getStatus, value.status());
            if (value.sceneKey() == null) query.isNull(TbPlatformDictionarySnapshot::getSceneKey);
            else query.eq(TbPlatformDictionarySnapshot::getSceneKey, sceneKey);
            var existing = dictionaryMapper.selectOne(query.last("LIMIT 1"));
            if (existing == null) {
                dictionaries.save(actor, new PlatformDictionarySaveForm(platformKey, value.sceneKey(),
                        value.dictionaryKey(), value.externalVersion(), value.source(), value.valuesJson(),
                        value.status(), value.expiresAt(), null, null, reason));
            }
        });

        resources.mediaPolicies().stream().filter(value -> sceneKey.equals(value.sceneKey())).forEach(value -> {
            Long targetRuleId = "rule".equals(value.scope()) ? ruleBundleId : null;
            var query = Wrappers.<TbPlatformMediaPolicy>lambdaQuery()
                    .eq(TbPlatformMediaPolicy::getSceneKey, sceneKey)
                    .eq(TbPlatformMediaPolicy::getRole, value.role());
            if (targetRuleId == null) {
                query.isNull(TbPlatformMediaPolicy::getRuleBundleId);
            } else {
                query.eq(TbPlatformMediaPolicy::getRuleBundleId, targetRuleId);
            }
            var existing = mediaPolicyMapper.selectOne(query.last("LIMIT 1"));
            if (existing != null) {
                if (!mediaPolicyMatches(existing, value)) {
                    throw new BusinessException(Code.PLATFORM_CONFIG_PACKAGE_INVALID,
                            "媒体策略资源与目标环境同身份配置冲突");
                }
                return;
            }
            mediaPolicies.save(actor, new PlatformMediaPolicySaveForm(sceneKey, targetRuleId, value.role(),
                    value.mimeTypesJson(), value.containerTypesJson(), value.codecsJson(), value.minCount(),
                    value.maxCount(), value.maxBytes(), value.minWidthPx(), value.maxWidthPx(),
                    value.minHeightPx(), value.maxHeightPx(), value.minDurationMs(), value.maxDurationMs(),
                    value.minBitrateKbps(), value.maxBitrateKbps(), value.acquisitionMode(),
                    value.processingPolicyJson(), value.rightsPolicyJson(), value.status(), null, null, reason));
        });

        resources.styleTemplates().stream().filter(value -> sceneKey.equals(value.sceneKey())).forEach(value -> {
            var existing = styleTemplateMapper.selectOne(Wrappers.<TbPlatformStyleTemplate>lambdaQuery()
                    .eq(TbPlatformStyleTemplate::getSceneKey, sceneKey)
                    .eq(TbPlatformStyleTemplate::getTemplateKey, value.templateKey())
                    .eq(TbPlatformStyleTemplate::getTemplateVersion, value.templateVersion())
                    .last("LIMIT 1"));
            if (existing != null) {
                if (!styleTemplateMatches(existing, value)) {
                    throw new BusinessException(Code.PLATFORM_CONFIG_PACKAGE_INVALID,
                            "样式模板资源与目标环境同身份配置冲突");
                }
                return;
            }
            styleTemplates.save(actor, new PlatformStyleTemplateSaveForm(platformKey, sceneKey,
                    value.contentType(), value.templateKey(), value.templateVersion(), value.schemaJson(),
                    value.previewJson(), value.adapterKey(), value.minAdapterVersion(), value.maxAdapterVersion(),
                    value.status(), null, null, reason));
        });
    }

    private boolean mediaPolicyMatches(TbPlatformMediaPolicy row,
            PlatformConfigManifestDTO.MediaPolicyDTO value) {
        return jsonEquals(row.getMimeTypesJson(), value.mimeTypesJson())
                && jsonEquals(row.getContainerTypesJson(), value.containerTypesJson())
                && jsonEquals(row.getCodecsJson(), value.codecsJson())
                && Objects.equals(row.getMinCount(), value.minCount())
                && Objects.equals(row.getMaxCount(), value.maxCount())
                && Objects.equals(row.getMaxBytes(), value.maxBytes())
                && Objects.equals(row.getMinWidthPx(), value.minWidthPx())
                && Objects.equals(row.getMaxWidthPx(), value.maxWidthPx())
                && Objects.equals(row.getMinHeightPx(), value.minHeightPx())
                && Objects.equals(row.getMaxHeightPx(), value.maxHeightPx())
                && Objects.equals(row.getMinDurationMs(), value.minDurationMs())
                && Objects.equals(row.getMaxDurationMs(), value.maxDurationMs())
                && Objects.equals(row.getMinBitrateKbps(), value.minBitrateKbps())
                && Objects.equals(row.getMaxBitrateKbps(), value.maxBitrateKbps())
                && Objects.equals(row.getAcquisitionMode(), value.acquisitionMode())
                && jsonEquals(row.getProcessingPolicyJson(), value.processingPolicyJson())
                && jsonEquals(row.getRightsPolicyJson(), value.rightsPolicyJson())
                && Objects.equals(row.getStatus(), value.status());
    }

    private boolean styleTemplateMatches(TbPlatformStyleTemplate row,
            PlatformConfigManifestDTO.StyleTemplateDTO value) {
        return Objects.equals(row.getPlatformKey(), value.platformKey())
                && Objects.equals(row.getContentType(), value.contentType().getValue())
                && jsonEquals(row.getSchemaJson(), value.schemaJson())
                && jsonEquals(row.getPreviewJson(), value.previewJson())
                && Objects.equals(row.getAdapterKey(), value.adapterKey())
                && Objects.equals(row.getMinAdapterVersion(), value.minAdapterVersion())
                && Objects.equals(row.getMaxAdapterVersion(), value.maxAdapterVersion())
                && Objects.equals(row.getStatus(), value.status());
    }

    private boolean jsonEquals(String left, String right) {
        if (left == null || left.isBlank()) return right == null || right.isBlank();
        if (right == null || right.isBlank()) return false;
        var leftNode = JsonPayloads.parseJson(left);
        var rightNode = JsonPayloads.parseJson(right);
        return leftNode != null && rightNode != null && leftNode.equals(rightNode);
    }

    /** 先锁平台，再按稳定键锁场景；预览对象包含保留的原值，不只比较客户端自报 CAS。 */
    private PlatformConfigPreviewDTO inspect(PlatformConfigPackageDTO config, boolean lock) {
        var manifest = config.manifest();
        validateIncomingResources(manifest);
        var platformRow = lock ? platformMapper.lockByPlatformKey(manifest.platformKey())
                : platformMapper.selectOne(Wrappers.<TbSocialPlatform>lambdaQuery()
                        .eq(TbSocialPlatform::getPlatformKey, manifest.platformKey()));
        SocialPlatformRefDTO platform = platformRow == null ? null : new SocialPlatformRefDTO(platformRow.getId(),
                platformRow.getPlatformKey(), platformRow.getName(), platformRow.getStatus(),
                Boolean.TRUE.equals(platformRow.getAllowAddAccount()), Boolean.TRUE.equals(platformRow.getAllowPrepare()),
                Boolean.TRUE.equals(platformRow.getAllowSubmit()), platformRow.getVersion());
        var scenes = new ArrayList<PlatformConfigPreviewDTO.SceneDTO>();
        for (var incoming : orderedScenes(manifest)) {
            var row = lock ? sceneMapper.lockBySceneKey(incoming.sceneKey())
                    : sceneMapper.selectOne(Wrappers.<TbPlatformScene>lambdaQuery()
                            .eq(TbPlatformScene::getSceneKey, incoming.sceneKey()));
            var current = row == null ? null : catalog.scene(row.getSceneKey());
            var proposed = new PlatformSceneRefDTO(null, manifest.platformKey(), incoming.sceneKey(), incoming.name(),
                    incoming.contentType().getValue(), incoming.presentationSubtype(), incoming.deliveryMode().getValue(),
                    incoming.deliveryAction().getValue(), incoming.deliveryAction().getSuccessMeaning(), null, null,
                    true, false, null);
            boolean identityMatches = current == null || (platform != null
                    && current.platformKey().equals(proposed.platformKey())
                    && current.contentType().equals(proposed.contentType())
                    && Objects.equals(current.presentationSubtype(), proposed.presentationSubtype())
                    && current.deliveryMode().equals(proposed.deliveryMode())
                    && current.deliveryAction().equals(proposed.deliveryAction()));
            scenes.add(new PlatformConfigPreviewDTO.SceneDTO(incoming.sceneKey(), current, identityMatches,
                    ruleValidation.compile(incoming.rule()).ruleHash(),
                    dependencies.inspect(proposed, null, incoming.rule(),
                            resourcesForScene(manifest.resources(), incoming.sceneKey()))));
        }
        boolean allowed = scenes.stream().allMatch(value -> value.identityMatches()
                && value.dependency().platformIdentitySupported());
        boolean missing = scenes.stream().anyMatch(value -> !value.dependency().missingCapabilities().isEmpty());
        // null 原平台是有意义的“必须仍不存在”，不能用缺省 Map 项替代。
        var binding = new PreviewBinding(config.packageHash(), platform, List.copyOf(scenes));
        return new PlatformConfigPreviewDTO(codec.encode(config), config.packageHash(), codec.hash(binding),
                platform, List.copyOf(scenes), allowed, missing);
    }

    private List<PlatformConfigManifestDTO.SceneDTO> orderedScenes(PlatformConfigManifestDTO manifest) {
        return manifest.scenes().stream().sorted(Comparator.comparing(PlatformConfigManifestDTO.SceneDTO::sceneKey)).toList();
    }

    private PlatformConfigManifestDTO.ResourcesDTO resourcesForScene(
            PlatformConfigManifestDTO.ResourcesDTO resources, String sceneKey) {
        if (resources == null) return PlatformConfigManifestDTO.ResourcesDTO.empty();
        return new PlatformConfigManifestDTO.ResourcesDTO(
                resources.dictionaries().stream()
                        .filter(value -> value.sceneKey() == null || sceneKey.equals(value.sceneKey())).toList(),
                resources.mediaPolicies().stream().filter(value -> sceneKey.equals(value.sceneKey())).toList(),
                resources.styleTemplates().stream().filter(value -> sceneKey.equals(value.sceneKey())).toList());
    }

    /**
     * 配置包预览阶段就校验携带资源的语义和身份，避免“预览可导入、实际导入才失败”。
     * 这里只做本地有限校验，不读取目标库、不联网、不自动激活。
     */
    private void validateIncomingResources(PlatformConfigManifestDTO manifest) {
        var sceneMap = manifest.scenes().stream().collect(
                java.util.stream.Collectors.toMap(PlatformConfigManifestDTO.SceneDTO::sceneKey,
                        PlatformConfigManifestDTO.SceneDTO::rule));
        var dictionaryKeys = new HashSet<String>();
        for (var value : manifest.resources().dictionaries()) {
            require((value.sceneKey() == null || sceneMap.containsKey(value.sceneKey()))
                    && value.valuesJson() != null
                    && !value.valuesJson().isBlank() && JsonPayloads.parseJson(value.valuesJson()) != null
                    && (JsonPayloads.parseJson(value.valuesJson()).isArray()
                    || JsonPayloads.parseJson(value.valuesJson()).isObject())
                    && dictionaryKeys.add(String.valueOf(value.sceneKey()) + "\n" + value.dictionaryKey()),
                    "配置包字典资源无效、重复或不属于场景");
            if (value.expiresAt() != null && !value.expiresAt().isBlank()) {
                try {
                    OffsetDateTime.parse(value.expiresAt());
                } catch (RuntimeException exception) {
                    throw new BusinessException(Code.PLATFORM_CONFIG_PACKAGE_INVALID, "配置包字典过期时间无效");
                }
            }
        }
        var mediaKeys = new HashSet<String>();
        for (var value : manifest.resources().mediaPolicies()) {
            PlatformRuleSpecDTO rule = sceneMap.get(value.sceneKey());
            require(rule != null && ("default".equals(value.scope()) || "rule".equals(value.scope()))
                    && value.minCount() >= 0 && value.maxCount() >= value.minCount()
                    && JsonPayloads.parseJson(value.mimeTypesJson()) != null
                    && JsonPayloads.parseJson(value.mimeTypesJson()).isArray()
                    && !JsonPayloads.parseJson(value.mimeTypesJson()).isEmpty()
                    && (value.containerTypesJson() == null || value.containerTypesJson().isBlank()
                        || JsonPayloads.parseJson(value.containerTypesJson()) != null)
                    && (value.codecsJson() == null || value.codecsJson().isBlank()
                        || JsonPayloads.parseJson(value.codecsJson()) != null)
                    && mediaPolicySchemas.valid(value.acquisitionMode(), value.processingPolicyJson(),
                    value.rightsPolicyJson()), "配置包媒体策略无效或不属于场景");
            require(rule.mediaRules().stream().anyMatch(item -> item.role().equals(value.role())),
                    "配置包媒体策略角色未在规则中声明");
            require(value.minWidthPx() == null || value.maxWidthPx() == null
                    || value.minWidthPx() <= value.maxWidthPx(), "配置包媒体宽度范围无效");
            require(value.minHeightPx() == null || value.maxHeightPx() == null
                    || value.minHeightPx() <= value.maxHeightPx(), "配置包媒体高度范围无效");
            require(value.minDurationMs() == null || value.maxDurationMs() == null
                    || value.minDurationMs() <= value.maxDurationMs(), "配置包媒体时长范围无效");
            require(value.minBitrateKbps() == null || value.maxBitrateKbps() == null
                    || value.minBitrateKbps() <= value.maxBitrateKbps(), "配置包媒体码率范围无效");
            require(mediaKeys.add(value.sceneKey() + "\n" + value.scope() + "\n" + value.role()),
                    "配置包媒体策略重复");
        }
        var styleKeys = new HashSet<String>();
        for (var value : manifest.resources().styleTemplates()) {
            PlatformRuleSpecDTO rule = sceneMap.get(value.sceneKey());
            var scene = manifest.scenes().stream()
                    .filter(item -> item.sceneKey().equals(value.sceneKey()))
                    .findFirst().orElse(null);
            require(rule != null && manifest.platformKey().equals(value.platformKey())
                    && value.templateVersion() > 0 && value.minAdapterVersion() > 0
                    && value.maxAdapterVersion() >= value.minAdapterVersion()
                    && value.templateKey().equals(rule.stylePolicyKey())
                    && value.templateVersion() == rule.stylePolicyVersion()
                    && scene != null && value.contentType() == scene.contentType()
                    && !styleTemplateSchemas.allowedBlocks(value.schemaJson(), value.contentType().getValue()).isEmpty(),
                    "配置包样式模板无效、未绑定规则或成品形式不一致");
            require(styleKeys.add(value.sceneKey() + "\n" + value.templateKey()
                    + "\n" + value.templateVersion()), "配置包样式模板重复");
        }
    }

    private void require(boolean condition, String message) {
        if (!condition) throw new BusinessException(Code.PLATFORM_CONFIG_PACKAGE_INVALID, message);
    }

    /** 重放只核对永久回执，不因目标草稿后来编辑、激活或目录停用而再次创建版本。 */
    private PlatformConfigImportResultDTO replay(TbPlatformConfigImport row, String requestHash) {
        if (row == null || row.getResultJson() == null || !Objects.equals(row.getDeleted(), 0)) {
            throw new BusinessException(Code.PLATFORM_CONFIG_RECEIPT_INVALID);
        }
        if (!Objects.equals(requestHash, row.getRequestHash())) {
            throw new BusinessException(Code.PLATFORM_CONFIG_REQUEST_CONFLICT);
        }
        var result = codec.readResult(row.getResultJson());
        if (result == null || !Objects.equals(result.importId(), row.getId())
                || !Objects.equals(result.requestId(), row.getRequestId())
                || !Objects.equals(result.packageHash(), row.getPackageHash())
                || !Objects.equals(result.platformKey(), row.getPlatformKey())
                || result.rules() == null || result.rules().isEmpty() || result.rules().size() > MAX_SCENES) {
            throw new BusinessException(Code.PLATFORM_CONFIG_RECEIPT_INVALID);
        }
        var keys = new HashSet<String>();
        var ids = new HashSet<Long>();
        for (var rule : result.rules()) {
            if (rule == null || rule.sceneKey() == null || !keys.add(rule.sceneKey())
                    || !rule.sceneKey().startsWith(result.platformKey() + ".")
                    || rule.ruleBundleId() == null || rule.ruleBundleId() <= 0 || !ids.add(rule.ruleBundleId())
                    || rule.versionNo() < 1 || rule.ruleHash() == null || !rule.ruleHash().matches("[a-f0-9]{64}")
                    || rule.references() == null || rule.references().size() > MAX_REFERENCES
                    || new HashSet<>(rule.references()).size() != rule.references().size()
                    || rule.references().stream().anyMatch(reference ->
                            reference == null || !validator.validate(reference).isEmpty())) {
                throw new BusinessException(Code.PLATFORM_CONFIG_RECEIPT_INVALID);
            }
        }
        return result;
    }

    private void requireForm(Object form) {
        if (form == null || !validator.validate(form).isEmpty()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
    }

    private void requireVersion(Long actual, Long expected) {
        if (!Objects.equals(actual, expected)) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
    }

    private <T> T enumValue(T[] values, String key, java.util.function.Function<T, String> value) {
        return Arrays.stream(values).filter(item -> Objects.equals(key, value.apply(item))).findFirst()
                .orElseThrow(() -> new BusinessException(Code.PLATFORM_CONFIG_PACKAGE_INVALID));
    }

    /** 只用于预览摘要；不包含时间等会令相同条件无谓失效的瞬态值。 */
    private record PreviewBinding(String packageHash, SocialPlatformRefDTO platform,
                                  List<PlatformConfigPreviewDTO.SceneDTO> scenes) {}
}
