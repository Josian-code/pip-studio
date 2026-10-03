package com.pip.studio.module.external.webpage.client;

import cn.hutool.crypto.digest.DigestUtil;
import com.google.common.net.InetAddresses;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.webpage.config.CreationSourceFetchProperties;
import com.pip.studio.module.external.webpage.model.dto.CreationWebpageResponseDTO;
import jakarta.annotation.PreDestroy;
import okhttp3.Authenticator;
import okhttp3.ConnectionPool;
import okhttp3.CookieJar;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import org.jsoup.Jsoup;
import org.springframework.stereotype.Component;
import org.xbill.DNS.AAAARecord;
import org.xbill.DNS.ARecord;
import org.xbill.DNS.ExtendedResolver;
import org.xbill.DNS.Name;
import org.xbill.DNS.Type;
import org.xbill.DNS.lookup.LookupSession;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.Proxy;
import java.net.UnknownHostException;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 创作用户链接的只读协议入口。旧网页/热点客户端的自动重定向、代理或系统 DNS 兜底
 * 不满足此边界；复用现有 OkHttp、dnsjava、Jsoup，只补逐跳地址和资源校验。
 */
@Component
public class CreationWebpageClient {
    /** 解压后响应硬上限，单位字节。 */
    private static final int MAX_BODY_BYTES = 2_000_000;
    /** 包含初始跳之后最多允许的重定向次数。 */
    private static final int MAX_REDIRECTS = 3;
    /** URL 的输入与逐跳 Location 解析后长度上限，单位字符。 */
    private static final int MAX_URL_LENGTH = 2048;
    /** 只读取公开的网页或纯文本，不下载子资源、执行 JS 或提交表单。 */
    private static final Set<String> CONTENT_TYPES = Set.of("text/html", "application/xhtml+xml", "text/plain");
    /** HTTP 支持的明确重定向状态。 */
    private static final Set<Integer> REDIRECT_STATUSES = Set.of(301, 302, 303, 307, 308);
    /** 请求标识，不模拟用户登录浏览器。 */
    private static final String USER_AGENT = "PipStudio/1.0 (source-reader)";
    /** 公网 IPv4 之外的保留或特殊用途范围，掩码由 Guava 数值解析后比较。 */
    private static final List<String> BLOCKED_IPV4 = List.of("0.0.0.0/8", "10.0.0.0/8", "100.64.0.0/10",
            "127.0.0.0/8", "169.254.0.0/16", "172.16.0.0/12", "192.0.0.0/24", "192.0.2.0/24",
            "192.88.99.0/24", "192.168.0.0/16", "198.18.0.0/15", "198.51.100.0/24",
            "203.0.113.0/24", "224.0.0.0/4", "240.0.0.0/4");
    /** 公网 IPv6 内仍排除协议分配、文档和嵌入 IPv4 的过渡范围。 */
    private static final List<String> BLOCKED_IPV6 = List.of("2001::/23", "2001:db8::/32", "2002::/16", "3fff::/20");
    private final CreationSourceFetchProperties properties;
    private final OkHttpClient client;

    public CreationWebpageClient(CreationSourceFetchProperties properties) {
        this.properties = properties;
        this.client = new OkHttpClient.Builder()
                .connectionPool(new ConnectionPool(0, 1, TimeUnit.SECONDS))
                .protocols(List.of(Protocol.HTTP_1_1))
                .proxy(Proxy.NO_PROXY).proxyAuthenticator(Authenticator.NONE).authenticator(Authenticator.NONE)
                .cookieJar(CookieJar.NO_COOKIES).retryOnConnectionFailure(false)
                .followRedirects(false).followSslRedirects(false)
                .build();
    }

