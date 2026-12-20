package com.pip.studio.module.execution.controller;

import com.pip.studio.module.execution.model.vo.JobTaskListVO;
import com.pip.studio.module.execution.model.vo.TaskOverviewVO;
import com.pip.studio.module.execution.model.vo.WorkspaceTaskPageVO;
import com.pip.studio.module.execution.service.JobCenterService;
import com.pip.studio.module.execution.service.TaskFeedService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 真实 MVC 参数绑定和响应格式，包括旧无参入口。 */
class JobTaskControllerTest {
    private final UserService users = mock(UserService.class);
    private final JobCenterService jobs = mock(JobCenterService.class);
    private final TaskFeedService feed = mock(TaskFeedService.class);
    private final TaskOverviewVO.Counts counts = new TaskOverviewVO.Counts(10, 1, 9, 0, 0);
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        when(users.currentUserIdentity(any())).thenReturn(new CurrentUserIdentity(51L,"试用成员","user"));
        mvc = MockMvcBuilders.standaloneSetup(new JobTaskController(users, jobs, feed)).build();
    }

    @Test
    void listUsesExplicitSpaceOnlyForNewContract() throws Exception {
        when(jobs.tasks(51L,"user")).thenReturn(JobTaskListVO.builder().tasks(List.of()).build());
        when(feed.page(42L,51L,"active","image","夏日",9007199254740993L,8))
                .thenReturn(new WorkspaceTaskPageVO("42",List.of(),counts,"9007199254740992"));
        mvc.perform(get("/execution/job/list"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.tasks").isArray())
            .andExpect(jsonPath("$.data.counts").doesNotExist());
        mvc.perform(get("/execution/job/list").param("workspaceId","42").param("userId","52")
                .param("category","image").param("bucket","active").param("keyword","夏日")
                .param("limit","8").param("cursor","9007199254740993"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
            .andExpect(jsonPath("$.data.workspaceId").value("42"))
            .andExpect(jsonPath("$.data.nextCursor").value("9007199254740992"))
            .andExpect(jsonPath("$.data.counts.active").isNumber());
        verify(jobs).tasks(51L,"user");
        verify(feed).page(42L,51L,"active","image","夏日",9007199254740993L,8);
    }

    @Test
    void overviewAndDismissAlwaysUseSessionIdentity() throws Exception {
        var now = "2026-12-20T11:22:33.123456";
        when(feed.overview(42L,51L,now)).thenReturn(new TaskOverviewVO("42","v1",now,counts,true,
                List.of(),List.of(),List.of(),List.of(),List.of()));
        when(feed.dismiss(42L,51L,8L,"version")).thenReturn(true);
        mvc.perform(get("/execution/job/overview").param("workspaceId","42").param("since",now))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.counts.active").value(9))
            .andExpect(jsonPath("$.data.related").isArray()).andExpect(jsonPath("$.data.inFlight").value(true));
        mvc.perform(post("/execution/job/dismiss").param("workspaceId","42").param("jobId","8")
                .param("version","version").param("userId","52"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data").value(true));
        verify(feed).dismiss(42L,51L,8L,"version");
        verifyNoInteractions(jobs);
    }
}
