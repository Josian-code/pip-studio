package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.model.dto.ContentEditTextRangeDTO;
import com.pip.studio.module.content.model.dto.ContentEditSelectionDTO;
import com.pip.studio.module.content.service.document.ArticleDocumentCodec;
import com.pip.studio.module.content.service.document.ImageDocumentCodec;
import com.pip.studio.module.content.service.document.ContentDocumentCodecRegistry;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 只校验中立正文局部补丁，不调用模型或保存作品。 */
class ContentTextSelectionPatchServiceTest {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final ValidatorFactory VALIDATION = Validation.buildDefaultValidatorFactory();
    private final ContentTextSelectionPatchService patches = new ContentTextSelectionPatchService(
            new ContentDocumentService(MAPPER, VALIDATION.getValidator(),
                    new ContentDocumentCodecRegistry(List.of(new ArticleDocumentCodec(new ContentRichTextService()),
                            new ImageDocumentCodec()))));

    @AfterAll
    static void closeValidation() {
        VALIDATION.close();
    }

    @Test void insertsAtBeginningMiddleAndEndWithoutReplacingTextOrDroppingMarks() throws Exception {
        var source = paragraph("{\"type\":\"text\",\"text\":\"原文\",\"marks\":[{\"type\":\"bold\"}]}");
        for (int offset = 0; offset <= 2; offset++) {
            var selection = new ContentEditSelectionDTO(42L, 43L, 1L, 1L, "a".repeat(64), List.of(0, 0), offset, offset, "");
            var result = patches.apply(source, selection, "插入", "insertAfter");
            assertThat(result.richText().at("/content/0/content/0/text").asText())
                    .isEqualTo("原文".substring(0, offset) + "插入" + "原文".substring(offset));
            assertThat(result.richText().at("/content/0/content/0/marks/0/type").asText()).isEqualTo("bold");
            invalid(() -> patches.apply(source, selection, "插入", "replace"));
        }
        assertThat(source.richText().at("/content/0/content/0/text").asText()).isEqualTo("原文");
    }

    @Test void emptyParagraphUsesZeroWidthRangeAndKeepsOtherParagraphs() throws Exception {
        var source = article(2, "{\"type\":\"doc\",\"content\":[{\"type\":\"paragraph\"},{\"type\":\"paragraph\",\"content\":[{\"type\":\"text\",\"text\":\"保留\"}]}]}");
        var selection = new ContentEditSelectionDTO(42L, 43L, 1L, 1L, "a".repeat(64), null, null, null, "", 2,
                new ContentEditTextRangeDTO(List.of(0), 0, 0, 0, 0));
        var result = patches.apply(source, selection, "新段落", "insertAfter");
        assertThat(result.richText().at("/content/0/content/0/text").asText()).isEqualTo("新段落");
        assertThat(result.richText().at("/content/1/content/0/text").asText()).isEqualTo("保留");
        invalid(() -> patches.apply(source, selection, "新段落", "replace"));
    }

    @Test
    void replacesOnlyTheSelectedTextInAnExactNodeWithoutMutatingTheSource() throws Exception {
        var source = article(3, "{\"type\":\"doc\",\"content\":[{\"type\":\"paragraph\",\"content\":["
                + "{\"type\":\"text\",\"text\":\"A😀B\",\"marks\":[{\"type\":\"bold\"}]},"
                + "{\"type\":\"text\",\"text\":\"尾声\"}]}]}");

        var result = patches.replace(source, List.of(0, 0), 1, 3, "😀", "想法");

        assertThat(result.richText().at("/content/0/content/0/text").asText()).isEqualTo("A想法B");
        assertThat(result.richText().at("/content/0/content/0/marks/0/type").asText()).isEqualTo("bold");
        assertThat(result.richText().at("/content/0/content/1/text").asText()).isEqualTo("尾声");
        assertThat(source.richText().at("/content/0/content/0/text").asText()).isEqualTo("A😀B");
        assertThat(result.title()).isEqualTo(source.title());
        assertThat(result.media()).isEqualTo(source.media());
    }

    @Test
    void deletingTheWholeNodeKeepsTheSurroundingDocument() throws Exception {
        var source = article(2, "{\"type\":\"doc\",\"content\":[{\"type\":\"paragraph\",\"content\":["
                + "{\"type\":\"text\",\"text\":\"删除\"},{\"type\":\"text\",\"text\":\"保留\"}]}]}");

        var result = patches.replace(source, List.of(0, 0), 0, 2, "删除", "");

        assertThat(result.richText().at("/content/0/content").size()).isEqualTo(1);
        assertThat(result.richText().at("/content/0/content/0/text").asText()).isEqualTo("保留");
    }

