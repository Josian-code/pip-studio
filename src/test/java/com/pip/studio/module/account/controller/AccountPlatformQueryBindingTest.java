package com.pip.studio.module.account.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.SocialPlatformStatusEnum;
import com.pip.studio.common.exception.GlobalExceptionHandlerAdvice;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.config.converter.SocialPlatformStatusConverter;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.account.service.PlatformAccountAvatarService;
import com.pip.studio.module.account.service.AccountConnectionParametersService;
import com.pip.studio.module.account.model.dto.PlatformAccountSetupDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.format.support.DefaultFormattingConversionService;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;

/** 覆盖添加平台真实 GET 请求的枚举绑定，避免只测 Service 漏掉查询协议错误。 */
@ExtendWith(MockitoExtension.class)
class AccountPlatformQueryBindingTest {
    @Mock private WorkspaceContextService workspaces;
    @Mock private PlatformAccountService accounts;
    @Mock private AccountConnectionParametersService connectionParameters;
    @Mock private PlatformAccountAvatarService avatars;
    @InjectMocks private AccountController controller;
    private MockMvc mvc;
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder()
            .workspaceId(7L).operatorUserId(9L).requestSource("web").build();

    @BeforeEach
    void setUp() {
        var conversions = new DefaultFormattingConversionService();
        conversions.addConverter(new SocialPlatformStatusConverter());
        mvc = MockMvcBuilders.standaloneSetup(controller)
                .setConversionService(conversions)
                .setControllerAdvice(new GlobalExceptionHandlerAdvice())
                .build();
    }

    @ParameterizedTest
    @EnumSource(SocialPlatformStatusEnum.class)
    void acceptsProtocolStatusValuesBeforeReadingTheDirectory(SocialPlatformStatusEnum directoryStatus)
            throws Exception {
        when(workspaces.resolveCurrent(7L, "web")).thenReturn(context);
        when(accounts.platformPageForContext(eq(context), any(), any(), anyBoolean(), any(), any(), any()))
                .thenReturn(new PageResponseVO<>(List.of(), 0L));

        mvc.perform(get("/account/platform/page").param("workspaceId", "7")
                        .param("onlyMine", "false").param("status", directoryStatus.getValue())
                        .param("page", "1").param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Code.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data.totalCount").value(0));

        verify(accounts).platformPageForContext(context, null, null, false, directoryStatus, 1, 20);
    }

    @Test
    void setupUsesCurrentWorkspaceAndDoesNotCacheUserFormMetadata() throws Exception {
        when(workspaces.resolveCurrent(7L, "web")).thenReturn(context);
        when(connectionParameters.setup(context, "wechat_mp")).thenReturn(new PlatformAccountSetupDTO(
                "wechat_mp", 9007199254740993L, List.of(), List.of("article", "image"), null));
        mvc.perform(get("/account/platform/setup").param("workspaceId", "7").param("platformKey", "wechat_mp"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.code").value(Code.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data.platformKey").value("wechat_mp"))
                .andExpect(jsonPath("$.data.platformVersion").value("9007199254740993"))
                .andExpect(jsonPath("$.data.platformDeclaredContentTypes[1]").value("image"));
        verify(connectionParameters).setup(context, "wechat_mp");
        verifyNoInteractions(accounts);
    }

    @Test
    void avatarUploadBindsFileAndResolvesWorkspaceBeforeService() throws Exception {
        var file = new MockMultipartFile("file", "avatar.png", "image/png", new byte[]{1, 2});
        when(workspaces.resolveCurrent(7L, "web")).thenReturn(context);
        when(avatars.upload(context, 12L, file)).thenReturn("https://images.example/avatar.png");
        mvc.perform(multipart("/account/record/avatar/upload").file(file)
                        .param("workspaceId", "7").param("accountId", "12"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data").value("https://images.example/avatar.png"));
        verify(avatars).upload(context, 12L, file);
        verifyNoInteractions(accounts, connectionParameters);
    }

    @Test
    void optionalStatusRetainsTheExistingWorkspaceDirectoryDefault() throws Exception {
        when(workspaces.resolveCurrent(7L, "web")).thenReturn(context);
        when(accounts.platformPageForContext(eq(context), any(), any(), anyBoolean(), any(), any(), any()))
                .thenReturn(new PageResponseVO<>(List.of(), 0L));

        mvc.perform(get("/account/platform/page").param("workspaceId", "7"))
                .andExpect(jsonPath("$.code").value(Code.SUCCESS.getCode()));
        verify(accounts).platformPageForContext(context, null, null, true, null, null, null);
    }

    @Test
    void rejectsUnknownStatusWithoutReadingWorkspaceOrDirectory() throws Exception {
        mvc.perform(get("/account/platform/page").param("workspaceId", "7").param("status", "unknown"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Code.PARAM_VERIFY_FAILED.getCode()));
        verifyNoInteractions(workspaces, accounts);
    }
}
