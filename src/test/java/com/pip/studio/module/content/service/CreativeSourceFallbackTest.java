package com.pip.studio.module.content.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.*;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.CreativeSourceInputDTO;
import com.pip.studio.module.external.webpage.client.CreationWebpageClient;
import com.pip.studio.module.external.webpage.model.dto.CreationWebpageResponseDTO;
import com.pip.studio.module.inspiration.model.dto.*;
import com.pip.studio.module.inspiration.service.content.OriginalContentFetchService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class CreativeSourceFallbackTest {
    private final OriginalContentFetchService originals = mock(OriginalContentFetchService.class);
    private final CreationWebpageClient webpages = mock(CreationWebpageClient.class);
    private final CreativeSourceReaderService reader = new CreativeSourceReaderService(null, originals, webpages, null);
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder().workspaceId(11L).operatorUserId(12L).build();
    private final CreativeSourceInputDTO source = new CreativeSourceInputDTO(CreationSourceKindEnum.INSPIRATION,
            null, 21L, null, null, null, null, null, null, null);
    private static final String URL = "https://example.org/article";

    @Test void attemptsOriginalThenKeepsItsTextAndInspirationIdentity() {
        content(CreativeSourceScopeEnum.SUMMARY, "已有摘要");
        when(webpages.fetch(URL)).thenReturn(new CreationWebpageResponseDTO(URL, "text/html",
                "<title>原文标题</title><article><p>第一段正文</p><p>第二段正文</p></article>", "a".repeat(64), 100));
        var result = reader.read(context, source, 0, CreativeSourceReaderService.FETCHING_READER_VERSION);
        assertThat(result.input()).isEqualTo(source);
        assertThat(result.readableScope()).isEqualTo(CreativeSourceScopeEnum.EXTRACTED_TEXT);
        assertThat(result.fragments().getFirst().text()).contains("第一段正文", "第二段正文");
    }

    @Test void networkFailureOrLoginShellPreservesExistingSummary() {
        content(CreativeSourceScopeEnum.SUMMARY, "用户已看到的摘要");
        when(webpages.fetch(URL)).thenThrow(new BusinessException(Code.WEBPAGE_FETCH_FAILED));
        var result = reader.read(context, source, 0, CreativeSourceReaderService.FETCHING_READER_VERSION);
        assertThat(result.readableScope()).isEqualTo(CreativeSourceScopeEnum.SUMMARY);
        assertThat(result.fragments().getFirst().text()).isEqualTo("用户已看到的摘要");
        doReturn(new CreationWebpageResponseDTO(URL, "text/html",
                "<title>请登录</title><form>登录后查看</form>", "a".repeat(64), 50)).when(webpages).fetch(URL);
        assertThat(reader.read(context, source, 0, CreativeSourceReaderService.FETCHING_READER_VERSION).fragments())
                .isEqualTo(result.fragments());
    }

    @Test void existingBodyNeedsNoFetchAndPermissionFailureIsNeverDowngraded() {
        content(CreativeSourceScopeEnum.EXTRACTED_TEXT, "完整正文");
        reader.read(context, source, 0, CreativeSourceReaderService.FETCHING_READER_VERSION);
        verifyNoInteractions(webpages);
        when(originals.creationContent(context, null, 21L)).thenThrow(new BusinessException(Code.CREATIVE_SOURCE_INVALID));
        assertThatThrownBy(() -> reader.read(context, source, 0, CreativeSourceReaderService.FETCHING_READER_VERSION))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(webpages);
    }

    @Test void historicalReaderKeepsItsOriginalSummaryWithoutNewNetworkCalls() {
        content(CreativeSourceScopeEnum.SUMMARY, "历史摘要");
        var result = reader.read(context, source, 0, CreativeSourceReaderService.LOCATED_READER_VERSION);
        assertThat(result.readableScope()).isEqualTo(CreativeSourceScopeEnum.SUMMARY);
        verifyNoInteractions(webpages);
    }

    @Test void videoPageShellCannotBePromotedToTranscribedMediaContent() {
        when(originals.creationContent(context, null, 21L)).thenReturn(new InspirationSourceContentDTO(
                new InspirationCreationRefDTO(null, 21L, "视频标题", "video"), URL,
                CreativeSourceScopeEnum.SUMMARY, "视频描述", false, false));
        var result = reader.read(context, source, 0, CreativeSourceReaderService.FETCHING_READER_VERSION);
        assertThat(result.readableScope()).isEqualTo(CreativeSourceScopeEnum.SUMMARY);
        assertThat(result.warnings()).contains(CreativeSourceWarningEnum.MEDIA_NOT_READ);
        verifyNoInteractions(webpages);
    }

    private void content(CreativeSourceScopeEnum scope, String text) {
        when(originals.creationContent(context, null, 21L)).thenReturn(new InspirationSourceContentDTO(
                new InspirationCreationRefDTO(21L, 22L, "来源标题", "article"), URL, scope, text, false, false));
    }
}
