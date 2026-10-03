package com.pip.studio.module.account.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.module.account.model.dto.PlatformConfigDependencyDTO;
import com.pip.studio.module.account.model.dto.PlatformConfigManifestDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;

/** account 定义依赖查询端口；实现只读代码注册表，不反向调用目录或规则服务。 */
public interface PlatformConfigDependencyQueryService {
    /**
     * 兼容旧的无规则版本查询调用；没有明确规则版本时按默认资源依赖检查。
     */
    default PlatformConfigDependencyDTO inspect(PlatformSceneRefDTO scene, PlatformRuleSpecDTO rule) {
        return inspect(scene, null, rule);
    }

    /**
     * 检查真实平台身份及场景规则的静态依赖，不查租户秘密，不产生远程副作用。
     *
     * @param scene 已结构校验的场景身份
     * @param rule 已编译的受限规则
     * @return 身份认可与能力缺口；不是生产可发送结论
     */
    PlatformConfigDependencyDTO inspect(PlatformSceneRefDTO scene, Long ruleBundleId,
            PlatformRuleSpecDTO rule);

    /**
     * 检查配置包携带的资源快照。资源存在时必须以包内快照为准，不能误用目标库旧资源；
     * 未携带对应资源时保留旧包的目标库兼容行为。
     */
    default PlatformConfigDependencyDTO inspect(PlatformSceneRefDTO scene, Long ruleBundleId,
            PlatformRuleSpecDTO rule, PlatformConfigManifestDTO.ResourcesDTO resources) {
        return inspect(scene, ruleBundleId, rule);
    }

    /**
     * 对合成媒体元数据复用发布规则门禁；不验证真实对象、上传媒体或读取租户凭据。
     *
     * @param rule 已编译的规则
     * @param manifest 角色和受限媒体元数据，不含对象引用
     * @return 元数据是否符合规则；不代表真实媒体可交付
     */
    boolean acceptsSyntheticMedia(PlatformRuleSpecDTO rule, JsonNode manifest);

    /**
     * 调用当前实例已部署的纯本地投影与规则门禁，检查最小合成冻结作品。
     *
     * @param scene 已结构校验的场景身份
     * @param rule 已编译的规则
     * @return 是否能完成无副作用的合成投影；不创建发布包、不读取租户素材
     */
    boolean supportsSyntheticProjection(PlatformSceneRefDTO scene, PlatformRuleSpecDTO rule);
}
