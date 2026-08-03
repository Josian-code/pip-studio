package com.pip.studio.module.external.hotspot;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.google.common.net.InetAddresses;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.config.HotspotFetchProperties;
import org.apache.hc.client5.http.DnsResolver;
import org.xbill.DNS.AAAARecord;
import org.xbill.DNS.ARecord;
import org.xbill.DNS.ExtendedResolver;
import org.xbill.DNS.Name;
import org.xbill.DNS.Record;
import org.xbill.DNS.Type;
import org.xbill.DNS.lookup.LookupResult;
import org.xbill.DNS.lookup.LookupSession;

import java.net.IDN;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 热点抓取共享 DNS 解析器。安全校验和 HttpClient 连接复用同一有界缓存结果。
 */
final class HotspotDnsResolver implements DnsResolver {

    private static final int DEFAULT_TIMEOUT_MILLIS = 2000;
    private static final int DEFAULT_CACHE_TTL_MILLIS = 60000;
    private static final int DEFAULT_CACHE_MAX_ENTRIES = 4096;

    private final int timeoutMillis;
    private final Cache<String, Resolution> cache;
    private final DnsLookup lookup;

    static HotspotDnsResolver create(HotspotFetchProperties properties) {
        return create(properties, Runnable::run);
    }

    static HotspotDnsResolver create(HotspotFetchProperties properties, Executor mgrAsyncExecutor) {
        HotspotFetchProperties safeProperties = properties == null
                ? new HotspotFetchProperties()
                : properties;
        int timeoutMillis = positive(
                safeProperties.getDnsTimeoutMillis(),
                DEFAULT_TIMEOUT_MILLIS
        );
        int cacheTtlMillis = positive(
                safeProperties.getDnsCacheTtlMillis(),
                DEFAULT_CACHE_TTL_MILLIS
        );
        int cacheMaxEntries = positive(
                safeProperties.getDnsCacheMaxEntries(),
                DEFAULT_CACHE_MAX_ENTRIES
        );
        return new HotspotDnsResolver(
                timeoutMillis,
                cacheTtlMillis,
                cacheMaxEntries,
                firstSuccessfulLookup(
                        new DnsJavaLookup(timeoutMillis, cacheTtlMillis, cacheMaxEntries),
                        new SystemDnsLookup(mgrAsyncExecutor)
                )
        );
    }

    static DnsLookup firstSuccessfulLookup(DnsLookup primary, DnsLookup fallback) {
        return host -> {
            CompletableFuture<InetAddress[]> result = new CompletableFuture<>();
            AtomicInteger failures = new AtomicInteger();
            completeFromLookup(result, failures, successfulAddresses(primary, host));
            completeFromLookup(result, failures, successfulAddresses(fallback, host));
            return result;
        };
    }

    private static void completeFromLookup(
            CompletableFuture<InetAddress[]> result,
            AtomicInteger failures,
            CompletableFuture<InetAddress[]> lookup
    ) {
        lookup.whenComplete((addresses, error) -> {
            if (error == null && addresses != null && addresses.length > 0) {
                result.complete(addresses);
                return;
            }
            if (failures.incrementAndGet() >= 2) {
                result.complete(new InetAddress[0]);
            }
        });
    }

    private static CompletableFuture<InetAddress[]> successfulAddresses(DnsLookup lookup, String host) {
        if (lookup == null) {
            return CompletableFuture.failedFuture(new UnknownHostException(host));
        }
        try {
            return lookup.lookup(host).toCompletableFuture().thenCompose(addresses -> {
                if (addresses == null || addresses.length == 0) {
                    return CompletableFuture.failedFuture(new UnknownHostException(host));
                }
                return CompletableFuture.completedFuture(addresses);
            });
        } catch (Exception ex) {
            return CompletableFuture.failedFuture(ex);
        }
    }

    HotspotDnsResolver(
            int timeoutMillis,
            int cacheTtlMillis,
            int cacheMaxEntries,
            DnsLookup lookup
    ) {
        this.timeoutMillis = positive(timeoutMillis, DEFAULT_TIMEOUT_MILLIS);
        this.lookup = lookup;
        this.cache = Caffeine.newBuilder()
                .maximumSize(positive(cacheMaxEntries, DEFAULT_CACHE_MAX_ENTRIES))
                .expireAfterWrite(
                        positive(cacheTtlMillis, DEFAULT_CACHE_TTL_MILLIS),
                        TimeUnit.MILLISECONDS
                )
                .build();
    }

    @Override
    public InetAddress[] resolve(String host) throws UnknownHostException {
        String normalizedHost = normalizeHost(host);
        if (normalizedHost.isBlank()) {
            throw unknownHost(host, "DNS host 为空", null);
        }
        if (InetAddresses.isInetAddress(normalizedHost)) {
            return new InetAddress[]{InetAddresses.forString(normalizedHost)};
        }
        Resolution resolution = cache.get(
                normalizedHost,
                key -> lookupResolution(key)
        );
        if (resolution == null || resolution.addresses().length == 0) {
            throw unknownHost(
                    normalizedHost,
                    resolution == null ? "DNS 未返回地址" : resolution.failureMessage(),
                    resolution == null ? null : resolution.failure()
            );
        }
        return resolution.addresses();
    }

    @Override
    public String resolveCanonicalHostname(String host) throws UnknownHostException {
        String normalizedHost = normalizeHost(host);
        if (normalizedHost.isBlank()) {
            throw unknownHost(host, "DNS host 为空", null);
        }
        return normalizedHost;
    }

