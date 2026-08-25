package com.pip.studio.module.inspiration.service.admin;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminPlatformCreateForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminPlatformUpdateForm;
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
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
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
    private static final Set<String> ACCESS_REGIONS = Set.of("domestic", "foreign");
    private final TbInspirationPlatformMapper platformMapper;
    private final TbHotspotItemMapper hotspotItemMapper;
    private final InspirationAdminCatalogQueryService queryService;
    private final HotspotCacheService hotspotCacheService;
    private final AuditLogService auditLogService;

    /**
     * 新增一个平台主数据。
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
                    form.getAccessRegion(),
                    form.getNsfw(),
                    form.getHomeUrl(),
                    form.getLogoSourceUrl(),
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
            platform.setAccessRegion(normalizeAccessRegion(form.getAccessRegion()));
            platform.setNsfw(Boolean.TRUE.equals(form.getNsfw()));
            platform.setHomeUrl(nullableUrl(form.getHomeUrl()));
            platform.setLogoSourceUrl(nullableText(form.getLogoSourceUrl()));
            platform.setLogoStorageKey(nullableText(form.getLogoStorageKey()));
            platform.setAliasJson(JsonPayloads.toTextArrayJson(normalizeAliases(form.getAliases())));
            platform.setCatalogVisible(Boolean.TRUE.equals(form.getCatalogVisible()));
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
                    "created",
                    "succeeded",
                    "200",
                    createAuditSummary(null, platform)
            );
            invalidateAfterCommit();
            return queryService.getPlatform(platformKey);
        } catch (RuntimeException exception) {
            recordFailure(operatorUserId, 0L, "inspiration.platform.create", "missing", exception, platformKey);
            throw exception;
        }
    }

    /**
     * 按完整表单直接更新平台主数据。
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
            beforeStatus = "platform_metadata";
            requireVersion(current.getVersion(), form.getVersion());
            hydrateProtectedUpdateFields(current, form);
            validatePlatformFields(
                    current.getPlatformKey(),
                    form.getPlatformName(),
                    form.getPlatformType(),
                    form.getAccessRegion(),
                    form.getNsfw(),
                    form.getHomeUrl(),
                    form.getLogoSourceUrl(),
                    form.getHeatWeight()
            );
            int updated = platformMapper.update(null, Wrappers.<TbInspirationPlatform>lambdaUpdate()
                    .eq(TbInspirationPlatform::getId, current.getId())
                    .eq(TbInspirationPlatform::getVersion, form.getVersion())
                    .set(TbInspirationPlatform::getPlatformName, clean(form.getPlatformName()))
                    .set(TbInspirationPlatform::getPlatformType, normalizeEnum(form.getPlatformType()))
                    .set(TbInspirationPlatform::getAccessRegion, normalizeAccessRegion(form.getAccessRegion()))
                    .set(TbInspirationPlatform::getNsfw, Boolean.TRUE.equals(form.getNsfw()))
                    .set(TbInspirationPlatform::getHomeUrl, nullableUrl(form.getHomeUrl()))
                    .set(TbInspirationPlatform::getLogoSourceUrl, nullableText(form.getLogoSourceUrl()))
                    .set(TbInspirationPlatform::getLogoStorageKey, nullableText(form.getLogoStorageKey()))
                    .set(TbInspirationPlatform::getAliasJson, JsonPayloads.toTextArrayJson(normalizeAliases(form.getAliases())))
                    .set(TbInspirationPlatform::getCatalogVisible, form.getCatalogVisible())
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
                    "platform_metadata",
                    "succeeded",
                    "200",
                    createAuditSummary(current, after)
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

    private ObjectNode createAuditSummary(
            TbInspirationPlatform before,
            TbInspirationPlatform after
    ) {
        ObjectNode summary = JsonPayloads.objectNode();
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
        node.put("accessRegion", clean(platform.getAccessRegion()));
        node.put("nsfw", Boolean.TRUE.equals(platform.getNsfw()));
        node.put("catalogVisible", Boolean.TRUE.equals(platform.getCatalogVisible()));
        node.put("heatWeight", platform.getHeatWeight());
        node.put("sortWeight", platform.getSortWeight());
        node.put("version", platform.getVersion());
        return node;
    }

    private void validatePlatformFields(
            String platformKey,
            String platformName,
            String platformType,
            String accessRegion,
            Boolean nsfw,
            String homeUrl,
            String logoSourceUrl,
            BigDecimal heatWeight
    ) {
        if (platformKey.isBlank()
                || clean(platformName).isBlank()
                || !PLATFORM_TYPES.contains(normalizeEnum(platformType))
                || !ACCESS_REGIONS.contains(normalizeAccessRegion(accessRegion))
                || nsfw == null
                || heatWeight == null
                || heatWeight.compareTo(new BigDecimal("0.1000")) < 0
                || heatWeight.compareTo(new BigDecimal("1.0000")) > 0) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
        }
        validateOptionalHttpUrl(homeUrl);
        validateOptionalAssetUrl(logoSourceUrl);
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

    private String normalizeKey(String value) {
        return clean(value).toLowerCase(Locale.ROOT);
    }

    private String normalizeEnum(String value) {
        return clean(value).toLowerCase(Locale.ROOT);
    }

    private String normalizeAccessRegion(String value) {
        return clean(value).toLowerCase(Locale.ROOT);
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
