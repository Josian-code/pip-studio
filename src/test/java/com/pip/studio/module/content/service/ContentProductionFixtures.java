package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.module.ai.service.ManagedImageStepQuoteService;
import com.pip.studio.module.ai.service.ManagedTextModelInvocationService;
import com.pip.studio.module.content.model.dto.CreativeFrozenInputDTO;
import com.pip.studio.module.content.service.production.ArticleProductionStrategy;
import com.pip.studio.module.content.service.production.ImageProductionStrategy;
import com.pip.studio.module.content.service.production.ImageProductionRetryService;
import com.pip.studio.module.content.service.production.ContentProductionRegistry;
import com.pip.studio.module.content.service.document.ArticleDocumentCodec;
import com.pip.studio.module.content.service.document.ImageDocumentCodec;
import com.pip.studio.module.content.service.document.ContentDocumentCodecRegistry;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import static org.mockito.Mockito.mock;

/** 固定迁移前 v1 格式/Prompt 的人工兼容资产，不是生产存量或供应商联调证据。 */
final class ContentProductionFixtures implements AutoCloseable {
    final ObjectMapper mapper = new ObjectMapper();
    final ValidatorFactory validation = Validation.buildDefaultValidatorFactory();
    final ContentDocumentService documents = new ContentDocumentService(mapper, validation.getValidator(),
            new ContentDocumentCodecRegistry(List.of(new ArticleDocumentCodec(new ContentRichTextService()), new ImageDocumentCodec())));
    // 仅调用真实 frozenInputHash；空运行依赖确保本资产不能误触发供应商或计量动作。
    final ManagedTextModelInvocationService textHash = new ManagedTextModelInvocationService(
            null, null, null, null, null, null, mapper, validation.getValidator());
    final ManagedImageStepQuoteService imageHash = new ManagedImageStepQuoteService(null, null, null, mapper, validation.getValidator());
    final ArticleProductionStrategy article = new ArticleProductionStrategy(textHash,
            mock(CreativeGenerationOutputService.class), mapper, validation.getValidator(), org.mockito.Mockito.mock(com.pip.studio.module.ai.service.WorkspaceTextModelInvocationService.class));
    final ImageProductionStrategy image = new ImageProductionStrategy(imageHash, null, null, null,
            mock(ImageProductionRetryService.class), documents, null, mapper, validation.getValidator());
    final ContentProductionRegistry registry = new ContentProductionRegistry(List.of(article, image));

    String raw(String type) throws Exception {
        try (var stream = Objects.requireNonNull(getClass().getResourceAsStream(
                "/creation-fixtures/creative-frozen-v1-" + type + ".json"))) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    CreativeFrozenInputDTO input(String type) throws Exception { return mapper.readValue(raw(type), CreativeFrozenInputDTO.class); }
    @Override public void close() { validation.close(); }
}
