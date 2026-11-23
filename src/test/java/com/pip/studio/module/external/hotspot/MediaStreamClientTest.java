package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.exception.BusinessException;
import okhttp3.Call;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.Okio;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.io.ByteArrayInputStream;
import java.io.EOFException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class MediaStreamClientTest {
    private static final String URL = "https://video.twimg.com/ext_tw_video/demo.mp4?tag=14";
    private final OkHttpClient http = mock(OkHttpClient.class);
    private final MediaStreamClient client = new MediaStreamClient(http);

    @Test
    void warmsOnlyTheFixedOriginOnceWithoutFetchingAnyMedia() throws Exception {
        var transport = spy(new OkHttpClient());
        var warmer = new MediaStreamClient(transport);
        var call = mock(Call.class);
        when(call.timeout()).thenReturn(new okio.Timeout());
        doReturn(call).when(transport).newCall(any());
        warmer.warmConnection();
        warmer.warmConnection();
        var request = ArgumentCaptor.forClass(Request.class);
        verify(transport).newCall(request.capture());
        assertThat(request.getValue().method()).isEqualTo("HEAD");
        assertThat(request.getValue().url().toString()).isEqualTo("https://video.twimg.com/");
        var callback = ArgumentCaptor.forClass(okhttp3.Callback.class);
        verify(call).enqueue(callback.capture());
        var body = mock(ResponseBody.class);
        var response = new Response.Builder().request(request.getValue()).protocol(Protocol.HTTP_1_1)
                .code(400).message("Bad Request").body(body).build();
        callback.getValue().onResponse(call, response);
        verify(body).close();
    }

    @Test
    void opensRangeAsStreamWithoutReadingOrStoringBody() throws Exception {
        var input = spy(new ByteArrayInputStream(new byte[]{1, 2, 3}));
        var body = mock(ResponseBody.class);
        when(body.source()).thenReturn(Okio.buffer(Okio.source(input)));
        respond(206, body, "Content-Type", "video/mp4", "Content-Range", "bytes 10-12/100",
                "Content-Length", "3", "Accept-Ranges", "bytes", "Set-Cookie", "upstream-only");

        try (var result = client.open(URL, "bytes=10-12", false)) {
            verifyNoInteractions(input);
            assertThat(result.status()).isEqualTo(206);
            assertThat(result.headers()).containsEntry("Content-Range", "bytes 10-12/100")
                    .containsEntry("Content-Length", "3").doesNotContainKey("Set-Cookie");
            var request = ArgumentCaptor.forClass(Request.class);
            verify(http).newCall(request.capture());
            assertThat(request.getValue().header("Range")).isEqualTo("bytes=10-12");
            assertThat(request.getValue().header("Accept-Encoding")).isEqualTo("identity");
            assertThat(request.getValue().headers().names()).doesNotContain("Cookie", "Authorization", "pip_studio_token");
            assertThat(result.body().readAllBytes()).containsExactly(1, 2, 3);
        }
        verify(input).close();
    }

    @Test
    void reconnectsOnceWithTheSameRangeAfterAnEarlyDisconnect() throws Exception {
        var dropped = mock(Call.class);
        when(dropped.execute()).thenThrow(new EOFException());
        var recovered = mock(Call.class);
        var response = new Response.Builder().request(new Request.Builder().url(URL).build())
                .protocol(Protocol.HTTP_1_1).code(206).message("Partial Content")
                .header("Content-Type", "video/mp4").body(ResponseBody.create(new byte[]{42}, null)).build();
        when(recovered.execute()).thenReturn(response);
        when(http.newCall(any())).thenReturn(dropped, recovered);
        try (var stream = client.open(URL, "bytes=7-7", false)) {
            assertThat(stream.body().read()).isEqualTo(42);
        }
        var requests = ArgumentCaptor.forClass(Request.class);
        verify(http, times(2)).newCall(requests.capture());
        assertThat(requests.getAllValues()).allSatisfy(r -> assertThat(r.header("Range")).isEqualTo("bytes=7-7"));
    }

    @Test
    void stopsAfterTwoConnectionFailures() throws Exception {
        var dropped = mock(Call.class);
        when(dropped.execute()).thenThrow(new EOFException());
        when(http.newCall(any())).thenReturn(dropped);
        assertThatThrownBy(() -> client.open(URL, "bytes=0-", false)).isInstanceOf(BusinessException.class);
        verify(http, times(2)).newCall(any());
    }

    @Test
    void preservesUnsatisfiableRangeAndHeadMethod() throws Exception {
        respond(416, ResponseBody.create(new byte[0], MediaType.get("text/plain")), "Content-Range", "bytes */100");
        try (var result = client.open(URL, "bytes=200-", true)) {
            assertThat(result.status()).isEqualTo(416);
            assertThat(result.headers()).containsEntry("Content-Range", "bytes */100");
        }
        var request = ArgumentCaptor.forClass(Request.class);
        verify(http).newCall(request.capture());
        assertThat(request.getValue().method()).isEqualTo("HEAD");
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://video.twimg.com/a.mp4", "https://video.twimg.com.evil.test/a.mp4",
            "https://localhost/a.mp4", "https://video.twimg.com:8443/a.mp4", "https://user@video.twimg.com/a.mp4",
            "https://video.twimg.com/a.m3u8", "https://video.twimg.com/a.mp4#fragment", "file:///a.mp4"})
    void rejectsOtherOriginsAndNonMp4WithoutMakingARequest(String url) {
        assertThat(MediaStreamClient.supports(url)).isFalse();
        assertThatThrownBy(() -> client.open(url, null, false)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(http);
    }

    @ParameterizedTest
    @ValueSource(strings = {"bytes=0-1,20-30", "bytes=-", "bytes=0-\r\nCookie: bad", "items=0-1"})
    void rejectsMalformedOrMultipartRanges(String range) {
        assertThatThrownBy(() -> client.open(URL, range, false)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(http);
    }

    @Test
    void rejectsRedirectAndHtmlResponsesAndClosesThem() throws Exception {
        for (int status : new int[]{302, 200}) {
            var body = mock(ResponseBody.class);
            respond(status, body, "Content-Type", "text/html", "Location", "http://127.0.0.1/private");
            assertThatThrownBy(() -> client.open(URL, null, false)).isInstanceOf(BusinessException.class);
            verify(body).close();
        }
    }

    private void respond(int status, ResponseBody body, String... headers) throws Exception {
        Call call = mock(Call.class);
        when(http.newCall(any())).thenReturn(call);
        var response = new Response.Builder().request(new Request.Builder().url(URL).build())
                .protocol(Protocol.HTTP_1_1).code(status).message("test").body(body);
        for (int index = 0; index < headers.length; index += 2) response.header(headers[index], headers[index + 1]);
        when(call.execute()).thenReturn(response.build());
    }
}
