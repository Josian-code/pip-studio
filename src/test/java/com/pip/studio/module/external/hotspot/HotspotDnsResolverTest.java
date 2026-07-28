package com.pip.studio.module.external.hotspot;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HotspotDnsResolverTest {

    @Test
    void reusesPinnedResolutionForValidationAndConnection() throws Exception {
        AtomicInteger lookups = new AtomicInteger();
        InetAddress publicAddress = InetAddress.getByName("93.184.216.34");
        HotspotDnsResolver resolver = new HotspotDnsResolver(
                200,
                60000,
                32,
                host -> {
                    lookups.incrementAndGet();
                    return CompletableFuture.completedFuture(new InetAddress[]{publicAddress});
                }
        );

        InetAddress[] validationAddresses = resolver.resolve("Example.COM");
        InetAddress[] connectionAddresses = resolver.resolve("example.com");

        assertThat(lookups).hasValue(1);
        assertThat(validationAddresses).containsExactly(publicAddress);
        assertThat(connectionAddresses).containsExactly(publicAddress);
        assertThat(connectionAddresses).isNotSameAs(validationAddresses);
    }

    @Test
    void enforcesHardTimeoutAndNegativeCachesTheFailure() {
        AtomicInteger lookups = new AtomicInteger();
        HotspotDnsResolver resolver = new HotspotDnsResolver(
                80,
                60000,
                32,
                host -> {
                    lookups.incrementAndGet();
                    return new CompletableFuture<>();
                }
        );

        assertThatThrownBy(() -> org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(
                Duration.ofSeconds(1),
                () -> resolver.resolve("timeout.example")
        )).isInstanceOf(UnknownHostException.class);
        assertThatThrownBy(() -> resolver.resolve("timeout.example"))
                .isInstanceOf(UnknownHostException.class);
        assertThat(lookups).hasValue(1);
    }

    @Test
    void parsesIpLiteralWithoutDnsLookup() throws Exception {
        AtomicInteger lookups = new AtomicInteger();
        HotspotDnsResolver resolver = new HotspotDnsResolver(
                100,
                60000,
                32,
                host -> {
                    lookups.incrementAndGet();
                    return CompletableFuture.completedFuture(new InetAddress[0]);
                }
        );

        assertThat(resolver.resolve("198.18.1.11"))
                .singleElement()
                .extracting(InetAddress::getHostAddress)
                .isEqualTo("198.18.1.11");
        assertThat(lookups).hasValue(0);
    }

    @Test
    void fallsBackWhenThePrimaryResolverReturnsNoAddress() throws Exception {
        InetAddress fallbackAddress = InetAddress.getByName("103.102.202.144");
        HotspotDnsResolver.DnsLookup lookup = HotspotDnsResolver.firstSuccessfulLookup(
                host -> CompletableFuture.completedFuture(new InetAddress[0]),
                host -> CompletableFuture.completedFuture(new InetAddress[]{fallbackAddress})
        );
        HotspotDnsResolver resolver = new HotspotDnsResolver(
                200,
                60000,
                32,
                lookup
        );

        assertThat(resolver.resolve("www.kuaishou.com"))
                .containsExactly(fallbackAddress);
    }
}
