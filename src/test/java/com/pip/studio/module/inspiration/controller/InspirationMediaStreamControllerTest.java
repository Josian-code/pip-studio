package com.pip.studio.module.inspiration.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.hotspot.model.dto.MediaStreamDTO;
import com.pip.studio.module.inspiration.service.application.SubscriptionQueryFacade;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class InspirationMediaStreamControllerTest {
    private final SubscriptionQueryFacade facade = mock(SubscriptionQueryFacade.class);
    private final InspirationSubscriptionController controller = new InspirationSubscriptionController(
            null, null, facade, null, null, null, null);

    @Test
    void relaysRangeBytesWithoutCachingAndClosesBody() throws Exception {
        var input = spy(new ByteArrayInputStream(new byte[]{3, 4, 5}));
        when(facade.openMediaStream("ticket", "bytes=2-4", false)).thenReturn(new MediaStreamDTO(206,
                Map.of("Content-Type", "video/mp4", "Content-Length", "3", "Content-Range", "bytes 2-4/100"), input));
        var response = new MockHttpServletResponse();
        controller.subscriptionItemMediaStream("ticket", "bytes=2-4", new MockHttpServletRequest("GET", "/"), response);
        assertThat(response.getStatus()).isEqualTo(206);
        assertThat(response.getContentAsByteArray()).containsExactly(3, 4, 5);
        assertThat(response.getHeader("Content-Range")).isEqualTo("bytes 2-4/100");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("private, no-store");
        assertThat(response.getHeader("X-Accel-Buffering")).isEqualTo("no");
        verify(input).close();
    }

    @Test
    void headAndUnsatisfiableRangeNeverReadBody() throws Exception {
        for (boolean head : new boolean[]{true, false}) {
            var input = spy(new ByteArrayInputStream(new byte[]{1}));
            when(facade.openMediaStream("ticket", null, head)).thenReturn(new MediaStreamDTO(head ? 200 : 416,
                    Map.of("Content-Length", "1", "Content-Range", "bytes */100"), input));
            var response = new MockHttpServletResponse();
            controller.subscriptionItemMediaStream("ticket", null,
                    new MockHttpServletRequest(head ? "HEAD" : "GET", "/"), response);
            assertThat(response.getContentAsByteArray()).isEmpty();
            verify(input).close();
            verifyNoMoreInteractions(input);
        }
    }

    @Test
    void closesUpstreamWhenBrowserDisconnects() throws Exception {
        var input = spy(new ByteArrayInputStream(new byte[]{1}));
        when(facade.openMediaStream("ticket", null, false)).thenReturn(new MediaStreamDTO(200, Map.of(), input));
        var response = mock(MockHttpServletResponse.class);
        when(response.getOutputStream()).thenThrow(new IOException("disconnected"));
        assertThatThrownBy(() -> controller.subscriptionItemMediaStream("ticket", null,
                new MockHttpServletRequest("GET", "/"), response)).isInstanceOf(IOException.class);
        verify(input).close();
    }

    @Test
    void rejectsInvalidTicketWithoutAnUpstreamBody() throws Exception {
        when(facade.openMediaStream("invalid", null, false)).thenThrow(new BusinessException(Code.ACCESS_DENIED));
        var response = new MockHttpServletResponse();
        controller.subscriptionItemMediaStream("invalid", null, new MockHttpServletRequest("GET", "/"), response);
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }
}
