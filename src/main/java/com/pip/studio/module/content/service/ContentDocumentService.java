package com.pip.studio.module.content.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.type.LogicalType;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.service.document.ContentDocumentCodecRegistry;
import com.pip.studio.module.content.model.dto.CreativeCandidateProvenanceDTO;
import com.pip.studio.module.content.model.dto.CreativeGenerationRequestDTO;
import jakarta.validation.Validator;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/** 中立正文的版本化值校验与原样编码；不渲染 HTML、不访问媒体、不做事实或版权判断。 */
@Service
public class ContentDocumentService {
    /** 原 Markdown 正文版本；中立作品头与既有生成引用仍保持此版本，不随富文本递增。 */
    public static final int SCHEMA_VERSION = 1;
    /** 结构化图文版本；作品头、生成请求与归因版本仍各自保持 1。 */
    public static final int RICH_SCHEMA_VERSION = 2;
    /** 富文本与不可变图片证据版本；不是作品头、生成请求或平台载荷版本。 */
    public static final int MEDIA_SCHEMA_VERSION = 3;
    /** 图片组原件与配文版本；不能把贴图规划 JSON 当作完成的图片。 */
    public static final int IMAGE_SCHEMA_VERSION = 4;
    /** 可播放视频成品版本；脚本/分镜不使用此版本。 */
    public static final int VIDEO_SCHEMA_VERSION = 5;
    /** 可播放音频成品版本；音频文稿不使用此版本。 */
    public static final int AUDIO_SCHEMA_VERSION = 6;
    /** 与旧 html/markdown/stickerPostJson 区分的图文存储格式。 */
    public static final String CONTENT_FORMAT = "neutralArticleJson";
    /** 图片组的中立存储格式，不是平台图集协议。 */
    public static final String IMAGE_CONTENT_FORMAT = "neutralImageJson";
    /** 原样 JSON 文本最大字符数，包含 JSON 转义开销。 */
    private static final int MAX_DOCUMENT_CHARS = 1_500_000;
    private final ObjectMapper objectMapper;
    private final Validator validator;
    private final ContentDocumentCodecRegistry codecRegistry;

