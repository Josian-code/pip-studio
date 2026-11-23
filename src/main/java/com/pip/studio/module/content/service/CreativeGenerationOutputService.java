package com.pip.studio.module.content.service;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.type.LogicalType;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.CreationMethodEnum;
import com.pip.studio.common.enums.CreationSourceKindEnum;
import com.pip.studio.common.enums.CreativeSourceScopeEnum;
import com.pip.studio.common.enums.ModelCallObservationStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.ai.model.dto.ManagedTextStepResultDTO;
import com.pip.studio.module.ai.model.dto.TextModelInvocationDTO;
import com.pip.studio.module.content.model.dto.CreativeArticleOutputDTO;
import com.pip.studio.module.content.service.production.ArticleProductionStrategy;
import com.pip.studio.module.content.model.dto.CreativeFrozenInputDTO;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import jakarta.validation.Validator;
import org.commonmark.node.HtmlBlock;
import org.commonmark.node.HtmlInline;
import org.commonmark.node.Image;
import org.commonmark.node.Link;
import org.commonmark.node.Node;
import org.commonmark.parser.Parser;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/** 校验生成结构和已读来源引用；不渲染、不联网、不声称事实或版权审查完成。 */
@Service
public class CreativeGenerationOutputService {
    /** 输出 JSON 字符上限，包含转义开销。 */
    private static final int MAX_OUTPUT_CHARS = 1_500_000;
    /** AST 节点预算，防止复杂 Markdown 占用无界资源。 */
    private static final int MAX_AST_NODES = 50000;
    /** 本文本协议只接受完整正常停止。 */
    private static final String COMPLETE_STOP = "stop";
    /** 链接只允许公开网页协议；这里只校验语法，不下载。 */
    private static final Set<String> LINK_SCHEMES = Set.of("http", "https");

    private final ObjectMapper mapper;
    private final Validator validator;
    private final ContentDocumentService documentService;
    private final Parser markdownParser = Parser.builder().build();

