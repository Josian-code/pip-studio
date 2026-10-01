package com.pip.studio.module.account.model.dto;

import java.util.List;

/**
 * 原子导入完成时的不可变回执；重试不根据后来被修改的草稿重新生成结果。
 *
 * @param importId 原导入回执 ID
 * @param requestId 原管理员范围内幂等键
 * @param packageHash 已导入规范包摘要
 * @param platformKey 真实平台键
 * @param createdPlatform 是否在本事务中新建默认停用的平台
 * @param rules 创建的草稿引用与未核实公开资料，不代表当前仍是 draft
 */
public record PlatformConfigImportResultDTO(Long importId, String requestId, String packageHash,
        String platformKey, boolean createdPlatform, List<DraftDTO> rules) {
    /**
     * @param sceneKey 场景键
     * @param createdScene 是否本次新建停用场景
     * @param ruleBundleId 原新建规则 ID
     * @param versionNo 原分配的业务版本号
     * @param ruleHash 导入时规则摘要
     * @param references 待核实引用；不自动登记为证据
     */
    public record DraftDTO(String sceneKey, boolean createdScene, Long ruleBundleId, int versionNo,
            String ruleHash, List<PlatformConfigManifestDTO.ReferenceDTO> references) {}
}
