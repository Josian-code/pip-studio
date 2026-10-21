package com.pip.studio.module.external.publish.client;
import org.junit.jupiter.api.Test;
import java.net.http.*;
import java.io.IOException;
import org.mockito.ArgumentCaptor;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.assertj.core.api.Assertions.*;
class PlatformConnectivityClientTest {
    @Test void unsupportedPlatformCannotSupplyAnArbitraryUrl() {
        var http = mock(HttpClient.class);
        var result = new PlatformConnectivityClient(http).probe("https://127.0.0.1/");
        assertThat(result.status()).isEqualTo("unsupported");
        verifyNoInteractions(http);
    }
    @Test void httpUnauthorizedConfirmsNetworkOnlyAndDoesNotSendCredentials() throws Exception {
        var http = mock(HttpClient.class);
        @SuppressWarnings("unchecked") HttpResponse<Void> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(401);
        when(http.send(any(), any(HttpResponse.BodyHandler.class))).thenReturn(response);
        var result = new PlatformConnectivityClient(http).probe("wechat_mp");
        assertThat(result.status()).isEqualTo("reachable");
        assertThat(result.httpStatus()).isEqualTo(401);
        assertThat(result.message()).contains("不代表账号授权或发布可用");
        var request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http).send(request.capture(), any(HttpResponse.BodyHandler.class));
        assertThat(request.getValue().method()).isEqualTo("HEAD");
        assertThat(request.getValue().uri().toString()).isEqualTo("https://api.weixin.qq.com/");
        assertThat(request.getValue().headers().map()).isEmpty();
    }
    @Test void timeoutIsAFailureAndDoesNotLeakExceptionContent() throws Exception {
        var http = mock(HttpClient.class);
        when(http.send(any(), any(HttpResponse.BodyHandler.class))).thenThrow(new IOException("private diagnostic"));
        var result = new PlatformConnectivityClient(http).probe("douyin");
        assertThat(result.status()).isEqualTo("failed");
        assertThat(result.httpStatus()).isNull();
        assertThat(result.message()).doesNotContain("private diagnostic");
    }
    @Test void rateLimitingIsNotReportedAsHealthy() throws Exception {
        var http = mock(HttpClient.class);
        @SuppressWarnings("unchecked") HttpResponse<Void> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(429);
        when(http.send(any(), any(HttpResponse.BodyHandler.class))).thenReturn(response);
        assertThat(new PlatformConnectivityClient(http).probe("douyin").status()).isEqualTo("limited");
    }
}
