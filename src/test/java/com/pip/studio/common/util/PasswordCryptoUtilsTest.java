package com.pip.studio.common.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PasswordCryptoUtilsTest {

    @Test
    void encryptsAndDecryptsPasswordDigestWithSm4() {
        String digest = "0cef1fb10f60529028a71f58e54ed07b";

        String encrypted = PasswordCryptoUtils.encryptPasswordDigest(digest);

        assertThat(encrypted).startsWith("SM4:");
        assertThat(encrypted).doesNotContain(digest);
        assertThat(PasswordCryptoUtils.decryptPasswordDigest(encrypted)).isEqualTo(digest);
    }

    @Test
    void acceptsLegacyPlainMd5DigestForMigration() {
        String digest = "0cef1fb10f60529028a71f58e54ed07b";

        assertThat(PasswordCryptoUtils.decryptPasswordDigest(digest)).isEqualTo(digest);
        assertThat(PasswordCryptoUtils.isEncryptedPasswordDigest(digest)).isFalse();
    }

    @Test
    void matchesLegacyPlainPasswordByClientDigest() {
        String digest = "0cef1fb10f60529028a71f58e54ed07b";

        assertThat(PasswordCryptoUtils.matchesPasswordDigest("Password1!", digest)).isTrue();
    }

    @Test
    void rejectsPlainPasswordAsTransportDigest() {
        assertThat(PasswordCryptoUtils.normalizePasswordDigest("Password1!")).isEmpty();
        assertThat(PasswordCryptoUtils.isPasswordDigest("Password1!")).isFalse();
    }
}
