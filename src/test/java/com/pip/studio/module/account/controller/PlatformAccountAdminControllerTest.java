package com.pip.studio.module.account.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.exception.GlobalExceptionHandlerAdvice;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.module.account.model.dto.PlatformAccountAdminDetailDTO;
import com.pip.studio.module.account.model.form.PlatformAccountAdminRecordSaveForm;
import com.pip.studio.module.account.service.PlatformAccountAdminService;
import com.pip.studio.module.publish.model.dto.PublishAccountRecordDTO;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 真实管理路由的查询/保存绑定、无缓存响应与 bigint 无损投影。 */
class PlatformAccountAdminControllerTest {
    private final PlatformAccountAdminService accounts = mock(PlatformAccountAdminService.class);
    private final UserService users = mock(UserService.class);
    private final CurrentUserIdentity actor = new CurrentUserIdentity(9L, "administrator", "admin");
    private final MockHttpSession session = new MockHttpSession();
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new PlatformAccountAdminController(accounts, users))
                .setControllerAdvice(new GlobalExceptionHandlerAdvice()).build();
    }

    @Test
    void recordPageUsesExplicitScopeAndDefaultsAndPreservesLongIds() throws Exception {
        when(users.currentUserIdentity(session)).thenReturn(actor);
        when(accounts.publishRecordPage(actor, 100L, 200L, 1, 20))
                .thenReturn(new PageResponseVO<>(List.of(record()), 30L));
        mvc.perform(get("/account/admin/platformAccount/publishRecordPage").session(session)
                        .param("workspaceId", "100").param("accountId", "200"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.code").value(Code.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data.records[0].workspaceId").value("100"))
                .andExpect(jsonPath("$.data.records[0].publishPackageId").value("9007199254740993"))
                .andExpect(jsonPath("$.data.records[0].deliveryStatus").value("draftSaved"))
                .andExpect(jsonPath("$.data.records[0].externalRefPresent").value(true))
                .andExpect(jsonPath("$.data.records[0].externalRef").doesNotExist())
                .andExpect(jsonPath("$.data.totalCount").value(30));
        verify(accounts).publishRecordPage(actor, 100L, 200L, 1, 20);
    }

    @Test
    void attemptPageRetainsExplicitPaginationAndUnifiedErrors() throws Exception {
        when(users.currentUserIdentity(session)).thenReturn(actor);
        when(accounts.publishAttemptPage(actor, 100L, 200L, 3, 50))
                .thenThrow(new BusinessException(Code.ADMIN_PERMISSION_DENIED));
        mvc.perform(get("/account/admin/platformAccount/publishAttemptPage").session(session)
                        .param("workspaceId", "100").param("accountId", "200").param("page", "3").param("size", "50"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.code").value(Code.ADMIN_PERMISSION_DENIED.getCode()));
        verify(accounts).publishAttemptPage(actor, 100L, 200L, 3, 50);
    }

    @Test
    void missingScopeOrInvalidScalarCannotReadAnyOwner() throws Exception {
        mvc.perform(get("/account/admin/platformAccount/publishRecordPage").param("accountId", "200"))
                .andExpect(jsonPath("$.code").value(Code.PARAM_VERIFY_FAILED.getCode()));
        mvc.perform(get("/account/admin/platformAccount/publishAttemptPage")
                        .param("workspaceId", "100").param("accountId", "bad-id"))
                .andExpect(jsonPath("$.code").value(Code.PARAM_VERIFY_FAILED.getCode()));
        verifyNoInteractions(accounts, users);
    }

    @Test
    void recordSaveDistinguishesOmittedAvatarFromExplicitClearAndReturnsSafeDetails() throws Exception {
        when(users.currentUserIdentity(session)).thenReturn(actor);
        when(accounts.saveRecord(eq(actor), any())).thenReturn(detail());
        String ordinary = """
                {"workspaceId":"100","accountId":"200","expectedVersion":"3","name":"运营名称","authorName":"署名"}
                """;
        mvc.perform(post("/account/admin/platformAccount/saveRecord").session(session)
                        .contentType(MediaType.APPLICATION_JSON).content(ordinary))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.code").value(Code.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data.id").value("200"));
        mvc.perform(post("/account/admin/platformAccount/saveRecord").session(session)
                        .contentType(MediaType.APPLICATION_JSON).content(ordinary.strip().replace("}", ",\"avatarUrl\":\"\"}")))
                .andExpect(jsonPath("$.code").value(Code.SUCCESS.getCode()));
        var captured = ArgumentCaptor.forClass(PlatformAccountAdminRecordSaveForm.class);
        verify(accounts, times(2)).saveRecord(eq(actor), captured.capture());
        assertThat(captured.getAllValues().get(0).avatarUrl()).isNull();
        assertThat(captured.getAllValues().get(1).avatarUrl()).isEmpty();
    }

    private PlatformAccountAdminDetailDTO detail() {
        return new PlatformAccountAdminDetailDTO(200L, 100L, 7L, 7L, "douyin", "抖音", null, "运营名称",
                "external-200", "署名", "userReported", "configured", "active", 3L, null, null, 1, 1,
                null, List.of(), null, true, null, List.of("image", "video"), null, null, null, null);
    }

    private PublishAccountRecordDTO record() {
        return new PublishAccountRecordDTO(100L, 200L, 9_007_199_254_740_993L, null, null, null, null,
                null, null, null, "wechat_mp", "wechat_mp.article.draft", "article", "示例标题", "prepared",
                "succeeded", "createDraft", "draftSaved", null, null, null, null, null, true, null, null, null, null, null, null, null);
    }
}