    private Resolution lookupResolution(String host) {
        CompletableFuture<InetAddress[]> future = null;
        try {
            future = lookup.lookup(host).toCompletableFuture();
            InetAddress[] addresses = future.get(timeoutMillis, TimeUnit.MILLISECONDS);
            if (addresses == null || addresses.length == 0) {
                return Resolution.failed("DNS 未返回 A 或 AAAA 地址", null);
            }
            return Resolution.success(addresses);
        } catch (Exception ex) {
            if (future != null) {
                future.cancel(true);
            }
            return Resolution.failed("DNS 查询失败或超时", unwrap(ex));
        }
    }

    private static String normalizeHost(String host) {
        String value = JsonPayloads.valueOrEmpty(host).strip();
        if (value.startsWith("[") && value.endsWith("]")) {
            value = value.substring(1, value.length() - 1);
        }
        if (value.isBlank() || InetAddresses.isInetAddress(value)) {
            return value;
        }
        try {
            return IDN.toASCII(value, IDN.USE_STD3_ASCII_RULES).toLowerCase();
        } catch (IllegalArgumentException ex) {
            return "";
        }
    }

    private static UnknownHostException unknownHost(
            String host,
            String detail,
            Throwable cause
    ) {
        UnknownHostException failure = new UnknownHostException(
                JsonPayloads.valueOrEmpty(host) + ": " + JsonPayloads.valueOrEmpty(detail)
        );
        if (cause != null) {
            failure.initCause(cause);
        }
        return failure;
    }

    private static Throwable unwrap(Throwable error) {
        Throwable current = error;
        while ((current instanceof CompletionException
                || current instanceof java.util.concurrent.ExecutionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    private static int positive(int value, int fallback) {
        return value > 0 ? value : fallback;
    }

    @FunctionalInterface
    interface DnsLookup {

        CompletionStage<InetAddress[]> lookup(String host) throws Exception;
    }

    private static final class DnsJavaLookup implements DnsLookup {

        private final LookupSession session;

        private DnsJavaLookup(
                int timeoutMillis,
                int cacheTtlMillis,
                int cacheMaxEntries
        ) {
            ExtendedResolver resolver = new ExtendedResolver();
            resolver.setTimeout(Duration.ofMillis(timeoutMillis));
            resolver.setRetries(1);
            org.xbill.DNS.Cache dnsCache = new org.xbill.DNS.Cache();
            dnsCache.setMaxEntries(cacheMaxEntries);
            dnsCache.setMaxCache(Math.max(1, cacheTtlMillis / 1000));
            dnsCache.setMaxNCache(Math.max(1, Math.min(30, cacheTtlMillis / 1000)));
            this.session = LookupSession.builder()
                    .resolver(resolver)
                    .cache(dnsCache)
                    .defaultHostsFileParser()
                    .cycleResults(false)
                    .build();
        }

        @Override
        public CompletionStage<InetAddress[]> lookup(String host) throws Exception {
            Name name = Name.fromString(host, Name.root);
            CompletableFuture<List<InetAddress>> ipv4 = lookupAddresses(name, Type.A);
            CompletableFuture<List<InetAddress>> ipv6 = lookupAddresses(name, Type.AAAA);
            return CompletableFuture.allOf(ipv4, ipv6)
                    .thenApply(ignored -> {
                        LinkedHashSet<InetAddress> addresses = new LinkedHashSet<>();
                        addresses.addAll(ipv4.join());
                        addresses.addAll(ipv6.join());
                        return addresses.toArray(InetAddress[]::new);
                    });
        }

        private CompletableFuture<List<InetAddress>> lookupAddresses(Name name, int type) {
            return session.lookupAsync(name, type)
                    .thenApply(this::addresses)
                    .exceptionally(ignored -> List.of())
                    .toCompletableFuture();
        }

        private List<InetAddress> addresses(LookupResult result) {
            if (result == null || result.getRecords() == null) {
                return List.of();
            }
            ArrayList<InetAddress> addresses = new ArrayList<>();
            for (Record record : result.getRecords()) {
                if (record instanceof ARecord ipv4) {
                    addresses.add(ipv4.getAddress());
                } else if (record instanceof AAAARecord ipv6) {
                    addresses.add(ipv6.getAddress());
                }
            }
            return List.copyOf(addresses);
        }
    }

    private static final class SystemDnsLookup implements DnsLookup {

        private final Executor mgrAsyncExecutor;

        private SystemDnsLookup(Executor mgrAsyncExecutor) {
            this.mgrAsyncExecutor = mgrAsyncExecutor == null ? Runnable::run : mgrAsyncExecutor;
        }

        @Override
        public CompletionStage<InetAddress[]> lookup(String host) {
            return CompletableFuture.supplyAsync(() -> {
                try {
                    return InetAddress.getAllByName(host);
                } catch (UnknownHostException ex) {
                    throw new CompletionException(ex);
                }
            }, mgrAsyncExecutor);
        }
    }

    private record Resolution(
            InetAddress[] resolvedAddresses,
            String failureMessage,
            Throwable failure
    ) {

        private Resolution {
            resolvedAddresses = resolvedAddresses == null
                    ? new InetAddress[0]
                    : resolvedAddresses.clone();
            failureMessage = JsonPayloads.valueOrEmpty(failureMessage);
        }

        private static Resolution success(InetAddress[] addresses) {
            return new Resolution(addresses, "", null);
        }

        private static Resolution failed(String message, Throwable failure) {
            return new Resolution(new InetAddress[0], message, failure);
        }

        @Override
        public InetAddress[] resolvedAddresses() {
            return resolvedAddresses.clone();
        }

        private InetAddress[] addresses() {
            return resolvedAddresses();
        }
    }
}
