package com.pip.studio.module.account.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.type.LogicalType;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformConfigManifestDTO;
import com.pip.studio.module.account.model.dto.PlatformConfigPackageDTO;
import com.pip.studio.module.account.model.dto.PlatformConfigImportResultDTO;
import jakarta.validation.Validator;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Map;

/**
 * 有界可移植清单编码。复用 Jackson 与既有规则编译器，不新增 Schema 引擎。
 * 专用 mapper 不改变普通 MVC/历史规则的序列化行为。
 */
@Service
public class PlatformConfigPackageCodec {
    /** 整包 UTF-8 上限 1 MiB，解码前检查。 */
    public static final int MAX_PACKAGE_BYTES = 1024 * 1024;
    /** 可移植清单的格式版本。 */
    public static final int FORMAT_VERSION = 1;
    /** 可携带受控协议绑定规则的清单版本，旧包保留格式 1。 */
    public static final int PROTOCOL_FORMAT_VERSION = 2;
    /** JSON 解析深度预算，覆盖受限规则的 12 层 Schema。 */
    private static final int MAX_DEPTH = 32;
    /** 单字符串最多 128 Ki 字符，不能把文件或原文作为配置。 */
    private static final int MAX_STRING_LENGTH = 128 * 1024;
    private final JsonMapper mapper;
    private final Validator validator;
    private final PlatformRuleValidationService rules;
    private final PlatformEvidenceService evidence;

