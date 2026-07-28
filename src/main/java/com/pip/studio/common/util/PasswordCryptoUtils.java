package com.pip.studio.common.util;

import cn.hutool.crypto.SmUtil;
import cn.hutool.crypto.symmetric.SM4;
import com.pip.studio.common.constant.BasicConstant;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * 密码摘要加解密工具，负责前端 MD5 摘要的服务端存储保护。
 */
public final class PasswordCryptoUtils {

    /**
     * 加密密码摘要的存储前缀。
     */
    private static final String PASSWORD_CIPHER_PREFIX = "SM4:";

    /**
     * 前端传输密码的 32 位小写 MD5 摘要格式。
     */
    private static final Pattern PASSWORD_MD5_DIGEST_PATTERN = Pattern.compile("^[a-f0-9]{32}$");

    /**
     * 禁止创建密码加密工具实例。
     */
    private PasswordCryptoUtils() {
    }

    /**
     * 判断字符串是否为前端密码 MD5 摘要。
     *
     * @param value 待判断字符串
     * @return 是否是合法摘要
     */
    public static boolean isPasswordDigest(String value) {
        return !normalizePasswordDigest(value).isBlank();
    }

    /**
     * 归一化前端传输的密码摘要。
     *
     * @param value 原始摘要
     * @return 合法时返回小写摘要，否则返回空字符串
     */
    public static String normalizePasswordDigest(String value) {
        String text = TextValues.trimToEmpty(value).toLowerCase();
        return PASSWORD_MD5_DIGEST_PATTERN.matcher(text).matches() ? text : "";
    }

    /**
     * 使用国密 SM4 对密码 MD5 摘要做对称加密。
     *
     * @param passwordDigest 前端传输的 32 位小写 MD5 摘要
     * @return 带前缀的密文
     */
    public static String encryptPasswordDigest(String passwordDigest) {
        String digest = normalizePasswordDigest(passwordDigest);
        if (digest.isBlank()) {
            throw new IllegalArgumentException("password digest must be 32 lowercase md5 chars");
        }
        byte[] encrypted = sm4().encrypt(digest.getBytes(StandardCharsets.UTF_8));
        return PASSWORD_CIPHER_PREFIX + Base64.getEncoder().encodeToString(encrypted);
    }

    /**
     * 解密数据库中的密码摘要；兼容历史未加密 MD5 摘要。
     *
     * @param storedPasswordDigest 数据库存储值
     * @return 解密后的 MD5 摘要，非法时返回空字符串
     */
    public static String decryptPasswordDigest(String storedPasswordDigest) {
        String stored = TextValues.trimToEmpty(storedPasswordDigest);
        if (stored.isBlank()) {
            return "";
        }
        if (!stored.startsWith(PASSWORD_CIPHER_PREFIX)) {
            return normalizePasswordDigest(stored);
        }
        try {
            String cipherText = stored.substring(PASSWORD_CIPHER_PREFIX.length());
            byte[] encrypted = Base64.getDecoder().decode(cipherText);
            String digest = new String(sm4().decrypt(encrypted), StandardCharsets.UTF_8);
            return normalizePasswordDigest(digest);
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    /**
     * 比对客户端 MD5 摘要和数据库存储值；兼容历史明文密码并支持登录后升级。
     *
     * @param storedPasswordDigest 数据库存储值
     * @param clientPasswordDigest 客户端传输的密码 MD5 摘要
     * @return 是否匹配
     */
    public static boolean matchesPasswordDigest(String storedPasswordDigest, String clientPasswordDigest) {
        String clientDigest = normalizePasswordDigest(clientPasswordDigest);
        if (clientDigest.isBlank()) {
            return false;
        }
        String storedDigest = decryptPasswordDigest(storedPasswordDigest);
        if (clientDigest.equals(storedDigest)) {
            return true;
        }

        String stored = TextValues.trimToEmpty(storedPasswordDigest);
        if (stored.isBlank() || stored.startsWith(PASSWORD_CIPHER_PREFIX) || isPasswordDigest(stored)) {
            return false;
        }
        return clientDigest.equals(md5Hex(stored));
    }

    /**
     * 判断存储值是否已经是 SM4 加密格式。
     *
     * @param storedPasswordDigest 数据库存储值
     * @return 是否已加密
     */
    public static boolean isEncryptedPasswordDigest(String storedPasswordDigest) {
        return TextValues.trimToEmpty(storedPasswordDigest).startsWith(PASSWORD_CIPHER_PREFIX);
    }

    private static SM4 sm4() {
        return SmUtil.sm4(BasicConstant.USER_PASSWORD_SM4_KEY.getBytes(StandardCharsets.UTF_8));
    }

    private static String md5Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("MD5 algorithm is unavailable", exception);
        }
    }
}