    public CreativeGenerationOutputService(ObjectMapper mapper, Validator validator, ContentDocumentService documentService) {
        this.mapper = mapper.copy().disable(MapperFeature.ALLOW_COERCION_OF_SCALARS);
        this.mapper.coercionConfigFor(LogicalType.Textual)
                .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail);
        this.validator = validator;
        this.documentService = documentService;
    }

    /**
     * 校验一次实际模型返回，拒绝截断、围栏包裹、错误形式和虚构来源编号。
     *
     * @param input 原不可变生成输入，不以当前 Brief 重建
     * @param result AI Owner 返回的真实调用观测及独立计量状态
     * @return 可作为候选保存的结构，计量未知仍须独立展示，不把文本成功当作免费
     */
    public CreativeArticleOutputDTO validate(CreativeFrozenInputDTO input, ManagedTextStepResultDTO result) {
        if (input == null || result == null) {
            throw new BusinessException(Code.CREATIVE_GENERATION_OUTPUT_INVALID);
        }
        if (result.failure() != null) {
            throw new BusinessException(result.failure());
        }
        if (result.invocation() == null || result.metering() == null || result.metering().step() == null) {
            throw new BusinessException(Code.CREATIVE_GENERATION_OUTPUT_INVALID);
        }
        return validateWorkspace(input, result.invocation());
    }

    /** 校验用户配置模型的真实完整返回，复用相同来源证据与正文约束，不创建作品或调用模型。 */
    public CreativeArticleOutputDTO validateWorkspace(CreativeFrozenInputDTO input, TextModelInvocationDTO result) {
        if (input == null || result == null) throw new BusinessException(Code.CREATIVE_GENERATION_OUTPUT_INVALID);
        var evidence = result.evidence();
        String reply = result.reply();
        if (evidence == null || evidence.callStatus() != ModelCallObservationStatusEnum.RETURNED
                || !evidence.completeResponseObserved() || !evidence.finishObserved()
                || !COMPLETE_STOP.equals(evidence.finishReason()) || reply == null || reply.length() > MAX_OUTPUT_CHARS) {
            throw new BusinessException(Code.CREATIVE_GENERATION_OUTPUT_INVALID);
        }
        try {
            CreativeArticleOutputDTO output = mapper.readerFor(CreativeArticleOutputDTO.class)
                    .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .with(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                    .with(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
                    .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT).readValue(reply);
            if (output == null || !validator.validate(output).isEmpty() || output.contentType() != CreationContentTypeEnum.ARTICLE) {
                throw new BusinessException(Code.CREATIVE_GENERATION_OUTPUT_INVALID);
            }
            validateFactReferences(input, output);
            documentService.validate(document(input, output), true);
            var ordinals = new HashSet<Integer>();
            for (var thinking : output.sourceThinking()) {
                if (thinking.sourceOrdinal() >= input.input().sources().size() || !ordinals.add(thinking.sourceOrdinal())
                        || input.source() == null || input.source().scopes().stream().noneMatch(scope ->
                            scope.ordinal() == thinking.sourceOrdinal()
                            && scope.readableScope() != CreativeSourceScopeEnum.UNAVAILABLE
                            && scope.readableScope() != CreativeSourceScopeEnum.MEDIA_REFERENCE)) {
                    throw new BusinessException(Code.CREATIVE_GENERATION_OUTPUT_INVALID);
                }
            }
            if (Stream.concat(output.verificationNotes().stream(), output.sourceThinking().stream().map(thinking -> thinking.structure()))
                    .anyMatch(text -> text.indexOf('\0') >= 0 || !StandardCharsets.UTF_8.newEncoder().canEncode(text))) {
                throw new BusinessException(Code.CREATIVE_GENERATION_OUTPUT_INVALID);
            }
            if (input.input().creationMethod() == CreationMethodEnum.REPLICA) {
                boolean confirmedMethod = input.input().replicaMethod() != null
                        && composeStep(input) != null
                        && (ArticleProductionStrategy.ARTICLE_PROMPT_VERSION.equals(
                            composeStep(input).promptVersion())
                            || ArticleProductionStrategy.ANALYZED_ARTICLE_PROMPT_VERSION.equals(
                                composeStep(input).promptVersion())
                            || ArticleProductionStrategy.ROLE_ARTICLE_PROMPT_VERSION.equals(
                                composeStep(input).promptVersion())
                            || ArticleProductionStrategy.LOCATED_ARTICLE_PROMPT_VERSION.equals(
                                composeStep(input).promptVersion())
                            || ArticleProductionStrategy.MEDIA_ARTICLE_PROMPT_VERSION.equals(
                                composeStep(input).promptVersion())
                            || ArticleProductionStrategy.DEFAULTS_ARTICLE_PROMPT_VERSION.equals(
                                composeStep(input).promptVersion())
                            || ArticleProductionStrategy.OVERRIDE_MEDIA_ARTICLE_PROMPT_VERSION.equals(
                                composeStep(input).promptVersion())
                            || ArticleProductionStrategy.FACT_ARTICLE_PROMPT_VERSION.equals(
                                composeStep(input).promptVersion())
                            || ArticleProductionStrategy.PLANNED_ARTICLE_PROMPT_VERSION.equals(composeStep(input).promptVersion())
                            || ArticleProductionStrategy.RESEARCH_ARTICLE_PROMPT_VERSION.equals(composeStep(input).promptVersion())
                            || ArticleProductionStrategy.FOCUSED_ARTICLE_PROMPT_VERSION.equals(composeStep(input).promptVersion()));
                if (confirmedMethod ? !ordinals.isEmpty()
                        : ordinals.stream().noneMatch(ordinal ->
                            input.input().sources().get(ordinal).kind() == CreationSourceKindEnum.LINK)) {
                    throw new BusinessException(Code.CREATIVE_GENERATION_OUTPUT_INVALID);
                }
            }
            validateMarkdown(output.markdown());
            return output;
        } catch (JsonProcessingException | IllegalArgumentException | BusinessException exception) {
            throw new BusinessException(Code.CREATIVE_GENERATION_OUTPUT_INVALID);
        }
    }

    /** 所有定位只在原冻结 Prompt 的证据上验证，不拿后来变化的来源给模型输出补证明。 */
    private void validateFactReferences(CreativeFrozenInputDTO input, CreativeArticleOutputDTO output) throws JsonProcessingException {
        var step = composeStep(input);
        boolean located = step != null && ArticleProductionStrategy.LOCATED_ARTICLE_OUTPUT_CONTRACT
                .equals(step.outputContract());
        if (!located) {
            if (output.factReferences() != null) throw new BusinessException(Code.CREATIVE_GENERATION_OUTPUT_INVALID);
            return;
        }
        if (output.factReferences() == null || input.source() == null) {
            throw new BusinessException(Code.CREATIVE_GENERATION_OUTPUT_INVALID);
        }
        var data = mapper.readTree(step.userPrompt());
        var sources = data.path("sources");
        if (!sources.isArray() || sources.size() != input.input().sources().size()) {
            throw new BusinessException(Code.CREATIVE_GENERATION_OUTPUT_INVALID);
        }
        var seen = new HashSet<String>();
        for (var ref : output.factReferences()) {
            if (ref.sourceOrdinal() >= sources.size() || ref.end() <= ref.start()
                    || ref.end() - ref.start() != ref.excerpt().length() || !output.markdown().contains(ref.claim())
                    || !seen.add(ref.sourceOrdinal() + ":" + ref.start() + ":" + ref.end() + ":" + ref.claim())
                    || ref.excerpt().indexOf('\0') >= 0 || ref.claim().indexOf('\0') >= 0
                    || !StandardCharsets.UTF_8.newEncoder().canEncode(ref.excerpt())
                    || !StandardCharsets.UTF_8.newEncoder().canEncode(ref.claim())) {
                throw new BusinessException(Code.CREATIVE_GENERATION_OUTPUT_INVALID);
            }
            var source = sources.get(ref.sourceOrdinal());
            if (source.path("ordinal").asInt(-1) != ref.sourceOrdinal()
                    || "visualReference".equals(source.path("role").asText())) {
                throw new BusinessException(Code.CREATIVE_GENERATION_OUTPUT_INVALID);
            }
            boolean matched = false;
            for (var fragment : source.path("locatedFragments")) {
                int start = fragment.path("start").asInt(-1);
                int end = fragment.path("end").asInt(-1);
                String text = fragment.path("text").asText("");
                if (start >= 0 && end - start == text.length() && ref.start() >= start && ref.end() <= end
                        && text.substring(ref.start() - start, ref.end() - start).equals(ref.excerpt())) matched = true;
            }
            if (!matched) throw new BusinessException(Code.CREATIVE_GENERATION_OUTPUT_INVALID);
        }
    }

    /**
     * 构造平台中立候选正文，摘要不从平台字段或原草稿暗中推断。
     *
     * @param input 已核实的原目标形式
     * @param output 已校验模型结构
     * @return 纯文字候选，不含平台 HTML 或媒体字节
     */
    public ContentDocumentDTO document(CreativeFrozenInputDTO input, CreativeArticleOutputDTO output) {
        return document(input, output, null);
    }

    /** 第一阶段规划是独立真实结果，不能由正文模型自述或由账号画像补造。 */
    public ContentDocumentDTO document(CreativeFrozenInputDTO input, CreativeArticleOutputDTO output, JsonNode contentPlan) {
        ArticleContentPlanService.validate(contentPlan);
        return new ContentDocumentDTO(ContentDocumentService.SCHEMA_VERSION, CreationContentTypeEnum.ARTICLE,
                input.input().presentationSubtype(), output.title(), "", output.markdown(), List.of(), null, null, contentPlan);
    }

    private CreativeFrozenInputDTO.TextStep composeStep(CreativeFrozenInputDTO input) {
        return input.textSteps().stream().filter(step -> ArticleProductionStrategy.ARTICLE_STEP_KEY.equals(step.stepKey()))
                .findFirst().orElse(null);
    }

    private void validateMarkdown(String markdown) {
        var pending = new ArrayDeque<Node>();
        pending.push(markdownParser.parse(markdown));
        int visited = 0;
        while (!pending.isEmpty()) {
            Node node = pending.pop();
            if (++visited > MAX_AST_NODES || node instanceof Image || node instanceof HtmlInline || node instanceof HtmlBlock) {
                throw new BusinessException(Code.CREATIVE_GENERATION_OUTPUT_INVALID);
            }
            if (node instanceof Link link) {
                URI uri = URI.create(link.getDestination());
                if (!LINK_SCHEMES.contains(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
                    throw new BusinessException(Code.CREATIVE_GENERATION_OUTPUT_INVALID);
                }
            }
            for (Node child = node.getLastChild(); child != null; child = child.getPrevious()) {
                pending.push(child);
            }
        }
    }
}
