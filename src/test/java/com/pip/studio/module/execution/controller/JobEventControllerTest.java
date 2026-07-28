package com.pip.studio.module.execution.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.execution.service.JobEventStreamService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobEventControllerTest {

    @Mock
    private UserService userService;

    @Mock
    private JobEventStreamService jobEventStreamService;

    @Test
    void tasksOpensSseConnectionForAuthenticatedUser() {
        MockHttpSession session = new MockHttpSession();
        MockHttpServletResponse response = new MockHttpServletResponse();
        CurrentUserIdentity user = new CurrentUserIdentity(1001L, "tester", "admin", true);
        SseEmitter expected = new SseEmitter(0L);
        when(userService.currentUserIdentity(session)).thenReturn(user);
        when(jobEventStreamService.tasks(1001L, "admin")).thenReturn(expected);

        SseEmitter emitter = controller().tasks(session, response);

        assertThat(emitter).isSameAs(expected);
    }

    @Test
    void taskDetailRejectsMissingTaskWithBusinessCodeBeforeSseConnection() {
        MockHttpSession session = new MockHttpSession();
        MockHttpServletResponse response = new MockHttpServletResponse();
        CurrentUserIdentity user = new CurrentUserIdentity(1001L, "tester", "admin", true);
        when(userService.currentUserIdentity(session)).thenReturn(user);
        when(jobEventStreamService.jobDetail(1001L, "admin", 9001L, 7L)).thenReturn(null);

        assertThatThrownBy(() -> controller().jobDetail(9001L, 7L, session, response))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.TASK_NOT_FOUND.getCode());
    }

    private JobEventController controller() {
        return new JobEventController(userService, jobEventStreamService);
    }
}
