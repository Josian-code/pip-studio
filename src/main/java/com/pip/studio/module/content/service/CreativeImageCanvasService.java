package com.pip.studio.module.content.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.SocialPlatformStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO;
import com.pip.studio.module.account.service.PlatformAccountIdentityService;
import com.pip.studio.module.account.service.PlatformRuleSelectionService;
import com.pip.studio.module.account.service.SocialPlatformCatalogService;
import com.pip.studio.module.ai.service.CreationModelSelectionService;
import com.pip.studio.module.content.model.dto.CreativeImageCanvasDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

/** 面向创作输入的只读画布资格；不把发布场景规则复制成模型策略。 */
@Service
@RequiredArgsConstructor
public class CreativeImageCanvasService {
    /** 与平台场景目录的稳定键长度上限一致。 */
    private static final int MAX_SCENE_KEY_LENGTH = 128;

    private final CreationModelSelectionService modelSelection;
    private final PlatformAccountIdentityService identities;
    private final SocialPlatformCatalogService catalog;
    private final PlatformRuleSelectionService rules;

    /**
     * 读取当前托管执行器的可用画布，并在指定账号场景时只保留可直接交付的规格。
     *
     * @param context 明确空间和操作者
     * @param accountId 社交创作的真实账号；通用创作为空
     * @param sceneKey 可选发布场景；仅使用账号画像创作时为空
     * @return 可报价画布，实际生成与投递仍分别复核
     */
    public List<CreativeImageCanvasDTO> options(WorkspaceRequestContext context, Long accountId, String sceneKey) {
        if (sceneKey != null && accountId == null || accountId != null && accountId <= 0
                || sceneKey != null && (sceneKey.isBlank() || sceneKey.length() > MAX_SCENE_KEY_LENGTH)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        if (accountId == null) {
            return modelSizes(context);
        }
        var identity = identities.snapshot(context, accountId);
        if (sceneKey == null) return modelSizes(context);
        var platform = catalog.platform(identity.platformKey());
        var scene = catalog.scene(sceneKey);
        if (!SocialPlatformStatusEnum.ACTIVE.getValue().equals(platform.status())
                || !Objects.equals(scene.platformKey(), identity.platformKey())
                || !CreationContentTypeEnum.IMAGE.getValue().equals(scene.contentType())
                || scene.presentationSubtype() != null && !"imageGallery".equals(scene.presentationSubtype())
                || scene.emergencyDisabled()) {
            throw new BusinessException(Code.CREATIVE_SCENE_REQUIRED);
        }
        var selected = rules.requireForTarget(scene, context, accountId);
        if (scene.disabled() && !selected.canary()) {
            throw new BusinessException(Code.CREATIVE_SCENE_REQUIRED);
        }
        var imageRule = selected.rule().spec().mediaRules().stream()
                .filter(rule -> "images".equals(rule.role())).findFirst().orElse(null);
        if (imageRule == null || !imageRule.mimeTypes().contains("image/png")) {
            return List.of();
        }
        return modelSizes(context).stream().filter(size -> accepts(imageRule, size)).toList();
    }

    private List<CreativeImageCanvasDTO> modelSizes(WorkspaceRequestContext context) {
        return modelSelection.availableManagedImageSizes(context).stream()
                .map(size -> size.split("x"))
                .map(parts -> new CreativeImageCanvasDTO(Integer.parseInt(parts[0]), Integer.parseInt(parts[1])))
                .toList();
    }

    private boolean accepts(PlatformRuleSpecDTO.MediaRuleDTO rule, CreativeImageCanvasDTO size) {
        return (rule.minWidthPx() == null || size.widthPx() >= rule.minWidthPx())
                && (rule.maxWidthPx() == null || size.widthPx() <= rule.maxWidthPx())
                && (rule.minHeightPx() == null || size.heightPx() >= rule.minHeightPx())
                && (rule.maxHeightPx() == null || size.heightPx() <= rule.maxHeightPx());
    }
}
