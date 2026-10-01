package com.pip.studio.module.content.service;

import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.ContentMediaRoleEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.service.document.ArticleDocumentCodec;
import com.pip.studio.module.content.service.document.ContentDocumentCodecRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 通过公共 Document Owner 检查实际 Codec，媒体仅作结构证据，不冒充素材已读回。 */
class ContentDocumentCodecRegistryTest {
    private final ContentProductionFixtures fixtures = new ContentProductionFixtures();
    @AfterEach void close() { fixtures.close(); }

    @Test void allHistoricalSchemasKeepTheirOwnFormatAndSubtype() throws Exception {
        var markdown = new ContentDocumentDTO(1, CreationContentTypeEnum.ARTICLE, null, "Title", "", "Body", List.of());
        assertThat(fixtures.documents.validate(markdown, true)).isSameAs(markdown);
        assertThat(fixtures.documents.contentFormat(markdown)).isEqualTo("neutralArticleJson");
        for (int schema : List.of(2, 3)) {
            var rich = new ContentDocumentDTO(schema, CreationContentTypeEnum.ARTICLE, "richArticle", "Title", "", "", List.of(),
                    fixtures.mapper.readTree("{\"type\":\"doc\",\"content\":[{\"type\":\"paragraph\",\"content\":[{\"type\":\"text\",\"text\":\"Body\"}]}]}"));
            assertThat(fixtures.documents.validate(rich, true)).isSameAs(rich);
        }
        var gallery = new ContentDocumentDTO(4, CreationContentTypeEnum.IMAGE, null, "Title", "", "", List.of(media(ContentMediaRoleEnum.GALLERY)));
        assertThat(fixtures.documents.validate(gallery, true)).isSameAs(gallery);
        assertThat(fixtures.documents.contentFormat(gallery)).isEqualTo("neutralImageJson");
    }

    @Test void unknownOrMismatchedDocumentsNeverFallBackToArticle() {
        for (var document : List.of(
                new ContentDocumentDTO(4, CreationContentTypeEnum.ARTICLE, null, "Title", "", "", List.of()),
                new ContentDocumentDTO(1, CreationContentTypeEnum.IMAGE, null, "Title", "", "Body", List.of()),
                new ContentDocumentDTO(1, CreationContentTypeEnum.AUDIO, null, "Title", "", "Body", List.of()),
                new ContentDocumentDTO(1, CreationContentTypeEnum.ARTICLE, "imageGallery", "Title", "", "Body", List.of()),
                new ContentDocumentDTO(99, CreationContentTypeEnum.ARTICLE, null, "Title", "", "Body", List.of()))) {
            assertThatThrownBy(() -> fixtures.documents.contentFormat(document)).isInstanceOf(BusinessException.class);
            assertThatThrownBy(() -> fixtures.documents.validate(document, false)).isInstanceOf(BusinessException.class);
        }
    }

    @Test void codecMigrationPreservesGalleryRolesAndFrozenRequirements() {
        var empty = new ContentDocumentDTO(4, CreationContentTypeEnum.IMAGE, "imageGallery", "", "", "", List.of());
        assertThat(fixtures.documents.validate(empty, false)).isSameAs(empty);
        assertThatThrownBy(() -> fixtures.documents.validate(empty, true)).isInstanceOf(BusinessException.class);
        var wrongRole = new ContentDocumentDTO(4, CreationContentTypeEnum.IMAGE, "imageGallery", "Title", "", "", List.of(media(ContentMediaRoleEnum.COVER)));
        assertThatThrownBy(() -> fixtures.documents.validate(wrongRole, false)).isInstanceOf(BusinessException.class);
        var codec = new ArticleDocumentCodec(new ContentRichTextService());
        assertThatThrownBy(() -> new ContentDocumentCodecRegistry(List.of(codec, codec))).isInstanceOf(IllegalStateException.class);
    }

    private ContentDocumentDTO.MediaRef media(ContentMediaRoleEnum role) {
        return new ContentDocumentDTO.MediaRef(81L, role,
                new ContentDocumentDTO.ImageEvidence(1, "image/png", 100L, 1024, 1024, "a".repeat(64)));
    }
}
