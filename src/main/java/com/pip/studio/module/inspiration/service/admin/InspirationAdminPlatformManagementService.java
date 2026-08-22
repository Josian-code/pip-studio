package com.pip.studio.module.inspiration.service.admin;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminChangePreviewSnapshot;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminPlatformCreateForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminPlatformUpdateForm;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminChangePreviewVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminFieldChangeVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminPlatformUserSummaryVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminPlatformVO;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * 资讯选题后台平台主数据维护服务。
 */
@Service
@RequiredArgsConstructor
public class InspirationAdminPlatformManagementService {

    private static final Set<String> PLATFORM_TYPES = Set.of(
            "social", "media", "search", "community", "blog", "organization", "other"
    );
    private static final Set<String> LIFECYCLE_STATUSES = Set.of(
            "active", "paused", "restricted", "disabled"
    );

    private final TbInspirationPlatformMapper platformMapper;
    private final TbHotspotItemMapper hotspotItemMapper;
    private final TbInspirationChannelMapper channelMapper;
    private final InspirationAdminCatalogQueryService queryService;
    private final InspirationAdminChangePreviewCacheService previewCacheService;
    private final HotspotCacheService hotspotCacheService;
    private final AuditLogService auditLogService;

    /**
     * 新增一个默认隐藏的平台主数据。
     *
     * @param form           新增表单
     * @param operatorUserId 管理员用户 ID
     * @return 新增后的平台详情
     */
    @Transactional
    public InspirationAdminPlatformVO create(InspirationAdminPlatformCreateForm form, Long operatorUserId) {
        String platformKey = normalizeKey(form == null ? "" : form.getPlatformKey());
        try {
            validateOperator(operatorUserId);
            requireForm(form);
            validatePlatformFields(
                    platformKey,
                    form.getPlatformName(),
                    form.getPlatformType(),
                    form.getDefaultRegion(),
                    form.getDefaultLanguage(),
                    form.getDefaultTimezone(),
                    form.getHomeUrl(),
                    form.getLogoSourceUrl(),
                    form.getLifecycleStatus(),
                    form.getHeatWeight()
            );
            if (platformMapper.selectCount(Wrappers.<TbInspirationPlatform>lambdaQuery()
                    .eq(TbInspirationPlatform::getPlatformKey, platformKey)) > 0L) {
                throw new BusinessException(Code.INSP_DUPLICATE_IDENTITY, "平台标识已存在");
            }

            TbInspirationPlatform platform = new TbInspirationPlatform();
            platform.setPlatformKey(platformKey);
            platform.setPlatformName(clean(form.getPlatformName()));
            platform.setPlatformType(normalizeEnum(form.getPlatformType()));
            platform.setDefaultRegion(normalizeEnum(form.getDefaultRegion()));
            platform.setDefaultLanguage(normalizeLanguage(form.getDefaultLanguage()));
            platform.setDefaultTimezone(clean(form.getDefaultTimezone()));
            platform.setHomeUrl(nullableUrl(form.getHomeUrl()));
            platform.setLogoSourceUrl(nullableText(form.getLogoSourceUrl()));
            platform.setLogoStorageKey(nullableText(form.getLogoStorageKey()));
            platform.setAliasJson(JsonPayloads.toTextArrayJson(normalizeAliases(form.getAliases())));
            platform.setCatalogVisible(false);
            platform.setLifecycleStatus(normalizeEnum(form.getLifecycleStatus()));
            platform.setHeatWeight(form.getHeatWeight());
            platform.setSortWeight(form.getSortWeight());
            platform.setMetaJson("{}");
            platform.setOperatorUserId(operatorUserId);
            platformMapper.insert(platform);

            auditLogService.recordSystemAction(
                    operatorUserId,
                    "inspiration_platform",
                    platform.getId(),
                    "inspiration.platform.create",
                    "missing",
                    platform.getLifecycleStatus(),
                    "succeeded",
                    "200",
                    createAuditSummary(null, platform, "", "")
            );
            invalidateAfterCommit();
            return queryService.getPlatform(platformKey);
        } catch (RuntimeException exception) {
            recordFailure(operatorUserId, 0L, "inspiration.platform.create", "missing", exception, platformKey);
            throw exception;
        }
    }