    /** 初始化隔离的严格解析器；拒绝重复键、未知字段、标量强转和尾随 JSON。 */
    public PlatformConfigPackageCodec(Validator validator, PlatformRuleValidationService rules,
                                     PlatformEvidenceService evidence) {
        this.validator = validator;
        this.rules = rules;
        this.evidence = evidence;
        var factory = JsonFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(MAX_DEPTH)
                        .maxStringLength(MAX_STRING_LENGTH).build()).build();
        mapper = JsonMapper.builder(factory)
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                        DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                        DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES,
                        DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES,
                        DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
                .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
                .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).build();
        mapper.coercionConfigFor(LogicalType.Textual)
                .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail);
    }

    /**
     * 严格解析及校验外部配置包，并重算完整性摘要；不保存、不联网。
     *
     * @param json 原始 JSON，不能先用宽松解析器解码后再传入
     * @return 编译后的独立规格快照；数组顺序有意义，对象键顺序无意义
     */
    public PlatformConfigPackageDTO read(String json) {
        requireSize(json);
        try {
            var tree = mapper.readTree(json);
            // 严格 creator 校验继续约束旧字段，仅补新可空字段；编码时会省略 null，原 Hash 不变。
            for (var scene : tree.path("manifest").path("scenes")) {
                if (scene.path("rule") instanceof ObjectNode rule) {
                    require(rule.path("schemaVersion").asInt() != PlatformRuleValidationService.SCHEMA_VERSION
                            || !rule.has("protocolBinding"), "规则 v1 必须省略协议绑定字段");
                    if (!rule.has("protocolBinding")) rule.putNull("protocolBinding");
                    if (rule.path("protocolBinding") instanceof ObjectNode binding && !binding.has("applicationKey")) {
                        binding.putNull("applicationKey");
                    }
                }
            }
            var value = mapper.treeToValue(tree, PlatformConfigPackageDTO.class);
            require(value != null && validator.validate(value).isEmpty(), "配置包字段缺失或超出限制");
            var normalized = create(value.manifest());
            require(normalized.packageHash().equals(value.packageHash()), "配置包摘要不匹配");
            return normalized;
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw new BusinessException(Code.PLATFORM_CONFIG_PACKAGE_INVALID, "配置包 JSON 或字段类型无效");
        }
    }

    /**
     * 为明确选出的目录/规则生成清单，不自动导出整个目录或租户内容。
     *
     * @param manifest 全局配置与未核实公开引用
     * @return 带规范摘要的完整封套
     */
    public PlatformConfigPackageDTO create(PlatformConfigManifestDTO manifest) {
        require(manifest != null && validator.validate(manifest).isEmpty()
                && (manifest.formatVersion() == FORMAT_VERSION || manifest.formatVersion() == PROTOCOL_FORMAT_VERSION),
                "不支持的清单版本或字段");
        var sceneKeys = new HashSet<String>();
        var scenes = manifest.scenes().stream().map(scene -> {
            require(sceneKeys.add(scene.sceneKey()) && scene.sceneKey().startsWith(manifest.platformKey() + ".")
                    && scene.deliveryAction().getDeliveryMode() == scene.deliveryMode(), "场景身份重复或交付组合无效");
            var references = new HashSet<PlatformConfigManifestDTO.ReferenceDTO>();
            scene.references().forEach(reference -> {
                require(references.add(reference), "公开引用重复");
                evidence.validateReference(reference.sourceType(), reference.sourceReference());
            });
            var spec = rules.compile(scene.rule()).spec();
            require(manifest.formatVersion() != FORMAT_VERSION || spec.schemaVersion() == PlatformRuleValidationService.SCHEMA_VERSION,
                    "规则 v2 必须使用配置包格式 v2");
            return new PlatformConfigManifestDTO.SceneDTO(scene.sceneKey(), scene.name().strip(), scene.contentType(),
                    scene.presentationSubtype(), scene.deliveryMode(), scene.deliveryAction(), spec,
                    java.util.List.copyOf(scene.references()));
        }).toList();
        var selectedKeys = sceneKeys;
        manifest.resources().dictionaries().forEach(resource -> require(
                resource.sceneKey() == null || selectedKeys.contains(resource.sceneKey()),
                "字典资源必须属于配置包中的场景或平台全局范围"));
        manifest.resources().mediaPolicies().forEach(resource -> require(
                selectedKeys.contains(resource.sceneKey()), "媒体资源必须属于配置包中的场景"));
        manifest.resources().styleTemplates().forEach(resource -> require(
                selectedKeys.contains(resource.sceneKey())
                        && resource.platformKey().equals(manifest.platformKey()),
                "样式资源必须属于目标平台的配置场景"));
        var normalized = new PlatformConfigManifestDTO(manifest.formatVersion(), manifest.platformKey(),
                manifest.name().strip(), scenes, manifest.resources());
        var result = new PlatformConfigPackageDTO(normalized, hash(normalized));
        requireSize(encode(result));
        return result;
    }

    /**
     * 将已校验的配置/回执编码为有序 Map JSON，不降级为空对象。
     *
     * @param value 当前配置协议值
     * @return 无副作用的规范 JSON
     */
    public String encode(Object value) {
        try {
            return mapper.writeValueAsString(mapper.convertValue(value, Map.class));
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw new BusinessException(Code.PLATFORM_CONFIG_PACKAGE_INVALID, "配置包无法规范化");
        }
    }

    /** 计算本配置协议值的 SHA-256；不作为任意 JSON/JCS 或真实性签名使用。 */
    public String hash(Object value) {
        return DigestUtil.sha256Hex(encode(value));
    }

    /** 读取服务端保存的导入回执；异常必须暴露为数据冲突，不能返回伪造成功。 */
    public PlatformConfigImportResultDTO readResult(String json) {
        requireSize(json);
        try {
            return mapper.readValue(json, PlatformConfigImportResultDTO.class);
        } catch (JsonProcessingException e) {
            throw new BusinessException(Code.PLATFORM_CONFIG_RECEIPT_INVALID);
        }
    }

    private void requireSize(String json) {
        require(json != null && !json.isBlank() && json.length() <= MAX_PACKAGE_BYTES
                && json.getBytes(StandardCharsets.UTF_8).length <= MAX_PACKAGE_BYTES, "配置包为空或超过 1 MiB");
    }

    private void require(boolean condition, String message) {
        if (!condition) {
            throw new BusinessException(Code.PLATFORM_CONFIG_PACKAGE_INVALID, message);
        }
    }
}
