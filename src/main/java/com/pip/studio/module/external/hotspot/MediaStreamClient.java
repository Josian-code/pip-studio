package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.pip.studio.module.external.hotspot.config.HotspotFetchProperties;
import com.pip.studio.module.external.hotspot.model.dto.MediaStreamDTO;
import jakarta.annotation.PreDestroy;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/** 受控媒体流协议；普通抓取客户端会聚合响应体，不能用于大视频播放。 */
@Component
public class MediaStreamClient {
    /** 每次播放连接最多占用十分钟；浏览器可用 Range 继续读取。 */
    private static final Duration CALL_TIMEOUT = Duration.ofMinutes(10);
    /** 只透传播放器需要的响应头，不透传 Cookie、重定向或上游缓存策略。 */
    private static final List<String> RESPONSE_HEADERS = List.of(HttpHeaders.CONTENT_TYPE, HttpHeaders.CONTENT_LENGTH,
            HttpHeaders.CONTENT_RANGE, HttpHeaders.ACCEPT_RANGES);
    private final OkHttpClient client;
    private final MediaStreamCache cache;
    private static final Pattern STATUS_PAGE = Pattern.compile(
            "(?i)^https?://(?:www\\.|mobile\\.)?(?:x|twitter)\\.com/(?:[a-z0-9_]{1,15}|i/web)/status/(\\d{1,20})/?(?:[?#].*)?$");
    private static final Pattern VIDEO_PATH = Pattern.compile(
            "^/((?:ext_tw_video|amplify_video|tweet_video)/\\d+)/(?:[a-zA-Z0-9_-]+/)*(\\d{1,5})x(\\d{1,5})/[a-zA-Z0-9_-]+\\.mp4$");
    private final Cache<String, List<VideoFormat>> formatsByPost = Caffeine.newBuilder()
            .maximumSize(2048).expireAfterWrite(Duration.ofMinutes(5)).build();
    private static final long WARM_INTERVAL_NANOS = Duration.ofMinutes(1).toNanos();
    private long lastWarmAttempt = System.nanoTime() - WARM_INTERVAL_NANOS;

    @Autowired
    public MediaStreamClient(HotspotFetchProperties properties) {
        this(new OkHttpClient.Builder()
                .proxy(properties.getProxyHost().isBlank() || properties.getProxyPort() <= 0 ? Proxy.NO_PROXY
                        : new Proxy(Proxy.Type.HTTP, new InetSocketAddress(properties.getProxyHost(), properties.getProxyPort())))
                .connectTimeout(Duration.ofMillis(properties.getConnectTimeoutMillis()))
                .readTimeout(Duration.ofMillis(properties.getResponseTimeoutMillis()))
                .callTimeout(CALL_TIMEOUT)
                .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build(), properties);
    }

    MediaStreamClient(OkHttpClient client) {
        this(client, new HotspotFetchProperties());
    }

    MediaStreamClient(OkHttpClient client, HotspotFetchProperties properties) {
        this.client = client;
        this.cache = new MediaStreamCache(properties);
    }

    /** 列表展示 X 视频时提前连接 CDN；不请求帖子或媒体字节，也不阻塞列表响应。 */
    public synchronized void warmConnection() {
        long now = System.nanoTime();
        if (now - lastWarmAttempt < WARM_INTERVAL_NANOS || client.connectionPool().connectionCount() > 0) return;
        lastWarmAttempt = now;
        var call = client.newCall(new Request.Builder().url("https://video.twimg.com/").head().build());
        call.timeout().timeout(8, TimeUnit.SECONDS);
        call.enqueue(new Callback() {
            @Override public void onFailure(Call call, IOException ignored) { /* 正常播放仍会自行建连。 */ }
            @Override public void onResponse(Call call, Response response) { response.close(); }
        });
    }

    /**
     * 判断是否为受支持的公开 X MP4；不接受任意 URL、端口、用户信息或 HLS 清单。
     * @param sourceUrl 数据库中的原始媒体地址
     * @return 是否可使用本流式协议
     */
    public static boolean supports(String sourceUrl) {
        try {
            URI uri = URI.create(sourceUrl);
            return "https".equalsIgnoreCase(uri.getScheme()) && "video.twimg.com".equalsIgnoreCase(uri.getHost())
                    && (uri.getPort() == -1 || uri.getPort() == 443) && uri.getUserInfo() == null
                    && uri.getFragment() == null && uri.getPath().toLowerCase(Locale.ROOT).endsWith(".mp4");
        } catch (IllegalArgumentException | NullPointerException exception) {
            return false;
        }
    }