    /**
     * 计算平台高风险字段变更影响，不修改业务数据。
     *
     * @param form 平台完整编辑快照
     * @return 不可变预览
     */
    public InspirationAdminChangePreviewVO preview(InspirationAdminPlatformUpdateForm form) {
        requireForm(form);
        TbInspirationPlatform current = requirePlatform(form.getPlatformKey());
        requireVersion(current.getVersion(), form.getVersion());
        hydrateProtectedUpdateFields(current, form);
        validatePlatformFields(
                current.getPlatformKey(),
                form.getPlatformName(),
                form.getPlatformType(),
                form.getDefaultRegion(),
                form.getDefaultLanguage(),
                form.getDefaultTimezone(),
                form.getHomeUrl(),
                form.getLogoSourceUrl(),
                form.getLifecycleStatus(),
                form.getHeatWeight()
        );
        validateLifecycleTransition(current.getLifecycleStatus(), form.getLifecycleStatus());

        List<InspirationAdminFieldChangeVO> changes = platformChanges(current, form);
        boolean highRisk = changes.stream().anyMatch(change -> Boolean.TRUE.equals(change.getHighRisk()));
        long affectedChannels = channelMapper.selectCount(
                Wrappers.lambdaQuery(com.pip.studio.module.inspiration.entity.TbInspirationChannel.class)
                        .eq(com.pip.studio.module.inspiration.entity.TbInspirationChannel::getPlatformId, current.getId())
        );
        InspirationAdminPlatformUserSummaryVO users = queryService.getPlatformUserSummary(current.getPlatformKey());
        long affectedSubscriptions = users.getSubscriptionCount() == null ? 0L : users.getSubscriptionCount();
        long affectedWorkspaces = users.getSubscriptionWorkspaceCount() == null ? 0L : users.getSubscriptionWorkspaceCount();
        boolean rebuildRequired = changed(current.getHeatWeight(), form.getHeatWeight());
        String riskLevel = highRisk ? (affectedSubscriptions > 0L || affectedChannels > 1L ? "high" : "medium") : "low";
        String payloadHash = platformPayloadHash(form);
        InspirationAdminChangePreviewSnapshot snapshot = InspirationAdminChangePreviewSnapshot.builder()
                .objectType("platform")
                .objectId(current.getId())
                .objectVersion(current.getVersion())
                .payloadHash(payloadHash)
                .riskLevel(riskLevel)
                .affectedChannelCount(Math.toIntExact(Math.min(Integer.MAX_VALUE, affectedChannels)))
                .affectedSubscriptionCount(affectedSubscriptions)
                .affectedWorkspaceCount(affectedWorkspaces)
                .rebuildRequired(rebuildRequired)
                .reasonRequired(highRisk)
                .changesJson(JsonPayloads.toJsonString(changes))
                .build();
        String token = previewCacheService.save(snapshot);
        return InspirationAdminChangePreviewVO.builder()
                .previewToken(token)
                .objectType("platform")
                .objectId(current.getId())
                .objectVersion(current.getVersion())
                .riskLevel(riskLevel)
                .affectedChannelCount(snapshot.getAffectedChannelCount())
                .affectedSubscriptionCount(affectedSubscriptions)
                .affectedWorkspaceCount(affectedWorkspaces)
                .rebuildRequired(rebuildRequired)
                .reasonRequired(highRisk)
                .blockingReasonCodes(List.of())
                .changes(changes)
                .asOfTime(snapshot.getAsOfTime())
                .expiresTime(snapshot.getExpiresTime())
                .build();
    }

