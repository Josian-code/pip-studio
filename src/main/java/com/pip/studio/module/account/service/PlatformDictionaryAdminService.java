package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.entity.TbPlatformDictionarySnapshot;
import com.pip.studio.module.account.mapper.TbPlatformDictionarySnapshotMapper;
import com.pip.studio.module.account.model.dto.PlatformDictionarySnapshotDTO;
import com.pip.studio.module.account.model.form.PlatformDictionarySaveForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.external.publish.client.PlatformDictionaryProviderRegistry;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.Instant;
import java.time.ZoneOffset;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_RESOURCE_EDIT;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;

/** 平台动态字典后台 Owner；只保存可审计快照，不在请求时访问第三方平台。 */
@Service
@RequiredArgsConstructor
public class PlatformDictionaryAdminService {
    private static final int MAX_PAGE_SIZE = 100;
    private final TbPlatformDictionarySnapshotMapper mapper;
    private final SocialPlatformCatalogService catalogService;
    private final AdminPermissionService permissions;
    private final AuditLogService audit;
    private final Validator validator;
    private final PlatformDictionaryProviderRegistry providers;

    /** 分页查询指定平台的动态字典快照。 */
    public PageResponseVO<PlatformDictionarySnapshotDTO> page(CurrentUserIdentity actor, String platformKey,
            String sceneKey, String dictionaryKey, int page, int size) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (platformKey == null || platformKey.isBlank() || page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        catalogService.platform(platformKey);
        if (sceneKey != null && !sceneKey.isBlank()) {
            var scene = catalogService.scene(sceneKey);
            if (!platformKey.equals(scene.platformKey())) {
                throw new BusinessException(Code.SOCIAL_PLATFORM_NOT_FOUND);
            }
        }
        var result = mapper.selectPage(new Page<>(page, size), Wrappers.<TbPlatformDictionarySnapshot>lambdaQuery()
                .eq(TbPlatformDictionarySnapshot::getPlatformKey, platformKey)
                .eq(sceneKey != null && !sceneKey.isBlank(), TbPlatformDictionarySnapshot::getSceneKey, sceneKey)
                .eq(dictionaryKey != null && !dictionaryKey.isBlank(),
                        TbPlatformDictionarySnapshot::getDictionaryKey, dictionaryKey)
                .orderByDesc(TbPlatformDictionarySnapshot::getId));
        return new PageResponseVO<>(result.getRecords().stream().map(this::toDto).toList(), result.getTotal());
    }

    /** 保存一个不可变字典快照；修改通过新增快照完成，旧快照只允许保留历史。 */
    @Transactional(rollbackFor = Exception.class)
    public PlatformDictionarySnapshotDTO save(CurrentUserIdentity actor, PlatformDictionarySaveForm form) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_RESOURCE_EDIT);
        if (form == null || !validator.validate(form).isEmpty() || form.snapshotId() != null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "字典快照只允许追加");
        }
        catalogService.platform(form.platformKey());
        if (form.sceneKey() != null && !form.sceneKey().isBlank()) {
            var scene = catalogService.scene(form.sceneKey());
            if (!form.platformKey().equals(scene.platformKey())) {
                throw new BusinessException(Code.SOCIAL_PLATFORM_NOT_FOUND);
            }
        }
        var values = JsonPayloads.parseJson(form.valuesJson());
        if (values == null || !(values.isArray() || values.isObject())) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "字典值必须是 JSON 数组或对象");
        }
        String source = form.source().strip();
        if (!isManualSnapshotSource(source) && providers.find(source) == null) {
            throw new BusinessException(Code.PLATFORM_DICTIONARY_PROVIDER_UNAVAILABLE,
                    "字典来源未绑定已部署 Provider；如需人工维护请使用 manualSnapshot");
        }
        TbPlatformDictionarySnapshot row = new TbPlatformDictionarySnapshot();
        row.setPlatformKey(form.platformKey().strip());
        row.setSceneKey(clean(form.sceneKey()));
        row.setDictionaryKey(form.dictionaryKey().strip());
        row.setExternalVersion(form.externalVersion().strip());
        row.setSource(source);
        row.setValuesJson(values.toString());
        row.setStatus(form.status().strip());
        row.setFetchedAt(LocalDateTime.now(ZoneOffset.UTC));
        row.setExpiresAt(parseExpiry(form.expiresAt()));
        row.setCreateUserId(actor.userId());
        row.setUpdateUserId(actor.userId());
        if (mapper.insert(row) != 1) throw new BusinessException(Code.DB_EXCEPTION);
        audit.recordSystemAction(actor.userId(), "platform_dictionary", row.getId(),
                "socialPlatform.dictionary.append", "missing", row.getStatus(), "succeeded",
                String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                        .put("platformKey", row.getPlatformKey()).put("dictionaryKey", row.getDictionaryKey())
                        .put("externalVersion", row.getExternalVersion()).put("reason", form.reason()));
        return toDto(row);
    }

    private boolean isManualSnapshotSource(String source) {
        return "manualSnapshot".equals(source);
    }

    private PlatformDictionarySnapshotDTO toDto(TbPlatformDictionarySnapshot row) {
        return new PlatformDictionarySnapshotDTO(row.getId(), row.getPlatformKey(), row.getSceneKey(),
                row.getDictionaryKey(), row.getExternalVersion(), row.getSource(), row.getValuesJson(),
                row.getStatus(), row.getFetchedAt(), row.getExpiresAt(), row.getVersion());
    }

    private String clean(String value) {
        if (value == null) return null;
        String result = value.strip();
        return result.isEmpty() ? null : result;
    }

    private LocalDateTime parseExpiry(String value) {
        String normalized = clean(value);
        if (normalized == null) return null;
        LocalDateTime expiry;
        try {
            expiry = Instant.parse(normalized).atZone(ZoneOffset.UTC).toLocalDateTime();
        } catch (RuntimeException ignored) {
            try {
                expiry = LocalDateTime.parse(normalized);
            } catch (RuntimeException exception) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED,
                        "字典失效时间必须是 UTC ISO-8601 或 UTC 本地时间");
            }
        }
        if (!expiry.isAfter(LocalDateTime.now(ZoneOffset.UTC))) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "字典失效时间必须晚于当前时间");
        }
        return expiry;
    }
}
