package com.pip.studio.module.publish.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.enums.PlatformProtocolIdentityModeEnum;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.publish.model.dto.PublishAdapterCatalogDTO;
import com.pip.studio.module.publish.model.dto.PublishAdapterPlatformDTO;
import com.pip.studio.module.publish.service.adapter.PublishAdapterRegistry;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;

/** 后台只读接入声明门面，不向 account 反向查询目录/规则/凭据。 */
@Service
@RequiredArgsConstructor
public class PublishAdapterAdminQueryService {
    /** 代码索引单次查询最多一百条摘要，不随平台账号规模加载全库。 */
    private static final int MAX_PAGE_SIZE = 100;
    /** 单个平台详情的组合预算；超限明确拒绝，不悄悄丢失声明。 */
    private static final int MAX_COMBINATIONS = 128;
    private final PublishAdapterRegistry registry;
    private final AdminPermissionService permissions;

    /**
     * 按键游标读取代码声明摘要；不加载完整平台集合、规则 Schema 或账号。
     *
     * @param actor 当前认证操作者，必须有显式平台读取权限
     * @param afterKey 上页游标，首屏为空
     * @param limit 1 至 100
     * @return 有限代码声明与下一页游标，非数据库业务列表
     */
    public PublishAdapterCatalogDTO catalog(CurrentUserIdentity actor, String afterKey, int limit) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (limit < 1 || limit > MAX_PAGE_SIZE || (afterKey != null && !validAdapterKey(afterKey))) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var window = registry.descriptorWindow(afterKey, limit + 1);
        var rows = window.stream().limit(limit).map(value -> new PublishAdapterCatalogDTO.EntryDTO(
                value.adapterKey(), value.version(), value.combinations().size())).toList();
        return new PublishAdapterCatalogDTO(rows, window.size() > limit ? rows.getLast().adapterKey() : null);
    }

    /**
     * 读取指定连接器对单个平台的声明；不存在时明确报错，不注册未知适配器。
     *
     * @param actor 当前认证操作者，必须有显式平台读取权限
     * @param adapterKey 明确已部署代码键
     * @param platformKey 明确真实平台，不接受模糊显示名称
     * @return 本实例声明，不证明全实例一致、平台在线、规则通过或账号有权
     */
    public PublishAdapterPlatformDTO platform(CurrentUserIdentity actor, String adapterKey, String platformKey) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (!validAdapterKey(adapterKey) || platformKey == null || !platformKey.matches("[a-z][a-z0-9_]{1,63}")) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var value = registry.descriptor(adapterKey);
        if (value == null) {
            throw new BusinessException(Code.PUBLISH_ADAPTER_NOT_FOUND);
        }
        var combinations = value.combinations().stream()
                .filter(combination -> combination.platformKeys().contains(platformKey)
                        || combination.identityMode() == PlatformProtocolIdentityModeEnum.CONFIGURED)
                .limit(MAX_COMBINATIONS + 1L).toList();
        if (combinations.size() > MAX_COMBINATIONS) {
            throw new BusinessException(Code.PUBLISH_ADAPTER_DECLARATION_TOO_LARGE);
        }
        boolean fixedIdentity = combinations.stream().anyMatch(combination -> combination.platformKeys().contains(platformKey));
        return new PublishAdapterPlatformDTO(value.adapterKey(), value.version(), platformKey, fixedIdentity,
                combinations, value.resultQuerySupported(), value.providerIdempotencySupported(), value.revokeSupported());
    }

    private boolean validAdapterKey(String key) {
        return key != null && key.matches("[a-zA-Z][a-zA-Z0-9_.-]{0,127}");
    }
}
