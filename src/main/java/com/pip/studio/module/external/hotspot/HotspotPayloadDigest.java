package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * 热点外部载荷摘要策略，统一生成原始响应指纹、内容 hash 和公开签名摘要。
 */
final class HotspotPayloadDigest {

    /**
     * 热点原始载荷短指纹默认长度。
     */
    private static final int DEFAULT_SHORT_DIGEST_LENGTH = 24;
    /**
     * SHA-256 摘要算法名。
     */
    private static final String SHA_256_ALGORITHM = "SHA-256";

    private HotspotPayloadDigest() {
    }

    /**
     * 生成完整 SHA-256 十六进制摘要。
     *
     * @param value 原始文本
     * @return 完整 SHA-256 摘要
     */
    public static String sha256Hex(String value) {
        return hexDigest(SHA_256_ALGORITHM, value);
    }

    /**
     * 生成默认长度的 SHA-256 短摘要。空白载荷不生成指纹。
     *
     * @param value 原始文本
     * @return 默认长度短摘要
     */
    public static String shortSha256(String value) {
        return shortSha256(value, DEFAULT_SHORT_DIGEST_LENGTH);
    }

    /**
     * 生成指定长度的 SHA-256 短摘要。空白载荷不生成指纹。
     *
     * @param value     原始文本
     * @param maxLength 最大摘要长度
     * @return 短摘要
     */
    public static String shortSha256(String value, int maxLength) {
        String text = JsonPayloads.valueOrEmpty(value);
        if (text.isBlank()) {
            return "";
        }
        String digest = sha256Hex(text);
        if (maxLength <= 0 || digest.length() <= maxLength) {
            return digest;
        }
        return digest.substring(0, maxLength);
    }

    /**
     * 按指定算法生成十六进制摘要。
     *
     * @param algorithm 摘要算法名
     * @param value     原始文本
     * @return 十六进制摘要
     */
    public static String hexDigest(String algorithm, String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance(JsonPayloads.valueOrEmpty(algorithm).strip());
            byte[] bytes = JsonPayloads.valueOrEmpty(value).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (Exception ex) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, ex);
        }
    }
}
