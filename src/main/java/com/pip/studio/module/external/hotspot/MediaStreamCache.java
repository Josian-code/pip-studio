package com.pip.studio.module.external.hotspot;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Scheduler;
import com.pip.studio.module.external.hotspot.config.HotspotFetchProperties;
import com.pip.studio.module.external.hotspot.model.dto.MediaStreamDTO;
import okhttp3.Response;
import okio.Buffer;
import okio.ForwardingSource;
import okio.Okio;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.regex.Pattern;

/** 已授权公开 MP4 的临时分片缓存，未命中时在向播放器转发字节的同时填充。 */
final class MediaStreamCache {
    /** 每个分片最多 1 MiB，包含 URL 和偏移量的权重另计。 */
    private static final int BLOCK = 1024 * 1024;
    /** 只缓存已知完整长度的单段响应。 */
    private static final Pattern CONTENT_RANGE = Pattern.compile("bytes (\\d+)-(\\d+)/(\\d+)");
    private record Key(String url, long block) {}
    private record Part(long start, long total, byte[] bytes, long expiresAt) {}
    private final Cache<Key, Part> parts;
    private final long ttlMillis;
    private final boolean enabled;

    MediaStreamCache(HotspotFetchProperties properties) {
        var ttl = properties.getMediaCacheTtl();
        ttlMillis = ttl.toMillis();
        enabled = properties.getMediaCacheMaxBytes() > 0 && ttlMillis > 0;
        parts = Caffeine.newBuilder().maximumWeight(Math.max(0, properties.getMediaCacheMaxBytes()))
                .weigher((Key key, Part value) -> value.bytes.length + key.url.length() * 2 + 128)
                .expireAfterWrite(ttl.isNegative() ? java.time.Duration.ZERO : ttl)
                .scheduler(Scheduler.systemScheduler()).build();
    }

    /** 开放范围允许返回已缓存的连续片段；显式结束位置和普通下载保持完整。 */
    MediaStreamDTO lookup(String url, String range) {
        if (!enabled || (range != null && range.startsWith("bytes=-"))) return null;
        try {
            int dash = range == null ? -1 : range.indexOf('-');
            long start = range == null ? 0 : Long.parseLong(range.substring(6, dash));
            Part part = parts.getIfPresent(new Key(url, start / BLOCK));
            if (part == null || part.expiresAt <= System.currentTimeMillis() || start < part.start) return null;
            long availableEnd = part.start + part.bytes.length - 1;
            long end = range == null ? part.total - 1 : availableEnd;
            if (range != null && dash + 1 < range.length()) {
                end = Math.min(part.total - 1, Long.parseLong(range.substring(dash + 1)));
            }
            if (end < start || end > availableEnd) return null;
            int length = Math.toIntExact(end - start + 1);
            var headers = new java.util.HashMap<>(Map.of("Content-Type", "video/mp4", "Accept-Ranges", "bytes",
                    "Content-Length", Integer.toString(length)));
            if (range != null) headers.put("Content-Range", "bytes " + start + "-" + end + "/" + part.total);
            return new MediaStreamDTO(range == null ? 200 : 206, headers,
                    new ByteArrayInputStream(part.bytes, Math.toIntExact(start - part.start), length), true);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    InputStream capture(String url, Response response) {
        var body = response.body();
        var policy = response.cacheControl();
        if (!enabled || policy.noStore() || policy.noCache() || policy.isPrivate() ||
                response.header("Set-Cookie") != null || !"identity".equalsIgnoreCase(response.header("Content-Encoding", "identity")) ||
                response.headers("Vary").stream().anyMatch(value -> !value.equalsIgnoreCase("Accept-Encoding"))) {
            return body.byteStream();
        }
        long start = 0;
        long length = body.contentLength();
        long total = length;
        long remaining = ttlMillis;
        try {
            int maxAge = policy.sMaxAgeSeconds() >= 0 ? policy.sMaxAgeSeconds() : policy.maxAgeSeconds();
            if (maxAge >= 0) {
                remaining = Math.min(remaining, (maxAge - Long.parseLong(response.header("Age", "0"))) * 1000L);
            }
            if (response.code() == 206) {
                var match = CONTENT_RANGE.matcher(response.header("Content-Range", ""));
                if (!match.matches()) return body.byteStream();
                start = Long.parseLong(match.group(1));
                long end = Long.parseLong(match.group(2));
                total = Long.parseLong(match.group(3));
                if (end < start || end >= total || end - start + 1 != length) return body.byteStream();
            }
        } catch (NumberFormatException exception) {
            return body.byteStream();
        }
        if (length <= 0 || remaining <= 0) return body.byteStream();
        return recordingStream(url, response, start, total, System.currentTimeMillis() + remaining);
    }

    private InputStream recordingStream(String url, Response response, long start, long total, long expiresAt) {
        return Okio.buffer(new ForwardingSource(response.body().source()) {
            private final Buffer pending = new Buffer();
            private long position = start;

            private void publish() {
                if (pending.size() == 0) return;
                byte[] bytes = pending.readByteArray();
                Key key = new Key(url, position / BLOCK);
                Part next = new Part(position, total, bytes, expiresAt);
                parts.asMap().compute(key, (ignored, old) -> old != null && old.total == total &&
                        old.expiresAt > System.currentTimeMillis() && old.start <= position &&
                        old.start + old.bytes.length >= position + bytes.length ? old : next);
                position += bytes.length;
            }

            @Override
            public long read(Buffer sink, long byteCount) throws IOException {
                long offset = sink.size();
                long count = super.read(sink, byteCount);
                if (count == -1) publish();
                for (long left = count; left > 0;) {
                    long space = BLOCK - position % BLOCK - pending.size();
                    long copy = Math.min(space, left);
                    sink.copyTo(pending, offset, copy);
                    offset += copy;
                    left -= copy;
                    if (copy == space || position + pending.size() == total) publish();
                }
                return count;
            }

            @Override
            public void close() throws IOException {
                try { publish(); } finally { super.close(); }
            }
        }).inputStream();
    }
}