    @Test
    void rejectsMissingNodeNonTextNodeAndStaleSelection() throws Exception {
        var source = article(2, "{\"type\":\"doc\",\"content\":[{\"type\":\"paragraph\",\"content\":["
                + "{\"type\":\"text\",\"text\":\"原文\"}]}]}");

        invalid(() -> patches.replace(source, List.of(9, 0), 0, 1, "原", "新"));
        invalid(() -> patches.replace(source, List.of(0), 0, 1, "原", "新"));
        invalid(() -> patches.replace(source, List.of(0, 0, 0), 0, 1, "原", "新"));
        assertThatThrownBy(() -> patches.replace(source, List.of(0, 0), 0, 1, "旧", "新"))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getCodeInt())
                        .isEqualTo(Code.CONTENT_REVISION_CONFLICT.getCode()));
    }

    @Test
    void rejectsOutOfBoundsSurrogateSplitsAndInvalidOutput() throws Exception {
        var source = article(2, "{\"type\":\"doc\",\"content\":[{\"type\":\"paragraph\",\"content\":["
                + "{\"type\":\"text\",\"text\":\"A😀B\"}]}]}");

        invalid(() -> patches.replace(source, List.of(0, 0), -1, 1, "A", "新"));
        invalid(() -> patches.replace(source, List.of(0, 0), 1, 2, "?", "新"));
        invalid(() -> patches.replace(source, List.of(0, 0), 2, 3, "?", "新"));
        invalid(() -> patches.replace(source, List.of(0, 0), 0, 5, "A😀B", "新"));
        invalid(() -> patches.replace(source, List.of(0, 0), 0, 1, "A", "\uD800"));
        invalid(() -> patches.replace(source, List.of(0, 0), 0, 1, "A", "新".repeat(200_001)));
    }

    @Test
    void markdownAndImageGalleryAreNotTextSelectionTargets() throws Exception {
        var source = article(2, "{\"type\":\"doc\",\"content\":[{\"type\":\"paragraph\",\"content\":["
                + "{\"type\":\"text\",\"text\":\"原文\"}]}]}");
        var markdown = new ContentDocumentDTO(1, CreationContentTypeEnum.ARTICLE, null,
                "标题", "", "原文", List.of());
        invalid(() -> patches.replace(markdown, List.of(0, 0), 0, 1, "原", "新"));
        invalid(() -> patches.replace(new ContentDocumentDTO(4, CreationContentTypeEnum.IMAGE, "imageGallery",
                "标题", "", "", List.of()), List.of(0, 0), 0, 1, "原", "新"));
        invalid(() -> patches.replace(source, List.of(0, 0), 0, 1, "原", null));
    }

    private ContentDocumentDTO article(int version, String json) throws Exception {
        return new ContentDocumentDTO(version, CreationContentTypeEnum.ARTICLE, null,
                "标题", "摘要", "", List.of(), MAPPER.readTree(json));
    }

    @Test
    void rangeAcrossMarksKeepsEachBoundaryAndDoesNotMutateTheOriginal() throws Exception {
        var source = paragraph("{\"type\":\"text\",\"text\":\"plain\"},"
                + "{\"type\":\"text\",\"text\":\"bold\",\"marks\":[{\"type\":\"bold\"}]}");
        var original = source.richText();

        var result = patches.replaceRange(source, range(0, 3, 1, 2), "inbo", "new");

        var children = result.richText().at("/content/0/content");
        assertThat(children.size()).isEqualTo(2);
        assertThat(children.get(0).path("text").asText()).isEqualTo("planew");
        assertThat(children.get(0).has("marks")).isFalse();
        assertThat(children.get(1).path("text").asText()).isEqualTo("ld");
        assertThat(children.get(1).at("/marks/0/type").asText()).isEqualTo("bold");
        assertThat(source.richText()).isEqualTo(original);
        assertThat(result.media()).isEqualTo(source.media());
    }

    @Test
    void differentLinksAreNotInheritedButTheirCommonBoldMarkIs() throws Exception {
        var source = paragraph(linked("left", "https://example.com/a") + ","
                + linked("right", "https://example.com/b"));

        var result = patches.replaceRange(source, range(0, 2, 1, 2), "ftri", "new");

        var children = result.richText().at("/content/0/content");
        assertThat(children.size()).isEqualTo(3);
        assertThat(children.get(0).at("/marks/1/attrs/href").asText()).isEqualTo("https://example.com/a");
        assertThat(children.get(1).path("text").asText()).isEqualTo("new");
        assertThat(children.get(1).path("marks").size()).isEqualTo(1);
        assertThat(children.get(1).at("/marks/0/type").asText()).isEqualTo("bold");
        assertThat(children.get(2).at("/marks/1/attrs/href").asText()).isEqualTo("https://example.com/b");
    }

    @Test
    void wholeParagraphDeletionKeepsALegalEmptyParagraph() throws Exception {
        var source = paragraph("{\"type\":\"text\",\"text\":\"plain\"},"
                + "{\"type\":\"text\",\"text\":\"bold\",\"marks\":[{\"type\":\"bold\"}]}");

        var result = patches.replaceRange(source, range(0, 0, 1, 4), "plainbold", "");

        assertThat(result.richText().at("/content/0/type").asText()).isEqualTo("paragraph");
        assertThat(result.richText().at("/content/0/content").size()).isZero();
    }

    @Test
    void zeroLengthBoundaryDoesNotRemoveMarksFromActuallySelectedText() throws Exception {
        var source = paragraph("{\"type\":\"text\",\"text\":\"a\"},"
                + "{\"type\":\"text\",\"text\":\"bold\",\"marks\":[{\"type\":\"bold\"}]}");

        var result = patches.replaceRange(source, range(0, 1, 1, 2), "bo", "new");

        assertThat(result.richText().at("/content/0/content/0/text").asText()).isEqualTo("a");
        assertThat(result.richText().at("/content/0/content/1/text").asText()).isEqualTo("newld");
        assertThat(result.richText().at("/content/0/content/1/marks/0/type").asText()).isEqualTo("bold");
    }

    @Test
    void rangePreservesUtf16CharactersAndRejectsSurrogateSplits() throws Exception {
        var source = paragraph("{\"type\":\"text\",\"text\":\"A😀\"},"
                + "{\"type\":\"text\",\"text\":\"B尾\",\"marks\":[{\"type\":\"bold\"}]}");

        var result = patches.replaceRange(source, range(0, 1, 1, 1), "😀B", "新");

        assertThat(result.richText().at("/content/0/content/0/text").asText()).isEqualTo("A新");
        assertThat(result.richText().at("/content/0/content/1/text").asText()).isEqualTo("尾");
        invalid(() -> patches.replaceRange(source, range(0, 2, 1, 1), "?B", "new"));
        invalid(() -> patches.replaceRange(source, range(0, 0, 0, 2), "A?", "new"));
        invalid(() -> patches.replaceRange(source, range(0, 1, 1, 1), "😀B", "\uD800"));
    }

    @Test
    void rangeRejectsStaleTextNonTextNodesAndIllegalParagraphPaths() throws Exception {
        var source = paragraph("{\"type\":\"text\",\"text\":\"ab\"},"
                + "{\"type\":\"hardBreak\"},{\"type\":\"text\",\"text\":\"cd\"}");

        invalid(() -> patches.replaceRange(source, range(0, 1, 2, 1), "bc", "new"));
        invalid(() -> patches.replaceRange(source,
                new ContentEditTextRangeDTO(List.of(0, 0), 0, 0, 0, 1), "a", "new"));
        invalid(() -> patches.replaceRange(source,
                new ContentEditTextRangeDTO(List.of(9), 0, 0, 0, 1), "a", "new"));
        invalid(() -> patches.replaceRange(source, range(0, 1, 0, 1), "a", "new"));
        assertThatThrownBy(() -> patches.replaceRange(source, range(0, 0, 0, 1), "old", "new"))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getCodeInt())
                        .isEqualTo(Code.CONTENT_REVISION_CONFLICT.getCode()));
        var twoParagraphs = article(2, "{\"type\":\"doc\",\"content\":["
                + "{\"type\":\"paragraph\",\"content\":[{\"type\":\"text\",\"text\":\"ab\"}]},"
                + "{\"type\":\"paragraph\",\"content\":[{\"type\":\"text\",\"text\":\"cd\"}]}]}");
        invalid(() -> patches.replaceRange(twoParagraphs, range(0, 1, 1, 1), "bc", "new"));
    }

    private ContentDocumentDTO paragraph(String children) throws Exception {
        return article(2, "{\"type\":\"doc\",\"content\":[{\"type\":\"paragraph\",\"content\":["
                + children + "]}]}");
    }

    private ContentEditTextRangeDTO range(int first, int from, int last, int to) {
        return new ContentEditTextRangeDTO(List.of(0), first, from, last, to);
    }

    private String linked(String text, String href) {
        return "{\"type\":\"text\",\"text\":\"" + text + "\",\"marks\":[{\"type\":\"bold\"},"
                + "{\"type\":\"link\",\"attrs\":{\"href\":\"" + href + "\"}}]}";
    }

    private void invalid(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getCodeInt())
                        .isEqualTo(Code.CONTENT_REVISION_INVALID.getCode()));
    }
}
