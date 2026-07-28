package com.pip.studio.module.external.hotspot;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotPayloadDigestTest {

    @Test
    void sha256HexReturnsStableFullDigest() {
        assertThat(HotspotPayloadDigest.sha256Hex("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void shortSha256ReturnsConfiguredPrefixAndSkipsBlankPayload() {
        assertThat(HotspotPayloadDigest.shortSha256("abc", 24))
                .isEqualTo("ba7816bf8f01cfea414140de");
        assertThat(HotspotPayloadDigest.shortSha256("   ", 24)).isBlank();
    }

    @Test
    void hexDigestSupportsPublicSignatureAlgorithms() {
        assertThat(HotspotPayloadDigest.hexDigest("SHA-1", "abc"))
                .isEqualTo("a9993e364706816aba3e25717850c26c9cd0d89d");
        assertThat(HotspotPayloadDigest.hexDigest("MD5", "abc"))
                .isEqualTo("900150983cd24fb0d6963f7d28e17f72");
    }
}
