package com.pip.studio.module.material.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.material.model.dto.StyleLearningResult;
import com.pip.studio.module.material.model.form.BrandStyleLinkLearnForm;
import com.pip.studio.module.material.model.vo.BrandStyleLinkLearnVO;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.service.PlatformAccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.pip.studio.common.util.TextValues.nullToEmpty;

/**
 * 品牌风格服务，负责品牌风格学习用例。
 */
@Service
@RequiredArgsConstructor
public class BrandStyleService {

    private static final String LEARN_SUBMITTED_MESSAGE = "样式学习任务已提交。";

    private final PlatformAccountService platformAccountService;
    private final TemplateService templateService;
    private final StyleLibraryService styleLibraryService;

    /**
     * 从链接学习品牌风格。
     *
     * @param context Workspace-first 请求上下文
     * @param form    链接风格学习请求
     * @return 链接风格学习响应
     */
    @Transactional(rollbackFor = Exception.class)
    public BrandStyleLinkLearnVO learnStyleLink(WorkspaceRequestContext context, BrandStyleLinkLearnForm form) {
        requireContext(context);
        BrandStyleLinkLearnForm safeForm = form == null ? new BrandStyleLinkLearnForm() : form;
        String name = nullToEmpty(safeForm.getName()).strip();
        String sourceUrl = nullToEmpty(safeForm.getSourceUrl()).strip();
        if (name.isBlank() || sourceUrl.isBlank()) {
            throw new BusinessException(Code.STYLE_CONFIG_INVALID);
        }
        Long userId = context.getOperatorUserId();
        PlatformAccountShellDTO account = platformAccountService.activeShell(userId);
        StyleLearningResult learningResult = templateService.learnStyleLink(name, sourceUrl);
        styleLibraryService.addStyleLink(
                context.getWorkspaceId(),
                userId,
                account == null ? null : account.getId(),
                name,
                sourceUrl,
                learningResult.themeKey(),
                learningResult.status(),
                learningResult.notes(),
                learningResult.themeCss(),
                learningResult.snapshotHtml()
        );
        return BrandStyleLinkLearnVO.builder()
                .ok(true)
                .message(LEARN_SUBMITTED_MESSAGE)
                .themeKey(learningResult.themeKey())
                .status(learningResult.status())
                .build();
    }

    private void requireContext(WorkspaceRequestContext context) {
        if (context == null || context.getOperatorUserId() == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        if (context.getWorkspaceId() == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
    }
}
