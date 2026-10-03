package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import cn.hutool.crypto.digest.DigestUtil;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.entity.TbPlatformApplication;
import com.pip.studio.module.account.mapper.TbPlatformApplicationMapper;
import com.pip.studio.module.account.model.dto.PlatformApplicationHealthInputDTO;
import com.pip.studio.module.account.model.dto.PlatformApplicationRuntimeDTO;
import com.pip.studio.module.account.model.dto.PlatformProtocolBindingSnapshotDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** 平台应用运行时 Owner；只读取 active 应用并返回脱敏配置摘要，不参与后台权限或凭据写入。 */
@Service
@RequiredArgsConstructor
public class PlatformApplicationRuntimeService {
    private static final int MAX_PAGE_SIZE = 100;
    private static final String ACTIVE = "active";
    private static final String KEY_PATTERN = "[a-zA-Z][a-zA-Z0-9_.-]{0,127}";
    private static final ObjectMapper HASH_MAPPER = new ObjectMapper()
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);

    private final TbPlatformApplicationMapper applications;

    /**
     * 读取规则指定的 active 平台应用；停用、删除或平台不匹配都不能作为运行时目标。
     *
     * @param platformKey 真实平台稳定键
     * @param applicationKey 后台配置的应用稳定键
     * @return 不含秘密的应用身份摘要
     */
    public PlatformApplicationRuntimeDTO resolveActive(String platformKey, String applicationKey) {
        requireKey(platformKey);
        requireKey(applicationKey);
        var row = applications.selectOne(Wrappers.<TbPlatformApplication>lambdaQuery()
                .eq(TbPlatformApplication::getPlatformKey, platformKey)
                .eq(TbPlatformApplication::getApplicationKey, applicationKey)
                .eq(TbPlatformApplication::getStatus, ACTIVE)
                .eq(TbPlatformApplication::getDeleted, 0));
        if (row == null) throw invalid();
        return runtime(row);
    }

    /**
     * 复核已冻结快照对应的应用配置；任何版本或状态变化都阻断新的外部调用。
     *
     * @param snapshot 已冻结的协议绑定
     */
    public void requireUnchanged(PlatformProtocolBindingSnapshotDTO snapshot) {
        if (snapshot == null || snapshot.applicationKey() == null) return;
        var current = resolveActive(snapshot.platformKey(), snapshot.applicationKey());
        if (!Objects.equals(current.applicationHash(), snapshot.applicationHash())) {
            throw new BusinessException(Code.PLATFORM_PROTOCOL_BINDING_CHANGED);
        }
    }

    /**
     * 分页读取后台诊断所需的应用摘要；只返回平台应用事实，不读取 Workspace 账号。
     *
     * @param platformKey 可选平台稳定键
     * @param query 可选应用键或名称
     * @param page 数据库页码
     * @param pageSize 数据库页大小
     * @return 不含密钥正文的应用摘要页
     */
    public PageResponseVO<PlatformApplicationHealthInputDTO> healthPage(String platformKey, String query,
            int page, int pageSize) {
        if (page < 1 || pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        String keyword = query == null ? "" : query.strip();
        var result = applications.selectPage(new Page<>(page, pageSize),
                Wrappers.<TbPlatformApplication>lambdaQuery()
                        .eq(platformKey != null && !platformKey.isBlank(),
                                TbPlatformApplication::getPlatformKey, platformKey)
                        .and(!keyword.isEmpty(), wrapper -> wrapper
                                .like(TbPlatformApplication::getApplicationKey, keyword)
                                .or().like(TbPlatformApplication::getApplicationName, keyword))
                        .orderByAsc(TbPlatformApplication::getPlatformKey)
                        .orderByAsc(TbPlatformApplication::getApplicationKey));
        return new PageResponseVO<>(result.getRecords().stream().map(this::healthInput).toList(),
                result.getTotal());
    }

    /**
     * 按主键读取后台诊断所需的应用摘要；只返回平台应用事实，不读取 Workspace 账号。
     *
     * @param applicationId 平台接入应用主键
     * @return 不含密钥正文的应用摘要
     */
    public PlatformApplicationHealthInputDTO healthInput(Long applicationId) {
        if (applicationId == null || applicationId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var row = applications.selectOne(Wrappers.<TbPlatformApplication>lambdaQuery()
                .eq(TbPlatformApplication::getId, applicationId)
                .eq(TbPlatformApplication::getDeleted, 0));
        if (row == null) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        return healthInput(row);
    }

    private PlatformApplicationRuntimeDTO runtime(TbPlatformApplication row) {
        return new PlatformApplicationRuntimeDTO(row.getPlatformKey(), row.getApplicationKey(), row.getAuthType(), hash(row));
    }

    private PlatformApplicationHealthInputDTO healthInput(TbPlatformApplication row) {
        return new PlatformApplicationHealthInputDTO(row.getId(), row.getPlatformKey(), row.getApplicationKey(),
                row.getApplicationName(), row.getCredentialRef(), row.getAuthType(), row.getStatus(), row.getVersion());
    }

    private String hash(TbPlatformApplication row) {
        try {
            Map<String, Object> identity = new LinkedHashMap<>();
            identity.put("id", row.getId());
            identity.put("platformKey", row.getPlatformKey());
            identity.put("applicationKey", row.getApplicationKey());
            identity.put("applicationName", row.getApplicationName());
            identity.put("credentialRef", row.getCredentialRef());
            identity.put("authType", row.getAuthType());
            identity.put("scopesJson", row.getScopesJson());
            identity.put("callbackPolicy", row.getCallbackPolicy());
            identity.put("tokenRefreshPolicy", row.getTokenRefreshPolicy());
            identity.put("revokePolicy", row.getRevokePolicy());
            identity.put("externalIdentityMappingJson", row.getExternalIdentityMappingJson());
            identity.put("appVersion", row.getAppVersion());
            identity.put("status", row.getStatus());
            identity.put("version", row.getVersion());
            return DigestUtil.sha256Hex(HASH_MAPPER.writeValueAsString(identity));
        } catch (JsonProcessingException exception) {
            throw invalid();
        }
    }

    private void requireKey(String value) {
        if (value == null || !value.matches(KEY_PATTERN)) throw invalid();
    }

    private BusinessException invalid() {
        return new BusinessException(Code.PLATFORM_PROTOCOL_BINDING_INVALID);
    }
}