    public ContentDocumentService(ObjectMapper objectMapper, Validator validator, ContentDocumentCodecRegistry codecRegistry) {
        this.objectMapper = objectMapper.copy().disable(MapperFeature.ALLOW_COERCION_OF_SCALARS);
        this.objectMapper.coercionConfigFor(LogicalType.Textual)
                .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail);
        this.validator = validator;
        this.codecRegistry = codecRegistry;
    }

    /**
     * 校验中立正文；允许工作稿为空，冻结时标题与正文必须非空。
     *
     * @param document 用户或生成候选的明确值，不从平台模板推断
     * @param freezing 是否用于不可变成品
     * @return 原值，不截断、裁剪、换标题或静默删除内容
     */
    public ContentDocumentDTO validate(ContentDocumentDTO document, boolean freezing) {
        if (document == null || !validator.validate(document).isEmpty()) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        var codec = codecRegistry.resolve(document);
        if (document.contentPlan() != null) {
            if (document.contentType() != com.pip.studio.common.enums.CreationContentTypeEnum.ARTICLE) {
                throw new BusinessException(Code.CONTENT_REVISION_INVALID);
            }
            try {
                ArticleContentPlanService.validate(document.contentPlan());
            } catch (BusinessException exception) {
                throw new BusinessException(Code.CONTENT_REVISION_INVALID);
            }
        }
        for (String text : List.of(document.title(), document.summary(), document.markdown())) {
            if (text.indexOf('\0') >= 0 || !StandardCharsets.UTF_8.newEncoder().canEncode(text)) {
                throw new BusinessException(Code.CONTENT_REVISION_INVALID);
            }
        }
        codec.validate(document, freezing);
        return document;
    }

    /**
     * 校验是否可以进入当前版本的中立作品工作区。
     * 视频/音频 Codec 仅保留未来文档契约；没有真实生产策略时不得创建空工作区。
     */
    public ContentDocumentDTO validateCreationTarget(ContentDocumentDTO document, boolean freezing) {
        var value = validate(document, freezing);
        var codec = codecRegistry.resolve(value);
        if (!codec.supportsCreationWorkspace()) {
            throw new BusinessException(Code.CONTENT_TYPE_UNAVAILABLE);
        }
        return value;
    }

    /** 工作稿入口的非冻结校验。 */
    public ContentDocumentDTO validateCreationTarget(ContentDocumentDTO document) {
        return validateCreationTarget(document, false);
    }

    /** 内容存储格式由已注册的精确文档组合决定，未知类型明确拒绝。 */
    public String contentFormat(ContentDocumentDTO document) {
        return codecRegistry.resolve(document).contentFormat();
    }

    /**
     * 使用项目 Jackson 原样编码正文或有明确类型的请求身份，不进行媒体访问。
     *
     * @param value 由内容 Owner 构造的值
     * @return 有界 JSON 文本；持久化后按原文本计算摘要
     */
    public String encode(Object value) {
        try {
            String json = objectMapper.writeValueAsString(value);
            if (json.length() > MAX_DOCUMENT_CHARS) {
                throw new BusinessException(Code.CONTENT_REVISION_INVALID);
            }
            return json;
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
    }

    /**
     * 读取原样正文，先核对原摘要再解析；不重新格式化或使用最新默认。
     *
     * @param json 原存储载荷
     * @param expectedHash 原样 UTF-8 SHA-256
     * @return 已校验的中立正文，仍是未渲染的不可信内容
     */
    public ContentDocumentDTO read(String json, String expectedHash) {
        if (json == null || json.length() > MAX_DOCUMENT_CHARS || !Objects.equals(hash(json), expectedHash)) {
            throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        }
        try {
            ContentDocumentDTO document = objectMapper.readerFor(ContentDocumentDTO.class)
                    .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .with(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                    .with(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
                    .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT).readValue(json);
            return validate(document, false);
        } catch (JsonProcessingException | IllegalArgumentException | BusinessException exception) {
            throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        }
    }

    /**
     * 计算原文本摘要；此摘要不忽略标题、格式和空白，不是跨作品重复检测指纹。
     *
     * @param json 已编码文本
     * @return UTF-8 SHA-256
     */
    public String hash(String json) {
        return DigestUtil.sha256Hex(json);
    }

    /**
     * 读取候选原样归因，先核对摘要，字段关系由版本 Owner 进一步校验。
     *
     * @param json 原归因文本，不含 Prompt 或模型秘密
     * @param expectedHash 原样 SHA-256
     * @return 原引用和模型说明；不重查或更换最新输入
     */
    public CreativeCandidateProvenanceDTO readGeneration(String json, String expectedHash) {
        if (json == null || json.length() > MAX_DOCUMENT_CHARS || !Objects.equals(hash(json), expectedHash)) {
            throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        }
        try {
            CreativeCandidateProvenanceDTO value = objectMapper.readerFor(CreativeCandidateProvenanceDTO.class)
                    .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .with(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                    .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT).readValue(json);
            if (value == null || !validator.validate(value).isEmpty()
                    || (value.factReferences() == null) != (value.factSourceSnapshotId() == null)
                    || !Objects.equals(value.scopeHash(), hash(encode(value.request())))
                    || value.sourceThinking().stream().map(thinking -> thinking.sourceOrdinal()).distinct().count()
                        != value.sourceThinking().size()
                    || Stream.concat(value.verificationNotes().stream(), value.sourceThinking().stream().map(thinking -> thinking.structure()))
                        .anyMatch(text -> text.indexOf('\0') >= 0 || !StandardCharsets.UTF_8.newEncoder().canEncode(text))) {
                throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
            }
            if (value.factReferences() != null && value.factReferences().stream().anyMatch(ref ->
                    ref.end() <= ref.start() || ref.end() - ref.start() != ref.excerpt().length()
                    || ref.excerpt().indexOf('\0') >= 0 || ref.claim().indexOf('\0') >= 0
                    || !StandardCharsets.UTF_8.newEncoder().canEncode(ref.excerpt())
                    || !StandardCharsets.UTF_8.newEncoder().canEncode(ref.claim()))) {
                throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
            }
            return value;
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        }
    }

    /**
     * 严格读取 Command 的生成引用；禁止数字/字符串等隐式转换，不读取当前编辑状态。
     *
     * @param json 内容 Owner 原样编码的有界请求
     * @return 原不可变输入和工作基线
     */
    public CreativeGenerationRequestDTO readGenerationRequest(String json) {
        if (json == null || json.length() > MAX_DOCUMENT_CHARS) {
            throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        }
        try {
            CreativeGenerationRequestDTO value = objectMapper.readerFor(CreativeGenerationRequestDTO.class)
                    .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .with(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                    .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT).readValue(json);
            if (value == null || !validator.validate(value).isEmpty()) {
                throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
            }
            return value;
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        }
    }
}
