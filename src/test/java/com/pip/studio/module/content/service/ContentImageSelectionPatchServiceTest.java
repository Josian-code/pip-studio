package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.ContentImageEditOperationEnum;
import com.pip.studio.common.enums.ContentMediaRoleEnum;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditTargetDTO;
import com.pip.studio.module.content.service.document.ArticleDocumentCodec;
import com.pip.studio.module.content.service.document.ContentDocumentCodecRegistry;
import com.pip.studio.module.content.service.document.ImageDocumentCodec;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 五个精确位置均走真实patch与Codec；不调用收费模型或持久化Owner。 */
class ContentImageSelectionPatchServiceTest {
    private static final ValidatorFactory VALIDATION = Validation.buildDefaultValidatorFactory();
    private final ObjectMapper mapper = new ObjectMapper();
    private final ContentRichTextService rich = new ContentRichTextService();
    private final ContentDocumentService documents = new ContentDocumentService(mapper, VALIDATION.getValidator(),
            new ContentDocumentCodecRegistry(List.of(new ArticleDocumentCodec(rich), new ImageDocumentCodec())));
    private final ContentImageSelectionPatchService patches = new ContentImageSelectionPatchService(
            documents, rich, VALIDATION.getValidator());

    @AfterAll
    static void closeValidation() {
        VALIDATION.close();
    }

    @Test
    void appendOnlyAddsAtTheEndAndRejectsOtherLocatorsBeforeGeneration() {
        var original = gallery(List.of(ref(1L, ContentMediaRoleEnum.GALLERY)));
        var target = target(ContentImageEditOperationEnum.APPEND_GALLERY, ContentMediaRoleEnum.GALLERY,
                null, null, null, null);

        var result = patches.replace(original, target, ref(2L, ContentMediaRoleEnum.GALLERY));

        assertThat(result.media()).extracting(ContentDocumentDTO.MediaRef::assetId).containsExactly(1L, 2L);
        assertThat(original.media()).hasSize(1);
        rejects(original, target(ContentImageEditOperationEnum.APPEND_GALLERY, ContentMediaRoleEnum.GALLERY,
                0, null, null, null));
        rejects(gallery(Collections.nCopies(20, ref(1L, ContentMediaRoleEnum.GALLERY))), target);
    }

    @Test
    void replaceGalleryChangesOneIndexNotEveryOccurrenceOfTheSameAsset() {
        var original = gallery(List.of(ref(1L, ContentMediaRoleEnum.GALLERY), ref(1L, ContentMediaRoleEnum.GALLERY)));
        var target = target(ContentImageEditOperationEnum.REPLACE_GALLERY, ContentMediaRoleEnum.GALLERY,
                1, null, null, 1L);

        var result = patches.replace(original, target, ref(2L, ContentMediaRoleEnum.GALLERY));

        assertThat(result.media()).extracting(ContentDocumentDTO.MediaRef::assetId).containsExactly(1L, 2L);
        assertThat(original.media()).extracting(ContentDocumentDTO.MediaRef::assetId).containsExactly(1L, 1L);
        rejects(original, target(ContentImageEditOperationEnum.REPLACE_GALLERY, ContentMediaRoleEnum.GALLERY,
                1, null, null, 9L));
        rejects(original, target(ContentImageEditOperationEnum.REPLACE_GALLERY, ContentMediaRoleEnum.GALLERY,
                2, null, null, 1L));
    }

    @Test
    void setCoverLeavesBothInlineNodesAndTheirMediaUnchanged() throws Exception {
        var original = repeatedArticle();
        var target = target(ContentImageEditOperationEnum.SET_COVER, ContentMediaRoleEnum.COVER,
                null, null, null, 1L);

        var result = patches.replace(original, target, ref(2L, ContentMediaRoleEnum.COVER));

        assertThat(result.richText()).isEqualTo(original.richText());
        assertThat(result.media()).containsExactly(ref(1L, ContentMediaRoleEnum.INLINE), ref(2L, ContentMediaRoleEnum.COVER));
        rejects(original, target(ContentImageEditOperationEnum.SET_COVER, ContentMediaRoleEnum.COVER,
                null, null, null, null));
        rejects(original, target(ContentImageEditOperationEnum.SET_COVER, ContentMediaRoleEnum.COVER,
                0, null, null, 1L));
    }

    @Test
    void insertInlinePromotesArticleTwoAndOnlyInsertsAfterTheRootBlock() throws Exception {
        var original = article(2, "{\"type\":\"doc\",\"content\":[{\"type\":\"paragraph\",\"content\":["
                + "{\"type\":\"text\",\"text\":\"keep\"}]}]}", List.of());
        var target = target(ContentImageEditOperationEnum.INSERT_INLINE, ContentMediaRoleEnum.INLINE,
                null, null, 0, null);

        var result = patches.replace(original, target, ref(2L, ContentMediaRoleEnum.INLINE));

        assertThat(result.schemaVersion()).isEqualTo(3);
        assertThat(result.richText().at("/content/0")).isEqualTo(original.richText().at("/content/0"));
        assertThat(result.richText().at("/content/1/attrs/assetId").asText()).isEqualTo("2");
        assertThat(original.schemaVersion()).isEqualTo(2);
        assertThat(original.media()).isEmpty();
        rejects(original, target(ContentImageEditOperationEnum.INSERT_INLINE, ContentMediaRoleEnum.INLINE,
                null, null, 1, null));
        rejects(original, target(ContentImageEditOperationEnum.INSERT_INLINE, ContentMediaRoleEnum.INLINE,
                null, List.of(0), 0, null));
        var first = patches.replace(original, target(ContentImageEditOperationEnum.INSERT_INLINE,
                ContentMediaRoleEnum.INLINE, null, null, -1, null), ref(2L, ContentMediaRoleEnum.INLINE));
        assertThat(first.richText().at("/content/0/type").asText()).isEqualTo("image");
    }

