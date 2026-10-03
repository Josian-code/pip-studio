package com.pip.studio.config.security;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * JDK AES-GCM 存储封装，不实现密码学算法或业务权限。
 * 现有密码工具限定 MD5 摘要且使用固定密钥，热点证据加密属于其他业务，均不能复用其密钥和格式。
 */
@Component
public class CredentialCipher {
    /** 当前认证加密存储协议，修改算法或封装时必须升级。 */
    public static final String FORMAT = "aes256_gcm_v1";
    /** 密钥长度，单位：字节。 */
    private static final int KEY_BYTES = 32;
    /** 每次加密独立生成的随机 nonce 长度，单位：字节。 */
    private static final int NONCE_BYTES = 12;
    /** GCM 认证标签长度，单位：位。 */
    private static final int TAG_BITS = 128;
    /** 认证标签长度，单位：字节。 */
    private static final int TAG_BYTES = TAG_BITS / Byte.SIZE;
    /** 单条秘密最大 UTF-8 长度，单位：字节，覆盖后续 OAuth 凭据。 */
    private static final int MAX_SECRET_BYTES = 65_536;
    /** 存储 Base64 最大字符数，解码前限制异常历史数据内存占用。 */
    private static final int MAX_CIPHER_CHARACTERS = 4 * ((MAX_SECRET_BYTES + NONCE_BYTES + TAG_BYTES + 2) / 3);
    /** 当前 JDK 标准加密转换名称。 */
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    /** 密钥算法名称。 */
    private static final String KEY_ALGORITHM = "AES";
    /** 密钥标识只允许部署可稳定绑定的非秘密字符。 */
    private static final Pattern KEY_ID_PATTERN = Pattern.compile("[a-z0-9][a-z0-9_-]{0,63}");

    private final CredentialEncryptionProperties properties;
    private final SecureRandom secureRandom = new SecureRandom();

    public CredentialCipher(CredentialEncryptionProperties properties) {
        this.properties = properties;
    }

    /**
     * 读取当前可用写密钥的标识；配置缺失时拒绝，不使用默认密钥。
     *
     * @return 非秘密密钥标识，不发生外部请求
     */
    public String activeKeyId() {
        String id = properties.getActiveKeyId();
        requireKey(id);
        return id;
    }

    /**
     * 只检查某密钥是否已部署，不解密业务数据。
     *
     * @param keyId 存储中的密钥标识
     * @return 对应密钥格式和长度合法时为 true
     */
    public boolean hasKey(String keyId) {
        try {
            requireKey(keyId);
            return true;
        } catch (BusinessException exception) {
            return false;
        }
    }

    /**
     * 使用明确密钥和随机 nonce 加密，关联数据用于绑定租户、账号和凭据用途。
     *
     * @param plaintext 仅限当前调用内的秘密
     * @param keyId 已冻结的写密钥标识
     * @param authenticatedContext 由 Owner 构造且无歧义编码的非秘密上下文
     * @return nonce、密文及认证标签拼接后的 Base64，不包含密钥
     */
    public String encrypt(String plaintext, String keyId, byte[] authenticatedContext) {
        requireContext(authenticatedContext);
        if (plaintext == null || plaintext.isBlank() || plaintext.length() > MAX_SECRET_BYTES) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        byte[] bytes = plaintext.getBytes(StandardCharsets.UTF_8);
        try {
            if (bytes.length > MAX_SECRET_BYTES) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            }
            byte[] nonce = new byte[NONCE_BYTES];
            secureRandom.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, requireKey(keyId), new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(authenticatedContext);
            byte[] encrypted = cipher.doFinal(bytes);
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(nonce.length + encrypted.length)
                    .put(nonce).put(encrypted).array());
        } catch (GeneralSecurityException exception) {
            // 不把供应商异常、密钥或原文放进可持久化业务错误。
            throw new BusinessException(Code.SECRET_ENCRYPTION_UNAVAILABLE);
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }

    /**
     * 读取指定版本密文并验证关联数据；格式、标签或密钥不符时拒绝，不尝试旧明文。
     *
     * @param encrypted 存储 Base64
     * @param keyId 密钥版本标识
     * @param authenticatedContext 与加密时一致的绑定上下文
     * @return 短暂使用的秘密，不得序列化为业务事实
     */
    public String decrypt(String encrypted, String keyId, byte[] authenticatedContext) {
        requireContext(authenticatedContext);
        SecretKey key = requireKey(keyId);
        if (encrypted == null || encrypted.length() > MAX_CIPHER_CHARACTERS) {
            throw new BusinessException(Code.SECRET_CIPHERTEXT_INVALID);
        }
        byte[] plaintext = null;
        try {
            byte[] payload = Base64.getDecoder().decode(encrypted);
            if (payload.length <= NONCE_BYTES + TAG_BYTES
                    || payload.length > MAX_SECRET_BYTES + NONCE_BYTES + TAG_BYTES) {
                throw new BusinessException(Code.SECRET_CIPHERTEXT_INVALID);
            }
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key,
                    new GCMParameterSpec(TAG_BITS, Arrays.copyOfRange(payload, 0, NONCE_BYTES)));
            cipher.updateAAD(authenticatedContext);
            plaintext = cipher.doFinal(payload, NONCE_BYTES, payload.length - NONCE_BYTES);
            return new String(plaintext, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException exception) {
            throw new BusinessException(Code.SECRET_CIPHERTEXT_INVALID);
        } finally {
            if (plaintext != null) {
                Arrays.fill(plaintext, (byte) 0);
            }
        }
    }

    private SecretKey requireKey(String keyId) {
        if (keyId == null || !KEY_ID_PATTERN.matcher(keyId).matches() || properties.getKeys() == null) {
            throw new BusinessException(Code.SECRET_ENCRYPTION_UNAVAILABLE);
        }
        String encoded = properties.getKeys().get(keyId);
        byte[] decoded = null;
        try {
            if (encoded == null || encoded.isBlank()) {
                throw new BusinessException(Code.SECRET_ENCRYPTION_UNAVAILABLE);
            }
            decoded = Base64.getDecoder().decode(encoded);
            if (decoded.length != KEY_BYTES) {
                throw new BusinessException(Code.SECRET_ENCRYPTION_UNAVAILABLE);
            }
            return new SecretKeySpec(decoded, KEY_ALGORITHM);
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(Code.SECRET_ENCRYPTION_UNAVAILABLE);
        } finally {
            if (decoded != null) {
                Arrays.fill(decoded, (byte) 0);
            }
        }
    }

    private void requireContext(byte[] context) {
        if (context == null || context.length == 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
    }
}
