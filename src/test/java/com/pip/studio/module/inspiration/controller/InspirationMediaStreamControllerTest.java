package com.pip.studio.module.inspiration.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.hotspot.model.dto.MediaStreamDTO;
import com.pip.studio.module.inspiration.service.application.SubscriptionQueryFacade;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.web.embedded.undertow.UndertowServletWebServerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.util.Map;
import java.util.concurrent.TimeUnit;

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
        var output = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(output);
        doThrow(new IOException("disconnected")).when(output).write(any(byte[].class), anyInt(), anyInt());
        controller.subscriptionItemMediaStream("ticket", null, new MockHttpServletRequest("GET", "/"), response);
        verify(facade).openMediaStream("ticket", null, false);
        verify(input).close();
    }

    @Test
    void retriesRangeWhenTheUpstreamFailsBeforeSendingBytes() throws Exception {
        var headers = Map.of("Content-Type", "video/mp4", "Content-Range", "bytes 2-4/6", "Content-Length", "3");
        var partial = mock(InputStream.class);
        var full = spy(new ByteArrayInputStream(new byte[]{3, 4, 5}));
        when(partial.read(any(byte[].class))).thenThrow(new EOFException());
        when(facade.openMediaStream("ticket", "bytes=2-4", false))
                .thenReturn(new MediaStreamDTO(206, headers, partial), new MediaStreamDTO(206, headers, full));
        var response = new MockHttpServletResponse();
        response.setHeader("Access-Control-Allow-Origin", "https://example.test");
        controller.subscriptionItemMediaStream("ticket", "bytes=2-4", new MockHttpServletRequest("GET", "/"), response);
        assertThat(response.getStatus()).isEqualTo(206);
        assertThat(response.getHeader("Content-Range")).isEqualTo("bytes 2-4/6");
        assertThat(response.getHeader("Access-Control-Allow-Origin")).isEqualTo("https://example.test");
        assertThat(response.getContentAsByteArray()).containsExactly(3, 4, 5);
        verify(partial).close();
        verify(full).close();
    }

    @Test
    void repeatedUpstreamFailureReturnsEmpty502WithoutMediaHeaders() throws Exception {
        var headers = Map.of("Content-Type", "video/mp4", "Content-Range", "bytes 2-4/6", "Content-Length", "3");
        var first = mock(InputStream.class);
        var retry = mock(InputStream.class);
        when(first.read(any(byte[].class))).thenThrow(new EOFException());
        when(retry.read(any(byte[].class))).thenThrow(new SocketTimeoutException());
        when(facade.openMediaStream("ticket", "bytes=2-4", false))
                .thenReturn(new MediaStreamDTO(206, headers, first), new MediaStreamDTO(206, headers, retry));
        var request = new MockHttpServletRequest("GET", "/");
        request.addParameter("download", "true");
        var response = new MockHttpServletResponse();
        controller.subscriptionItemMediaStream("ticket", "bytes=2-4", request, response);
        assertThat(response.getStatus()).isEqualTo(502);
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getHeaderNames()).doesNotContain("Content-Range", "Content-Disposition", "Content-Type");
        assertThat(response.getHeader("Content-Length")).isEqualTo("0");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("private, no-store");
        verify(facade, times(2)).openMediaStream("ticket", "bytes=2-4", false);
        verify(first).close();
        verify(retry).close();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void committedFailureBreaksTheHttpTransferEvenWithoutContentLength(boolean knownLength) throws Exception {
        var headers = knownLength ? Map.of("Content-Type", "video/mp4", "Content-Length", "2097152")
                : Map.of("Content-Type", "video/mp4");
        var input = mock(InputStream.class);
        when(input.read(any(byte[].class))).thenAnswer(invocation -> {
            byte[] buffer = invocation.getArgument(0);
            java.util.Arrays.fill(buffer, (byte) 42);
            return buffer.length;
        }).thenThrow(new EOFException());
        when(facade.openMediaStream("ticket", null, false)).thenReturn(new MediaStreamDTO(200, headers, input));
        var factory = new UndertowServletWebServerFactory(0);
        factory.setAddress(InetAddress.getByName("127.0.0.1"));
        var server = factory.getWebServer(context -> context.addServlet("media", new HttpServlet() {
            @Override protected void doGet(HttpServletRequest req, HttpServletResponse resp) {
                resp.setBufferSize(1024);
                controller.subscriptionItemMediaStream("ticket", null, req, resp);
            }
        }).addMapping("/stream"));
        server.start();
        try {
            var http = new OkHttpClient.Builder().retryOnConnectionFailure(false).callTimeout(5, TimeUnit.SECONDS).build();
            var request = new Request.Builder().url("http://127.0.0.1:" + server.getPort() + "/stream").build();
            try (var response = http.newCall(request).execute()) {
                assertThat(response.code()).isEqualTo(200);
                var source = response.body().byteStream();
                assertThat(source.read()).isEqualTo(42);
                assertThatThrownBy(source::readAllBytes).isInstanceOf(IOException.class)
                        .isNotInstanceOf(java.io.InterruptedIOException.class);
            }
            verify(facade).openMediaStream("ticket", null, false);
            verify(input).close();
        } finally {
            server.stop();
        }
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
