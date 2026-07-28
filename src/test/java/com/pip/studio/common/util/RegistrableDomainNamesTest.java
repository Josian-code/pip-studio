package com.pip.studio.common.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RegistrableDomainNamesTest {

    @Test
    void resolvesPublicSuffixAwareConcurrencyKeys() {
        assertThat(RegistrableDomainNames.resolve("api.news.example.co.uk")).isEqualTo("example.co.uk");
        assertThat(RegistrableDomainNames.resolve("assets.foo.github.io")).isEqualTo("foo.github.io");
        assertThat(RegistrableDomainNames.resolve("127.0.0.1")).isEqualTo("127.0.0.1");
        assertThat(RegistrableDomainNames.resolve("localhost")).isEqualTo("localhost");
    }
}