    /**
     * 后台取得一条公开 URL 的有界文本响应，每一跳的 DNS 结果绑定实际连接。
     *
     * @param sourceUrl 用户公开链接，仅标准 http/https 端口；不允许 IP 字面量、用户信息或片段
     * @return 有界文本及字节摘要，不代表全文可读或版权许可
     */
    public CreationWebpageResponseDTO fetch(String sourceUrl) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(properties.getTimeoutSeconds());
        HttpUrl url = requireUrl(sourceUrl);
        try {
            for (int redirects = 0; ; redirects++) {
                String host = url.host();
                List<InetAddress> addresses = resolve(host, deadline);
                long remaining = remainingMillis(deadline);
                var exchanged = new AtomicBoolean();
                var requestClient = client.newBuilder().dns(queried -> {
                    if (!host.equalsIgnoreCase(queried)) {
                        throw new UnknownHostException("source host mismatch");
                    }
                    return addresses;
                }).addNetworkInterceptor(chain -> {
                    var connection = chain.connection();
                    if (!exchanged.compareAndSet(false, true) || connection == null
                            || !addresses.contains(connection.socket().getInetAddress())
                            || !host.equals(chain.request().url().host())) {
                        throw new IOException("source exchange rejected");
                    }
                    return chain.proceed(chain.request());
                }).callTimeout(remaining, TimeUnit.MILLISECONDS).connectTimeout(remaining, TimeUnit.MILLISECONDS)
                        .readTimeout(remaining, TimeUnit.MILLISECONDS).writeTimeout(remaining, TimeUnit.MILLISECONDS).build();
                Request request = new Request.Builder().url(url).header("User-Agent", USER_AGENT)
                        .header("Accept", "text/html, application/xhtml+xml, text/plain").get().build();
                try (var response = requestClient.newCall(request).execute()) {
                    if (REDIRECT_STATUSES.contains(response.code())) {
                        String location = response.header("Location");
                        HttpUrl next = location == null ? null : url.resolve(location);
                        if (redirects >= MAX_REDIRECTS || next == null || url.isHttps() && !next.isHttps()) {
                            throw new BusinessException(Code.WEBPAGE_SOURCE_BLOCKED);
                        }
                        url = requireUrl(next.toString());
                        continue;
                    }
                    if (response.code() != 200 || response.body() == null) {
                        throw new BusinessException(Code.WEBPAGE_FETCH_FAILED);
                    }
                    var body = response.body();
                    var type = body.contentType();
                    String mime = type == null ? "" : type.type() + "/" + type.subtype();
                    String encoding = response.header("Content-Encoding");
                    if (!CONTENT_TYPES.contains(mime) || encoding != null && !"identity".equalsIgnoreCase(encoding)) {
                        throw new BusinessException(Code.WEBPAGE_FETCH_FAILED);
                    }
                    if (body.contentLength() > MAX_BODY_BYTES) {
                        throw new BusinessException(Code.WEBPAGE_SOURCE_TOO_LARGE);
                    }
                    byte[] bytes = body.byteStream().readNBytes(MAX_BODY_BYTES + 1);
                    if (bytes.length > MAX_BODY_BYTES) {
                        throw new BusinessException(Code.WEBPAGE_SOURCE_TOO_LARGE);
                    }
                    remainingMillis(deadline);
                    String content;
                    if ("text/plain".equals(mime)) {
                        var charset = type.charset(StandardCharsets.UTF_8);
                        content = charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
                    } else {
                        var charset = type.charset();
                        content = Jsoup.parse(new ByteArrayInputStream(bytes),
                                charset == null ? null : charset.name(), url.toString()).outerHtml();
                    }
                    return new CreationWebpageResponseDTO(url.toString(), mime, content, DigestUtil.sha256Hex(bytes), bytes.length);
                }
            }
        } catch (BusinessException exception) {
            throw exception;
        } catch (Exception exception) {
            if (exception instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new BusinessException(Code.WEBPAGE_FETCH_FAILED);
        }
    }

