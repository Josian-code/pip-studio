package com.pip.studio.module.publish.service.adapter;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

/** 当前实例的投影实现注册表；只查代码声明，不缓存规则、账号或租户事实。 */
@Service
public final class PublishPackageProjectorRegistry {
    private final List<PublishPackageProjector> projectors;

    public PublishPackageProjectorRegistry(List<PublishPackageProjector> projectors) {
        this.projectors = List.copyOf(projectors);
    }

    /** 仅唯一匹配才可准备；未知或歧义组合必须保持不可用。 */
    public boolean available(String adapterKey, PlatformSceneRefDTO scene) {
        return matches(adapterKey, scene).size() == 1;
    }

    /** 获取唯一的已部署平台投影，绝不按平台名称回退到微信。 */
    public PublishPackageProjector require(String adapterKey, PlatformSceneRefDTO scene) {
        var matches = matches(adapterKey, scene);
        if (matches.size() != 1) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "当前场景尚未接入唯一的冻结作品投影");
        }
        return matches.getFirst();
    }

    private List<PublishPackageProjector> matches(String adapterKey, PlatformSceneRefDTO scene) {
        if (adapterKey == null || scene == null) return List.of();
        return projectors.stream().filter(projector -> Objects.equals(projector.adapterKey(), adapterKey)
                && projector.supports(scene)).toList();
    }
}
