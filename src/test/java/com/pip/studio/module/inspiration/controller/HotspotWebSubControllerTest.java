package com.pip.studio.module.inspiration.controller;

import com.pip.studio.module.inspiration.service.websub.HotspotWebSubCallbackService;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HotspotWebSubControllerTest {

    @Test
    void echoesVerifiedChallengeAsPlainText() {
        HotspotWebSubCallbackService service = mock(HotspotWebSubCallbackService.class);
        when(service.verify(anyString(), anyString(), anyString(), anyString(), any(), any()))
                .thenReturn(new HotspotWebSubCallbackService.VerificationResult(200, "challenge-token"));
        HotspotWebSubController controller = new HotspotWebSubController(service);

        ResponseEntity<String> response = controller.verify(
                "callback-key",
                "subscribe",
                "https://source.example.com/feed",
                "challenge-token",
                3600,
                ""
        );

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).isEqualTo("challenge-token");
        assertThat(response.getHeaders().getContentType()).hasToString("text/plain");
    }

    @Test
    void rejectsDeclaredOversizedCallbackBeforeReadingOrVerifying() throws Exception {
        HotspotWebSubCallbackService service = mock(HotspotWebSubCallbackService.class);
        when(service.maxBodyBytes()).thenReturn(8);
        HotspotWebSubController controller = new HotspotWebSubController(service);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("callbackKey", "callback-key");
        request.setContent("012345678".getBytes(StandardCharsets.UTF_8));

        ResponseEntity<Void> response = controller.callback("callback-key", request);

        assertThat(response.getStatusCode().value()).isEqualTo(413);
        verify(service, never()).acceptNotification(anyString(), any(), any(), any());
    }

    @Test
    void forwardsBoundedBodyAndSignaturesToCallbackService() throws Exception {
        HotspotWebSubCallbackService service = mock(HotspotWebSubCallbackService.class);
        when(service.maxBodyBytes()).thenReturn(1024);
        when(service.acceptNotification(anyString(), any(), anyString(), anyString()))
                .thenReturn(HotspotWebSubCallbackService.CallbackResult.accepted());
        HotspotWebSubController controller = new HotspotWebSubController(service);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("callbackKey", "callback-key");
        byte[] body = "<feed/>".getBytes(StandardCharsets.UTF_8);
        request.setContent(body);
        request.addHeader("X-Hub-Signature-256", "sha256=abc");
        request.addHeader("X-Hub-Signature", "sha1=def");

        ResponseEntity<Void> response = controller.callback("callback-key", request);

        assertThat(response.getStatusCode().value()).isEqualTo(204);
        verify(service).acceptNotification(
                "callback-key",
                body,
                "sha256=abc",
                "sha1=def"
        );
    }
}