    /**
     * 按完整表单更新平台主数据。高风险字段变更必须引用未过期预览。
     *
     * @param form           编辑表单
     * @param operatorUserId 管理员用户 ID
     * @return 更新后的平台详情
     */
    @Transactional
    public InspirationAdminPlatformVO update(InspirationAdminPlatformUpdateForm form, Long operatorUserId) {
        Long resourceId = 0L;
        String beforeStatus = "unknown";
        try {
            validateOperator(operatorUserId);
            requireForm(form);
            TbInspirationPlatform current = requirePlatform(form.getPlatformKey());
            resourceId = current.getId();
            beforeStatus = clean(current.getLifecycleStatus());
            requireVersion(current.getVersion(), form.getVersion());
            hydrateProtectedUpdateFields(current, form);
            validatePlatformFields(
                    current.getPlatformKey(),
                    form.getPlatformName(),
                    form.getPlatformType(),
                    form.getDefaultRegion(),
                    form.getDefaultLanguage(),
                    form.getDefaultTimezone(),
                    form.getHomeUrl(),
                    form.getLogoSourceUrl(),
                    form.getLifecycleStatus(),
                    form.getHeatWeight()
            );
            validateLifecycleTransition(current.getLifecycleStatus(), form.getLifecycleStatus());
            List<InspirationAdminFieldChangeVO> changes = platformChanges(current, form);
            boolean highRisk = changes.stream().anyMatch(change -> Boolean.TRUE.equals(change.getHighRisk()));
            if (highRisk) {
                requireReason(form.getReason());
                previewCacheService.require(
                        form.getPreviewToken(),
                        "platform",
                        current.getId(),
                        current.getVersion(),
                        platformPayloadHash(form)
                );
            }
            if (Boolean.TRUE.equals(form.getCatalogVisible()) && !Boolean.TRUE.equals(current.getCatalogVisible())) {
                requirePlatformReadyForCatalog(current.getPlatformKey(), form);
            }

            int updated = platformMapper.update(null, Wrappers.<TbInspirationPlatform>lambdaUpdate()
                    .eq(TbInspirationPlatform::getId, current.getId())
                    .eq(TbInspirationPlatform::getVersion, form.getVersion())
                    .set(TbInspirationPlatform::getPlatformName, clean(form.getPlatformName()))
                    .set(TbInspirationPlatform::getPlatformType, normalizeEnum(form.getPlatformType()))
                    .set(TbInspirationPlatform::getDefaultRegion, normalizeEnum(form.getDefaultRegion()))
                    .set(TbInspirationPlatform::getDefaultLanguage, normalizeLanguage(form.getDefaultLanguage()))
                    .set(TbInspirationPlatform::getDefaultTimezone, clean(form.getDefaultTimezone()))
                    .set(TbInspirationPlatform::getHomeUrl, nullableUrl(form.getHomeUrl()))
                    .set(TbInspirationPlatform::getLogoSourceUrl, nullableText(form.getLogoSourceUrl()))
                    .set(TbInspirationPlatform::getLogoStorageKey, nullableText(form.getLogoStorageKey()))
                    .set(TbInspirationPlatform::getAliasJson, JsonPayloads.toTextArrayJson(normalizeAliases(form.getAliases())))
                    .set(TbInspirationPlatform::getCatalogVisible, form.getCatalogVisible())
                    .set(TbInspirationPlatform::getLifecycleStatus, normalizeEnum(form.getLifecycleStatus()))
                    .set(TbInspirationPlatform::getHeatWeight, form.getHeatWeight())
                    .set(TbInspirationPlatform::getSortWeight, form.getSortWeight())
                    .set(TbInspirationPlatform::getOperatorUserId, operatorUserId)
                    .setSql("f_version = f_version + 1, f_update_time = CURRENT_TIMESTAMP"));
            if (updated != 1) {
                throw new BusinessException(Code.INSP_VERSION_CONFLICT);
            }
            hotspotItemMapper.markHotspotsDirtyByPlatformIds(List.of(current.getId()));

            TbInspirationPlatform after = requirePlatform(current.getPlatformKey());
            auditLogService.recordSystemAction(
                    operatorUserId,
                    "inspiration_platform",
                    current.getId(),
                    "inspiration.platform.update",
                    beforeStatus,
                    after.getLifecycleStatus(),
                    "succeeded",
                    "200",
                    createAuditSummary(current, after, form.getReason(), form.getPreviewToken())
            );
            invalidateAfterCommit();
            return queryService.getPlatform(current.getPlatformKey());
        } catch (RuntimeException exception) {
            recordFailure(
                    operatorUserId,
                    resourceId,
                    "inspiration.platform.update",
                    beforeStatus,
                    exception,
                    form == null ? "" : form.getPlatformKey()
            );
            throw exception;
        }
    }