    private HttpUrl requireUrl(String value) {
        try {
            if (value == null || value.length() > MAX_URL_LENGTH || value.indexOf('\\') >= 0
                    || value.chars().anyMatch(Character::isISOControl)) {
                throw new BusinessException(Code.WEBPAGE_SOURCE_BLOCKED);
            }
            var url = HttpUrl.get(value);
            String host = url.host().toLowerCase(Locale.ROOT);
            if (!url.username().isEmpty() || !url.password().isEmpty() || url.fragment() != null
                    || url.port() != (url.isHttps() ? 443 : 80) || InetAddresses.isInetAddress(host)
                    || !host.contains(".") || host.endsWith(".") || host.endsWith(".localhost")
                    || host.endsWith(".local") || host.endsWith(".internal") || host.endsWith(".test")
                    || host.endsWith(".invalid") || host.endsWith(".example")) {
                throw new BusinessException(Code.WEBPAGE_SOURCE_BLOCKED);
            }
            return url;
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(Code.WEBPAGE_SOURCE_BLOCKED);
        }
    }

    private List<InetAddress> resolve(String host, long deadline) throws Exception {
        long timeout = Math.min(remainingMillis(deadline), properties.getDnsTimeoutMillis());
        var resolver = new ExtendedResolver();
        resolver.setTimeout(Duration.ofMillis(timeout));
        resolver.setRetries(1);
        var session = LookupSession.builder().resolver(resolver).cycleResults(false).build();
        var name = Name.fromString(host, Name.root);
        var ipv4 = lookup(session, name, Type.A);
        var ipv6 = lookup(session, name, Type.AAAA);
        try {
            CompletableFuture.allOf(ipv4, ipv6).get(timeout, TimeUnit.MILLISECONDS);
            var addresses = new ArrayList<>(ipv4.join());
            addresses.addAll(ipv6.join());
            if (addresses.isEmpty() || addresses.stream().anyMatch(address -> !isPublicAddress(address))) {
                throw new BusinessException(Code.WEBPAGE_SOURCE_BLOCKED);
            }
            return addresses.stream().distinct().toList();
        } finally {
            ipv4.cancel(true);
            ipv6.cancel(true);
        }
    }

    private CompletableFuture<List<InetAddress>> lookup(LookupSession session, Name name, int type) {
        return session.lookupAsync(name, type).thenApply(result -> result.getRecords().stream()
                .filter(record -> record instanceof ARecord || record instanceof AAAARecord)
                .map(record -> record instanceof ARecord ipv4 ? ipv4.getAddress() : ((AAAARecord) record).getAddress())
                .toList()).exceptionally(ignored -> List.of()).toCompletableFuture();
    }

    private boolean isPublicAddress(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return false;
        }
        byte[] bytes = address.getAddress();
        if (bytes.length == 4) {
            return BLOCKED_IPV4.stream().noneMatch(range -> inRange(bytes, range));
        }
        return inRange(bytes, "2000::/3") && BLOCKED_IPV6.stream().noneMatch(range -> inRange(bytes, range));
    }

    private boolean inRange(byte[] address, String cidr) {
        int slash = cidr.indexOf('/');
        byte[] network = InetAddresses.forString(cidr.substring(0, slash)).getAddress();
        int bits = Integer.parseInt(cidr.substring(slash + 1));
        if (network.length != address.length) {
            return false;
        }
        for (int index = 0; bits > 0; index++, bits -= Byte.SIZE) {
            int mask = 0xff << (Byte.SIZE - Math.min(bits, Byte.SIZE));
            if ((address[index] & mask) != (network[index] & mask)) {
                return false;
            }
        }
        return true;
    }

    private long remainingMillis(long deadline) throws IOException {
        long value = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
        if (value <= 0) {
            throw new IOException("source deadline exceeded");
        }
        return value;
    }

    /** 容器关闭时只释放本客户端独有资源，不关闭其他模块的 HTTP 连接。 */
    @PreDestroy
    public void close() {
        client.connectionPool().evictAll();
        client.dispatcher().executorService().shutdown();
    }
}
