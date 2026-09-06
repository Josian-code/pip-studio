package com.pip.studio.module.inspiration.service.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.config.HotspotFetchProperties;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.material.service.ObjectStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 热点失败证据服务，只保存公共来源的脱敏加密短期样本。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class HotspotFailureEvidenceService {

    /**
     * 单个失败证据最大明文字节数，超过该值不保存，避免证据仓被异常大响应占满。
     */
    private static final int MAX_EVIDENCE_BYTES = 512 * 1024;
    /**
     * 读取加密证据时允许的最大对象字节数，包含协议头、随机数和认证标签。
     */
    private static final int MAX_ENCRYPTED_EVIDENCE_BYTES = MAX_EVIDENCE_BYTES + 1024;
    /**
     * 失败证据默认保留时长。
     */
    public static final Duration EVIDENCE_TTL = Duration.ofHours(24);
    /**
     * AES-GCM 随机数长度，单位字节。
     */
    private static final int GCM_NONCE_BYTES = 12;
    /**
     * AES-GCM 认证标签长度，单位 bit。
     */
    private static final int GCM_TAG_BITS = 128;
    /**
     * 加密对象协议头，用于拒绝把普通对象误当作失败证据解密。
     */
    private static final byte[] EVIDENCE_MAGIC = "PIP-HOTSPOT-EVIDENCE-V1\n".getBytes(StandardCharsets.US_ASCII);
    /**
     * 失败证据对象存储业务场景。
     */
    private static final String EVIDENCE_CATEGORY = "hotspot/failure-evidence";
    /**
     * 脱敏占位值。
     */
    private static final String REDACTED = "[REDACTED]";
    /**
     * 敏感字段名。匹配到非空值时，来源按私有来源处理或响应字段被脱敏。
     */
    private static final Pattern SENSITIVE_NAME = Pattern.compile(
            "(?i)^(authorization|proxy-authorization|cookie|set-cookie|token|access[_-]?token|"
                    + "refresh[_-]?token|api[_-]?key|apikey|secret|client[_-]?secret|password|passwd|credential)$"
    );
    /**
     * 文本型响应中的敏感赋值脱敏规则。
     */
    private static final Pattern SENSITIVE_ASSIGNMENT = Pattern.compile(
            "(?i)(authorization|proxy-authorization|cookie|set-cookie|access[_-]?token|refresh[_-]?token|"
                    + "api[_-]?key|apikey|client[_-]?secret|password|passwd|secret|token)"
                    + "(\\s*[=:]\\s*[\"']?)([^\\s\"'&,;<>}]+)"
    );
    /**
     * Bearer 凭据脱敏规则。
     */
    private static final Pattern BEARER_TOKEN = Pattern.compile("(?i)\\bBearer\\s+[A-Za-z0-9._~+/=-]+");
    /**
     * URL 查询串中的敏感参数脱敏规则。
     */
    private static final Pattern SENSITIVE_QUERY_PARAM = Pattern.compile(
            "(?i)([?&](?:token|access_token|refresh_token|api_key|apikey|secret|password|key)=)[^&#\\s\"']+"
    );
    /**
     * 允许保存的文本响应内容类型。
     */
    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "application/json",
            "application/feed+json",
            "application/xml",
            "application/rss+xml",
            "application/atom+xml",
            "application/rdf+xml",
            "application/xhtml+xml",
            "text/json",
            "text/xml",
            "text/html",
            "text/plain",
            "application/javascript",
            "text/javascript"
    );

    private final ObjectStorageService objectStorageService;
    private final HotspotFetchProperties fetchProperties;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();
    private com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService configService;

    /** 新证据有效期与保留任务使用同一个系统策略。 */
    @org.springframework.beans.factory.annotation.Autowired
    public void setConfigService(com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService service) {
        this.configService = service;
    }

    /**
     * 保存公共来源的脱敏失败证据。私有来源、未配置加密密钥、超限和非文本响应均直接跳过。
     *
     * @param channel     失败渠道
     * @param payload     原始响应字节
     * @param contentType 响应内容类型
     * @return 失败证据元数据；未保存时返回空元数据
     */
    public EvidenceMetadata capture(
            TbInspirationChannel channel,
            byte[] payload,
            String contentType
    ) {
        if (!enabled() || !isPublicEvidenceSource(channel) || payload == null
                || payload.length == 0 || payload.length > MAX_EVIDENCE_BYTES) {
            return EvidenceMetadata.empty();
        }
        String normalizedContentType = normalizedContentType(contentType, payload);
        if (normalizedContentType.isBlank()) {
            return EvidenceMetadata.empty();
        }
        try {
            byte[] sanitized = sanitizePayload(payload, normalizedContentType);
            if (sanitized.length == 0 || sanitized.length > MAX_EVIDENCE_BYTES) {
                return EvidenceMetadata.empty();
            }
            String payloadHash = sha256(sanitized);
            byte[] encrypted = encrypt(sanitized);
            ObjectStorageService.StoredObject stored = objectStorageService.uploadDeduplicatedBytes(
                    BasicConstant.SYSTEM_WORKSPACE_ID,
                    EVIDENCE_CATEGORY,
                    payloadHash,
                    ".evidence",
                    "application/octet-stream",
                    encrypted
            );
            if (stored == null || JsonPayloads.text(stored.storageKey()).isBlank()) {
                return EvidenceMetadata.empty();
            }
            return new EvidenceMetadata(
                    stored.storageKey(),
                    payloadHash,
                    sanitized.length,
                    normalizedContentType,
                    Instant.now(clock).plus(configService == null ? EVIDENCE_TTL
                            : Duration.ofDays(configService.integer("retention", "failureEvidenceDays"))).toString()
            );
        } catch (Exception ex) {
            log.warn("热点失败证据保存失败，已降级为仅记录结构化诊断。", ex);
            return EvidenceMetadata.empty();
        }
    }

    /**
     * 读取并解密服务端可信失败证据，供完全离线 Replay 使用。
     *
     * @param storageKey 数据库存储的失败证据 Key
     * @return 解密后的脱敏响应字节
     */
    public byte[] readDecryptedEvidence(String storageKey) {
        if (!enabled()) {
            throw new BusinessException(Code.OBJECT_STORAGE_READ_FAILED, "热点失败证据功能未启用");
        }
        byte[] encrypted = objectStorageService.readTrustedBytes(
                storageKey,
                MAX_ENCRYPTED_EVIDENCE_BYTES
        );
        try {
            return decrypt(encrypted);
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(Code.OBJECT_STORAGE_READ_FAILED, "热点失败证据解密失败", ex);
        }
    }

    private boolean enabled() {
        return fetchProperties != null
                && fetchProperties.isFailureEvidenceEnabled()
                && !JsonPayloads.text(fetchProperties.getFailureEvidenceEncryptionKey()).isBlank();
    }

    private boolean isPublicEvidenceSource(TbInspirationChannel channel) {
        if (channel == null
                || channel.getWorkspaceId() != null
                || !"system".equalsIgnoreCase(JsonPayloads.text(channel.getSourceScope()))
                || !JsonPayloads.text(channel.getCredentialProfileKey()).isBlank()) {
            return false;
        }
        String authMode = JsonPayloads.text(channel.getAuthMode()).toLowerCase(Locale.ROOT);
        if (!authMode.isBlank() && !Set.of("none", "public", "anonymous").contains(authMode)) {
            return false;
        }
        return !containsSensitiveConfig(JsonPayloads.parseJson(channel.getConfigJson()));
    }

    private boolean containsSensitiveConfig(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return false;
        }
        if (node.isArray()) {
            for (JsonNode child : node) {
                if (containsSensitiveConfig(child)) {
                    return true;
                }
            }
            return false;
        }
        if (!node.isObject()) {
            return false;
        }
        Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            if (SENSITIVE_NAME.matcher(JsonPayloads.valueOrEmpty(field.getKey()).strip()).matches()
                    && !JsonPayloads.nodeText(field.getValue()).isBlank()) {
                return true;
            }
            if (containsSensitiveConfig(field.getValue())) {
                return true;
            }
        }
        return false;
    }

    private String normalizedContentType(String contentType, byte[] payload) {
        String normalized = JsonPayloads.valueOrEmpty(contentType)
                .split(";", 2)[0]
                .strip()
                .toLowerCase(Locale.ROOT);
        if (ALLOWED_CONTENT_TYPES.contains(normalized)
                || normalized.endsWith("+json")
                || normalized.endsWith("+xml")) {
            return normalized;
        }
        String leading = new String(
                payload,
                0,
                Math.min(payload.length, 256),
                StandardCharsets.UTF_8
        ).stripLeading().toLowerCase(Locale.ROOT);
        if (leading.startsWith("{") || leading.startsWith("[")) {
            return "application/json";
        }
        if (leading.startsWith("<!doctype html") || leading.startsWith("<html")) {
            return "text/html";
        }
        if (leading.startsWith("<")) {
            return "application/xml";
        }
        return "";
    }

    private byte[] sanitizePayload(byte[] payload, String contentType) {
        String text = new String(payload, StandardCharsets.UTF_8);
        if (contentType.contains("json")) {
            JsonNode root = JsonPayloads.parseJson(text);
            if (root != null) {
                redactJson(root);
                text = JsonPayloads.toJsonString(root);
            }
        }
        text = BEARER_TOKEN.matcher(text).replaceAll("Bearer " + REDACTED);
        text = SENSITIVE_ASSIGNMENT.matcher(text).replaceAll("$1$2" + REDACTED);
        text = SENSITIVE_QUERY_PARAM.matcher(text).replaceAll("$1" + REDACTED);
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private void redactJson(JsonNode node) {
        if (node instanceof ObjectNode objectNode) {
            Iterator<Map.Entry<String, JsonNode>> fields = objectNode.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> field = fields.next();
                if (SENSITIVE_NAME.matcher(JsonPayloads.valueOrEmpty(field.getKey()).strip()).matches()) {
                    objectNode.put(field.getKey(), REDACTED);
                } else {
                    redactJson(field.getValue());
                }
            }
            return;
        }
        if (node instanceof ArrayNode arrayNode) {
            arrayNode.forEach(this::redactJson);
        }
    }

    private byte[] encrypt(byte[] plaintext) throws Exception {
        byte[] nonce = new byte[GCM_NONCE_BYTES];
        secureRandom.nextBytes(nonce);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(
                Cipher.ENCRYPT_MODE,
                encryptionKey(),
                new GCMParameterSpec(GCM_TAG_BITS, nonce)
        );
        byte[] ciphertext = cipher.doFinal(plaintext);
        return ByteBuffer.allocate(EVIDENCE_MAGIC.length + nonce.length + ciphertext.length)
                .put(EVIDENCE_MAGIC)
                .put(nonce)
                .put(ciphertext)
                .array();
    }

    private byte[] decrypt(byte[] encrypted) throws Exception {
        if (encrypted == null || encrypted.length <= EVIDENCE_MAGIC.length + GCM_NONCE_BYTES) {
            throw new BusinessException(Code.OBJECT_STORAGE_READ_FAILED, "热点失败证据格式无效");
        }
        ByteBuffer buffer = ByteBuffer.wrap(encrypted);
        byte[] magic = new byte[EVIDENCE_MAGIC.length];
        buffer.get(magic);
        if (!MessageDigest.isEqual(magic, EVIDENCE_MAGIC)) {
            throw new BusinessException(Code.OBJECT_STORAGE_READ_FAILED, "热点失败证据协议版本无效");
        }
        byte[] nonce = new byte[GCM_NONCE_BYTES];
        buffer.get(nonce);
        byte[] ciphertext = new byte[buffer.remaining()];
        buffer.get(ciphertext);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(
                Cipher.DECRYPT_MODE,
                encryptionKey(),
                new GCMParameterSpec(GCM_TAG_BITS, nonce)
        );
        return cipher.doFinal(ciphertext);
    }

    private SecretKeySpec encryptionKey() throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(JsonPayloads.valueOrEmpty(fetchProperties.getFailureEvidenceEncryptionKey())
                        .getBytes(StandardCharsets.UTF_8));
        return new SecretKeySpec(digest, "AES");
    }

    private String sha256(byte[] value) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value));
    }

    /**
     * 失败证据数据库元数据，不包含公开 URL、请求 Header、原始正文或加密密钥。
     *
     * @param storageKey  对象存储稳定 Key
     * @param payloadHash 脱敏明文 SHA-256
     * @param sizeBytes   脱敏明文字节数
     * @param contentType 原响应内容类型
     * @param expiresAt   证据到期时间
     */
    public record EvidenceMetadata(
            String storageKey,
            String payloadHash,
            long sizeBytes,
            String contentType,
            String expiresAt
    ) {

        public EvidenceMetadata {
            storageKey = JsonPayloads.text(storageKey);
            payloadHash = JsonPayloads.text(payloadHash);
            sizeBytes = Math.max(0L, sizeBytes);
            contentType = JsonPayloads.text(contentType);
            expiresAt = JsonPayloads.text(expiresAt);
        }

        /**
         * 判断证据是否已成功保存。
         *
         * @return 是否包含对象 Key
         */
        public boolean available() {
            return !storageKey.isBlank();
        }

        /**
         * 转换为采集记录允许持久化的最小诊断 JSON。
         *
         * @return 只包含证据 Key、摘要、大小、类型和到期时间的 JSON
         */
        public String diagnosticJson() {
            if (!available()) {
                return "{}";
            }
            ObjectNode root = JsonPayloads.objectNode();
            ObjectNode evidence = root.putObject("failureEvidence");
            evidence.put("storageKey", storageKey);
            evidence.put("payloadHash", payloadHash);
            evidence.put("sizeBytes", sizeBytes);
            evidence.put("contentType", contentType);
            evidence.put("expiresAt", expiresAt);
            return JsonPayloads.toJsonString(root);
        }

        private static EvidenceMetadata empty() {
            return new EvidenceMetadata("", "", 0L, "", "");
        }
    }
}