    private TbInspirationPlatform requirePlatform(String platformKey) {
        String key = normalizeKey(platformKey);
        TbInspirationPlatform platform = platformMapper.selectOne(Wrappers.<TbInspirationPlatform>lambdaQuery()
                .eq(TbInspirationPlatform::getPlatformKey, key)
                .last("LIMIT 1"));
        if (platform == null) {
            throw new BusinessException(Code.INSP_RESOURCE_NOT_FOUND);
        }
        return platform;
    }

    /**
     * 平台详情只返回最终可访问 Logo，不回显源地址和本地存储 Key。编辑请求省略这些字段时保持原值。
     */
    private void hydrateProtectedUpdateFields(
            TbInspirationPlatform current,
            InspirationAdminPlatformUpdateForm form
    ) {
        if (form.getLogoSourceUrl() == null) {
            form.setLogoSourceUrl(current.getLogoSourceUrl());
        }
        if (form.getLogoStorageKey() == null) {
            form.setLogoStorageKey(current.getLogoStorageKey());
        }
    }

    private void requirePlatformReadyForCatalog(String platformKey, InspirationAdminPlatformUpdateForm form) {
        if (clean(form.getHomeUrl()).isBlank()
                || (clean(form.getLogoSourceUrl()).isBlank() && clean(form.getLogoStorageKey()).isBlank())) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "平台官网和 Logo 完整后才能显示入口");
        }
        InspirationAdminPlatformVO summary = queryService.getPlatform(platformKey);
        int available = safeInt(summary.getAvailableHotlistChannelCount())
                + safeInt(summary.getAvailableSubscriptionChannelCount());
        if (available <= 0) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "平台至少需要一个前台可用渠道才能显示入口");
        }
    }

    private List<InspirationAdminFieldChangeVO> platformChanges(
            TbInspirationPlatform current,
            InspirationAdminPlatformUpdateForm form
    ) {
        List<InspirationAdminFieldChangeVO> changes = new ArrayList<>();
        addChange(changes, "platformName", "平台名称", current.getPlatformName(), clean(form.getPlatformName()), false);
        addChange(changes, "platformType", "平台类型", current.getPlatformType(), normalizeEnum(form.getPlatformType()), false);
        addChange(changes, "defaultRegion", "默认区域", current.getDefaultRegion(), normalizeEnum(form.getDefaultRegion()), false);
        addChange(changes, "defaultLanguage", "默认语言", current.getDefaultLanguage(), normalizeLanguage(form.getDefaultLanguage()), false);
        addChange(changes, "defaultTimezone", "默认时区", current.getDefaultTimezone(), clean(form.getDefaultTimezone()), false);
        addChange(changes, "homeUrl", "平台官网", clean(current.getHomeUrl()), clean(form.getHomeUrl()), false);
        addChange(changes, "logoSourceUrl", "平台 Logo", clean(current.getLogoSourceUrl()), clean(form.getLogoSourceUrl()), false);
        addChange(changes, "logoStorageKey", "Logo 存储", clean(current.getLogoStorageKey()), clean(form.getLogoStorageKey()), false);
        addChange(
                changes,
                "aliases",
                "别名",
                String.join("、", normalizeAliases(JsonPayloads.parseTextArray(current.getAliasJson()))),
                String.join("、", normalizeAliases(form.getAliases())),
                false
        );
        addChange(changes, "catalogVisible", "前台目录入口", current.getCatalogVisible(), form.getCatalogVisible(), true);
        addChange(changes, "lifecycleStatus", "平台生命周期", current.getLifecycleStatus(), normalizeEnum(form.getLifecycleStatus()), true);
        addChange(changes, "heatWeight", "平台热度权重", current.getHeatWeight(), form.getHeatWeight(), true);
        addChange(changes, "sortWeight", "目录排序值", current.getSortWeight(), form.getSortWeight(), false);
        return changes;
    }

    private String platformPayloadHash(InspirationAdminPlatformUpdateForm form) {
        ObjectNode payload = JsonPayloads.objectNode();
        payload.put("platformKey", normalizeKey(form.getPlatformKey()));
        payload.put("version", form.getVersion());
        payload.put("platformName", clean(form.getPlatformName()));
        payload.put("platformType", normalizeEnum(form.getPlatformType()));
        payload.put("defaultRegion", normalizeEnum(form.getDefaultRegion()));
        payload.put("defaultLanguage", normalizeLanguage(form.getDefaultLanguage()));
        payload.put("defaultTimezone", clean(form.getDefaultTimezone()));
        payload.put("homeUrl", clean(form.getHomeUrl()));
        payload.put("logoSourceUrl", clean(form.getLogoSourceUrl()));
        payload.put("logoStorageKey", clean(form.getLogoStorageKey()));
        payload.set("aliases", JsonPayloads.toJsonNode(normalizeAliases(form.getAliases())));
        payload.put("catalogVisible", Boolean.TRUE.equals(form.getCatalogVisible()));
        payload.put("lifecycleStatus", normalizeEnum(form.getLifecycleStatus()));
        payload.put("heatWeight", form.getHeatWeight());
        payload.put("sortWeight", form.getSortWeight());
        return hotspotCacheService.queryHash(payload);
    }

    private ObjectNode createAuditSummary(
            TbInspirationPlatform before,
            TbInspirationPlatform after,
            String reason,
            String previewToken
    ) {
        ObjectNode summary = JsonPayloads.objectNode();
        summary.put("reason", clean(reason));
        summary.put("previewToken", clean(previewToken));
        summary.set("before", platformAuditSnapshot(before));
        summary.set("after", platformAuditSnapshot(after));
        return summary;
    }

    private ObjectNode platformAuditSnapshot(TbInspirationPlatform platform) {
        ObjectNode node = JsonPayloads.objectNode();
        if (platform == null) {
            return node;
        }
        node.put("platformId", platform.getId());
        node.put("platformKey", clean(platform.getPlatformKey()));
        node.put("platformName", clean(platform.getPlatformName()));
        node.put("platformType", clean(platform.getPlatformType()));
        node.put("catalogVisible", Boolean.TRUE.equals(platform.getCatalogVisible()));
        node.put("lifecycleStatus", clean(platform.getLifecycleStatus()));
        node.put("heatWeight", platform.getHeatWeight());
        node.put("sortWeight", platform.getSortWeight());
        node.put("version", platform.getVersion());
        return node;
    }

    private void validatePlatformFields(
            String platformKey,
            String platformName,
            String platformType,
            String defaultRegion,
            String defaultLanguage,
            String defaultTimezone,
            String homeUrl,
            String logoSourceUrl,
            String lifecycleStatus,
            BigDecimal heatWeight
    ) {
        if (platformKey.isBlank()
                || clean(platformName).isBlank()
                || !PLATFORM_TYPES.contains(normalizeEnum(platformType))
                || normalizeEnum(defaultRegion).isBlank()
                || normalizeLanguage(defaultLanguage).isBlank()
                || !LIFECYCLE_STATUSES.contains(normalizeEnum(lifecycleStatus))
                || heatWeight == null
                || heatWeight.compareTo(new BigDecimal("0.1000")) < 0
                || heatWeight.compareTo(new BigDecimal("10.0000")) > 0) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
        }
        validateTimezone(defaultTimezone);
        validateOptionalHttpUrl(homeUrl);
        validateOptionalAssetUrl(logoSourceUrl);
    }

    private void validateLifecycleTransition(String currentStatus, String targetStatus) {
        String current = normalizeEnum(currentStatus);
        String target = normalizeEnum(targetStatus);
        if ("disabled".equals(current) && !"disabled".equals(target)) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "停用平台本期不允许直接恢复");
        }
    }

    private void validateTimezone(String timezone) {
        try {
            ZoneId.of(clean(timezone));
        } catch (Exception exception) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "时区必须使用有效 IANA 时区");
        }
    }

    private void validateOptionalHttpUrl(String value) {
        String text = clean(value);
        if (text.isBlank()) {
            return;
        }
        try {
            URI uri = URI.create(text);
            if (!("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    || clean(uri.getHost()).isBlank()) {
                throw new IllegalArgumentException();
            }
        } catch (Exception exception) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "官网地址必须是有效 HTTP/HTTPS URL");
        }
    }

    private void validateOptionalAssetUrl(String value) {
        String text = clean(value);
        if (text.isBlank() || text.startsWith("/")) {
            return;
        }
        validateOptionalHttpUrl(text);
    }

    private void requireReason(String reason) {
        if (clean(reason).isBlank()) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "该变更必须填写原因");
        }
    }

    private void requireVersion(Long actual, Long expected) {
        if (actual == null || expected == null || actual.longValue() != expected.longValue()) {
            throw new BusinessException(Code.INSP_VERSION_CONFLICT);
        }
    }

    private void requireForm(Object form) {
        if (form == null) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
        }
    }

    private void validateOperator(Long operatorUserId) {
        if (operatorUserId == null || operatorUserId <= 0L) {
            throw new BusinessException(Code.INSP_ADMIN_FORBIDDEN);
        }
    }

    private void addChange(
            List<InspirationAdminFieldChangeVO> changes,
            String code,
            String name,
            Object before,
            Object after,
            boolean highRisk
    ) {
        if (!changed(before, after)) {
            return;
        }
        changes.add(InspirationAdminFieldChangeVO.builder()
                .fieldCode(code)
                .fieldName(name)
                .beforeValue(value(before))
                .afterValue(value(after))
                .highRisk(highRisk)
                .build());
    }

    private boolean changed(Object before, Object after) {
        if (before instanceof BigDecimal left && after instanceof BigDecimal right) {
            return left.compareTo(right) != 0;
        }
        return !Objects.equals(value(before), value(after));
    }

    private String value(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private List<String> normalizeAliases(List<String> aliases) {
        LinkedHashSet<String> normalized = new LinkedHashSet<>();
        if (aliases != null) {
            for (String alias : aliases) {
                String value = clean(alias);
                if (!value.isBlank()) {
                    normalized.add(value);
                }
            }
        }
        return new ArrayList<>(normalized);
    }

    private void invalidateAfterCommit() {
        Runnable invalidation = hotspotCacheService::invalidateInspirationCatalogCaches;
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            invalidation.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                invalidation.run();
            }
        });
    }

    private void recordFailure(
            Long operatorUserId,
            Long resourceId,
            String action,
            String beforeStatus,
            RuntimeException exception,
            String objectKey
    ) {
        if (operatorUserId == null || operatorUserId <= 0L) {
            return;
        }
        try {
            ObjectNode summary = JsonPayloads.objectNode();
            summary.put("objectKey", clean(objectKey));
            summary.put("errorType", exception.getClass().getSimpleName());
            auditLogService.recordSystemFailureAction(
                    operatorUserId,
                    "inspiration_platform",
                    resourceId == null ? 0L : resourceId,
                    action,
                    clean(beforeStatus),
                    errorCode(exception),
                    summary
            );
        } catch (RuntimeException ignored) {
            // 失败审计不覆盖原始业务异常。
        }
    }

    private String errorCode(RuntimeException exception) {
        if (exception instanceof com.pip.studio.common.exception.BaseException baseException) {
            return String.valueOf(baseException.getCodeInt());
        }
        return String.valueOf(Code.ERROR.getCode());
    }

    private int safeInt(Integer value) {
        return value == null ? 0 : value;
    }

    private String normalizeKey(String value) {
        return clean(value).toLowerCase(Locale.ROOT);
    }

    private String normalizeEnum(String value) {
        return clean(value).toLowerCase(Locale.ROOT);
    }

    private String normalizeLanguage(String value) {
        return clean(value).toLowerCase(Locale.ROOT).replace('_', '-');
    }

    private String nullableText(String value) {
        String text = clean(value);
        return text.isBlank() ? null : text;
    }

    private String nullableUrl(String value) {
        return nullableText(value);
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