    /** Match only encodings of the already registered CDN asset in this public post. */
    public List<VideoFormat> videoFormats(String pageUrl, String sourceUrl) {
        var post = STATUS_PAGE.matcher(pageUrl == null ? "" : pageUrl);
        VideoFormat original = format(sourceUrl);
        if (original == null || !post.matches()) return List.of();
        return formatsByPost.get(post.group(1), this::fetchFormats).stream()
                .filter(f -> f.asset().equals(original.asset())).toList();
    }

    private List<VideoFormat> fetchFormats(String id) {
        var call = client.newCall(new Request.Builder().url("https://api.fxtwitter.com/i/status/" + id)
                .header("Accept", "application/json").build());
        call.timeout().timeout(3, TimeUnit.SECONDS);
        try (var response = call.execute()) {
            if (!response.isSuccessful() || response.body() == null) return List.of();
            int limit = 256 * 1024;
            byte[] bytes = response.body().byteStream().readNBytes(limit + 1);
            if (bytes.length > limit) return List.of();
            var root = JsonPayloads.parseJson(new String(bytes, StandardCharsets.UTF_8));
            if (root == null || !id.equals(root.path("tweet").path("id").asText())) return List.of();
            var formats = new ArrayList<VideoFormat>();
            for (var entry : root.path("tweet").path("media").path("all")) {
                for (var variant : entry.path("formats")) {
                    var candidate = format(variant.path("url").asText());
                    if (candidate != null) formats.add(candidate);
                    if (formats.size() >= 64) return List.copyOf(formats);
                }
            }
            return List.copyOf(formats);
        } catch (IOException ignored) {
            return List.of();
        }
    }

    private static VideoFormat format(String url) {
        if (!supports(url)) return null;
        var match = VIDEO_PATH.matcher(URI.create(url).getRawPath());
        if (!match.matches()) return null;
        return new VideoFormat(match.group(1), url, Integer.parseInt(match.group(2)), Integer.parseInt(match.group(3)));
    }

    public record VideoFormat(String asset, String url, int width, int height) {}

    /**
     * 打开媒体响应，复用可用的内存分片并按需转发来源字节；调用方负责关闭。
     * @param sourceUrl 已授权条目的媒体地址
     * @param range 浏览器单段字节范围，可为空
     * @param head 是否只请求响应头
     * @return 上游流与播放响应头
     */
    public MediaStreamDTO open(String sourceUrl, String range, boolean head) {
        if (!supports(sourceUrl)) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        if (range != null && (range.length() > 100 || !range.matches("bytes=(?:[0-9]+-[0-9]*|-[0-9]+)"))) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        if (!head) {
            var hit = cache.lookup(sourceUrl, range);
            if (hit != null) return hit;
        }
        Request.Builder request = new Request.Builder().url(sourceUrl)
                .header(HttpHeaders.ACCEPT_ENCODING, "identity")
                .method(head ? "HEAD" : "GET", null);
        if (range != null) request.header(HttpHeaders.RANGE, range);
        try {
            var response = openResponse(request.build());
            int status = response.code();
            String type = response.header(HttpHeaders.CONTENT_TYPE, "").split(";", 2)[0].trim();
            if (response.body() == null || (status != 200 && status != 206 && status != 416)
                    || (status != 416 && !"video/mp4".equalsIgnoreCase(type))) {
                response.close();
                throw new BusinessException(Code.REST_CALL_FAILED, "视频来源暂不可用");
            }
            var headers = new LinkedHashMap<String, String>();
            for (String name : RESPONSE_HEADERS) {
                String value = response.header(name);
                if (value != null) headers.put(name, value);
            }
            // 关闭 byteStream 同时关闭 ResponseBody，浏览器断开时立即释放上游连接。
            return new MediaStreamDTO(status, Map.copyOf(headers), !head && status < 300
                    ? cache.capture(sourceUrl, response) : response.body().byteStream());
        } catch (IOException exception) {
            throw new BusinessException(Code.REST_CALL_FAILED, "视频来源连接失败");
        }
    }

    private Response openResponse(Request request) throws IOException {
        try {
            return client.newCall(request).execute();
        } catch (IOException firstFailure) {
            // X 的代理连接偶尔在响应头到达前断开。只重连一次，保留原始 Range。
            if (Thread.currentThread().isInterrupted()) throw firstFailure;
            return client.newCall(request).execute();
        }
    }

    @PreDestroy
    void close() {
        client.dispatcher().cancelAll();
        client.connectionPool().evictAll();
        client.dispatcher().executorService().shutdown();
    }
}
