package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformConfigPreviewDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 导入前完整条件，Long ID 与 CAS 沿用管理接口十进制字符串。 */
public record PlatformConfigPreviewVO(
        @Schema(description = "待导入规范 JSON，只有全局配置和未核实引用") String packageJson,
        @Schema(description = "规范包摘要") String packageHash,
        @Schema(description = "绑定平台/场景原值、CAS 和本实例依赖的预览摘要") String previewHash,
        @Schema(description = "已存在平台；空表示导入必须仍是新建，已有值不会覆盖") SocialPlatformVO existingPlatform,
        @Schema(description = "按稳定场景键排序的有界预览") List<SceneVO> scenes,
        @Schema(description = "身份全部通过才可导入，仍不表示可激活") boolean importAllowed,
        @Schema(description = "有缺口时须明确接受为休眠草稿") boolean requiresDependencyAcceptance
) {
    /** 场景变化范围；已存在名称、开关及指针都保持原值。 */
    public record SceneVO(
            @Schema(description = "稳定场景键") String sceneKey,
            @Schema(description = "现有场景，空表示新建") PlatformSceneVO existingScene,
            @Schema(description = "包内身份与已有场景是否一致") boolean identityMatches,
            @Schema(description = "将追加的规则摘要") String importedRuleHash,
            @Schema(description = "连接器是否明确支持真实平台身份") boolean platformIdentitySupported,
            @Schema(description = "当前 API 实例已部署的适配器版本，未知为空") Integer adapterVersion,
            @Schema(description = "部署能力缺口，接受缺口不会安装实现或激活规则") List<IssueVO> missingCapabilities
    ) {}

    /** 稳定原因及中文说明，不将展示文案当作逻辑判断。 */
    public record IssueVO(
            @Schema(description = "稳定缺口码") String code,
            @Schema(description = "无秘密说明") String message
    ) {}

    /** 只转换已检查快照，不访问账号或凭据。 */
    public static PlatformConfigPreviewVO from(PlatformConfigPreviewDTO value) {
        return new PlatformConfigPreviewVO(value.packageJson(), value.packageHash(), value.previewHash(),
                value.existingPlatform() == null ? null : SocialPlatformVO.from(value.existingPlatform()),
                value.scenes().stream().map(scene -> new SceneVO(scene.sceneKey(),
                        scene.existingScene() == null ? null : PlatformSceneVO.from(scene.existingScene()),
                        scene.identityMatches(), scene.importedRuleHash(), scene.dependency().platformIdentitySupported(),
                        scene.dependency().adapterVersion(), scene.dependency().missingCapabilities().stream()
                                .map(issue -> new IssueVO(issue.getValue(), issue.getDesc())).toList())).toList(),
                value.importAllowed(), value.requiresDependencyAcceptance());
    }
}
