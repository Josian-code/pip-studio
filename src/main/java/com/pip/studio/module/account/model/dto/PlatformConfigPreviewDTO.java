package com.pip.studio.module.account.model.dto;

import java.util.List;

/**
 * 导入预览快照，只读，无校验状态或上线副作用。
 *
 * @param packageJson 规范化配置包，完整回显待导入的明确条件
 * @param packageHash 规范清单摘要
 * @param previewHash 绑定目标目录 CAS/开关/指针及依赖快照的摘要，不是发布确认 token
 * @param existingPlatform 原平台快照，新建时为空；导入不覆盖已有元数据与开关
 * @param scenes 有界场景预览，按 sceneKey 排序
 * @param importAllowed 平台身份和旧场景身份全部匹配才允许
 * @param requiresDependencyAcceptance 存在能力缺口时必须明确接受为休眠草稿
 */
public record PlatformConfigPreviewDTO(String packageJson, String packageHash, String previewHash,
        SocialPlatformRefDTO existingPlatform, List<SceneDTO> scenes, boolean importAllowed,
        boolean requiresDependencyAcceptance) {
    /**
     * @param sceneKey 稳定场景键
     * @param existingScene 原场景快照，新建时为空
     * @param identityMatches 原场景固定身份是否一致
     * @param importedRuleHash 待追加规则规范摘要
     * @param dependency 当前部署依赖检查，不含账号/验证事实
     */
    public record SceneDTO(String sceneKey, PlatformSceneRefDTO existingScene, boolean identityMatches,
            String importedRuleHash, PlatformConfigDependencyDTO dependency) {}
}
