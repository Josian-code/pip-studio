package com.pip.studio.module.material.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.material.model.dto.StyleLearningResult;
import com.pip.studio.module.material.model.form.BrandStyleLinkLearnForm;
import com.pip.studio.module.material.model.vo.BrandStyleLinkLearnVO;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.service.PlatformAccountService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BrandStyleServiceTest {

    @Mock
    private PlatformAccountService platformAccountService;

    @Mock
    private TemplateService templateService;

    @Mock
    private StyleLibraryService styleLibraryService;

    @Test
    void learnStyleLinkRejectsBlankNameOrSourceUrl() {
        BrandStyleLinkLearnForm form = new BrandStyleLinkLearnForm();
        form.setName(" ");
        form.setSourceUrl("https://example.com/style");

        assertThatThrownBy(() -> service().learnStyleLink(context(), form))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt")
                .isEqualTo(Code.STYLE_CONFIG_INVALID.getCode());
    }

    @Test
    void learnStyleLinkStoresLearningResultForActiveAccount() {
        BrandStyleLinkLearnForm form = new BrandStyleLinkLearnForm();
        form.setName("  参考风格  ");
        form.setSourceUrl("  https://example.com/style  ");
        PlatformAccountShellDTO account = PlatformAccountShellDTO.builder()
                .id(12L)
                .workspaceId(100L)
                .name("公众号")
                .build();
        when(platformAccountService.activeShell(77L)).thenReturn(account);
        when(templateService.learnStyleLink("参考风格", "https://example.com/style"))
                .thenReturn(new StyleLearningResult("link-theme", "ready", "ok", "body{color:#111;}", "<article>骨架</article>"));

        BrandStyleLinkLearnVO result = service().learnStyleLink(context(), form);

        assertThat(result.getOk()).isTrue();
        assertThat(result.getMessage()).isEqualTo("样式学习任务已提交。");
        assertThat(result.getThemeKey()).isEqualTo("link-theme");
        assertThat(result.getStatus()).isEqualTo("ready");
        verify(styleLibraryService).addStyleLink(
                100L,
                77L,
                12L,
                "参考风格",
                "https://example.com/style",
                "link-theme",
                "ready",
                "ok",
                "body{color:#111;}",
                "<article>骨架</article>"
        );
    }

    private BrandStyleService service() {
        return new BrandStyleService(
                platformAccountService,
                templateService,
                styleLibraryService
        );
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder()
                .workspaceId(100L)
                .operatorUserId(77L)
                .requestSource("test")
                .build();
    }
}