    @Test
    void replaceInlinePreservesAnotherOccurrenceAndCoverOfTheSameAsset() throws Exception {
        var original = repeatedArticle();
        var tree = original.richText();
        var target = target(ContentImageEditOperationEnum.REPLACE_INLINE, ContentMediaRoleEnum.INLINE,
                null, List.of(0), null, 1L);

        var result = patches.replace(original, target, ref(2L, ContentMediaRoleEnum.INLINE));

        assertThat(result.richText().at("/content/0/attrs/assetId").asText()).isEqualTo("2");
        assertThat(result.richText().at("/content/2/attrs/assetId").asText()).isEqualTo("1");
        assertThat(result.media()).containsExactly(ref(2L, ContentMediaRoleEnum.INLINE),
                ref(1L, ContentMediaRoleEnum.INLINE), ref(1L, ContentMediaRoleEnum.COVER));
        assertThat(original.richText()).isEqualTo(tree);
        rejects(original, target(ContentImageEditOperationEnum.REPLACE_INLINE, ContentMediaRoleEnum.INLINE,
                null, List.of(1), null, 1L));
        rejects(original, target(ContentImageEditOperationEnum.REPLACE_INLINE, ContentMediaRoleEnum.INLINE,
                null, List.of(0), null, 9L));
    }

    @Test
    void lastInlineReplacementRemovesOnlyUnusedInlineEvidenceNotCoverEvidence() throws Exception {
        var original = article(3, "{\"type\":\"doc\",\"content\":["
                + "{\"type\":\"image\",\"attrs\":{\"assetId\":\"1\",\"alt\":\"keep\"}}]}",
                List.of(ref(1L, ContentMediaRoleEnum.INLINE), ref(1L, ContentMediaRoleEnum.COVER)));
        var result = patches.replace(original, target(ContentImageEditOperationEnum.REPLACE_INLINE,
                ContentMediaRoleEnum.INLINE, null, List.of(0), null, 1L), ref(2L, ContentMediaRoleEnum.INLINE));

        assertThat(result.media()).containsExactly(ref(2L, ContentMediaRoleEnum.INLINE), ref(1L, ContentMediaRoleEnum.COVER));
        assertThat(result.richText().at("/content/0/attrs/alt").asText()).isEqualTo("keep");
    }

    @Test
    void targetJsonDoesNotSerializeDerivedValidationFields() throws Exception {
        var target = target(ContentImageEditOperationEnum.REPLACE_INLINE, ContentMediaRoleEnum.INLINE,
                null, List.of(0), null, 1L);

        assertThat(mapper.writeValueAsString(target)).isEqualTo(
                "{\"operation\":\"replaceInline\",\"role\":\"inline\",\"nodePath\":[0],\"sourceAssetId\":1}");
        assertThat(mapper.readValue(mapper.writeValueAsString(target), ContentImageEditTargetDTO.class)).isEqualTo(target);
    }

    private ContentDocumentDTO repeatedArticle() throws Exception {
        return article(3, "{\"type\":\"doc\",\"content\":["
                + "{\"type\":\"image\",\"attrs\":{\"assetId\":\"1\",\"alt\":\"first\"}},"
                + "{\"type\":\"paragraph\",\"content\":[{\"type\":\"text\",\"text\":\"keep\"}]},"
                + "{\"type\":\"image\",\"attrs\":{\"assetId\":\"1\",\"alt\":\"last\"}}]}",
                List.of(ref(1L, ContentMediaRoleEnum.INLINE), ref(1L, ContentMediaRoleEnum.COVER)));
    }

    private ContentDocumentDTO article(int schema, String json, List<ContentDocumentDTO.MediaRef> media) throws Exception {
        return new ContentDocumentDTO(schema, CreationContentTypeEnum.ARTICLE, null,
                "Title", "", "", media, mapper.readTree(json));
    }

    private ContentDocumentDTO gallery(List<ContentDocumentDTO.MediaRef> media) {
        return new ContentDocumentDTO(4, CreationContentTypeEnum.IMAGE, "imageGallery", "Title", "", "", media);
    }

    private ContentImageEditTargetDTO target(ContentImageEditOperationEnum operation, ContentMediaRoleEnum role,
            Integer index, List<Integer> path, Integer after, Long source) {
        return new ContentImageEditTargetDTO(operation, role, index, path, after, source);
    }

    private ContentDocumentDTO.MediaRef ref(Long id, ContentMediaRoleEnum role) {
        return new ContentDocumentDTO.MediaRef(id, role, new ContentDocumentDTO.ImageEvidence(
                1, "image/png", 100L, 1024, 1024, "a".repeat(64)));
    }

    private void rejects(ContentDocumentDTO original, ContentImageEditTargetDTO target) {
        assertThatThrownBy(() -> patches.validateTarget(original, target)).isInstanceOf(BusinessException.class);
    }
}
