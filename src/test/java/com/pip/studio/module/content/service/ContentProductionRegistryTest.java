package com.pip.studio.module.content.service;

import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.ContentProductionRefDTO;
import com.pip.studio.module.content.model.dto.CreativeFrozenInputDTO;
import com.pip.studio.module.content.service.production.ContentProductionRegistry;
import com.pip.studio.module.content.service.production.ContentProductionStrategy;
import com.pip.studio.module.content.model.dto.ContentProductionDescriptorDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 注册身份测试，不调用生产器 execute、收费模型或平台。 */
class ContentProductionRegistryTest {
    private final ContentProductionFixtures fixtures = new ContentProductionFixtures();
    @AfterEach void close() { fixtures.close(); }

    @Test void realDefaultsAndHistoricalMappingAreExplicit() throws Exception {
        assertThat(fixtures.registry.prepareFor(CreationContentTypeEnum.ARTICLE, null)).isSameAs(fixtures.article);
        assertThat(fixtures.registry.prepareFor(CreationContentTypeEnum.IMAGE, "imageGallery")).isSameAs(fixtures.image);
        for (String type : List.of("article", "image")) {
            var old = fixtures.input(type);
            assertThat(fixtures.registry.resolveFrozen(old)).isSameAs(type.equals("article") ? fixtures.article : fixtures.image);
            assertThat(old.input().presentationSubtype()).isNull();
        }
        assertThat(fixtures.registry.jobTypes()).containsExactlyInAnyOrder("content.article.generate", "content.image.generate");
        assertThat(fixtures.registry.descriptor(CreationContentTypeEnum.VIDEO)).isEmpty();
        assertThat(fixtures.registry.descriptor(CreationContentTypeEnum.AUDIO)).isEmpty();
    }

    @Test void duplicateDeclarationsFailAtConstruction() {
        assertThatThrownBy(() -> new ContentProductionRegistry(List.of(fixtures.article, fixtures.article)))
                .isInstanceOf(IllegalStateException.class);
        var other = mock(ContentProductionStrategy.class);
        var d = fixtures.article.descriptor();
        when(other.descriptor()).thenReturn(new ContentProductionDescriptorDTO("another_article", 1,
                d.contentType(), d.presentationSubtypes(), d.defaultSubtype(), d.modelRole()));
        when(other.supportedJobTypes()).thenReturn(fixtures.article.supportedJobTypes());
        when(other.canPrepareNewInputs()).thenReturn(true);
        assertThatThrownBy(() -> new ContentProductionRegistry(List.of(fixtures.article, other)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test void retainedVersionDoesNotChangeThePreparationDefault() throws Exception {
        var retained = mock(ContentProductionStrategy.class);
        var d = fixtures.article.descriptor();
        when(retained.descriptor()).thenReturn(new ContentProductionDescriptorDTO("neutral_article", 7,
                d.contentType(), d.presentationSubtypes(), d.defaultSubtype(), d.modelRole()));
        when(retained.supportedJobTypes()).thenReturn(fixtures.article.supportedJobTypes());
        when(retained.canPrepareNewInputs()).thenReturn(false);
        var registry = new ContentProductionRegistry(List.of(retained, fixtures.article, fixtures.image));
        assertThat(registry.prepareFor(CreationContentTypeEnum.ARTICLE, null)).isSameAs(fixtures.article);
        assertThat(registry.resolveFrozen(withRef(fixtures.input("article"), 2, new ContentProductionRefDTO("neutral_article", 7))))
                .isSameAs(retained);
    }

    @Test void missingUnknownOrMismatchedReferencesNeverChooseLatest() throws Exception {
        var old = fixtures.input("article");
        for (var ref : List.of(new ContentProductionRefDTO("neutral_article", 2),
                new ContentProductionRefDTO("unknown", 1), new ContentProductionRefDTO("neutral_image", 1))) {
            assertThatThrownBy(() -> fixtures.registry.resolveFrozen(withRef(old, 2, ref))).isInstanceOf(BusinessException.class);
        }
        assertThatThrownBy(() -> fixtures.registry.resolveFrozen(withRef(old, 2, null))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> fixtures.registry.resolveFrozen(withRef(old, 1, new ContentProductionRefDTO("neutral_article", 1))))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> fixtures.registry.prepareFor(CreationContentTypeEnum.VIDEO, null)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> fixtures.registry.prepareFor(CreationContentTypeEnum.ARTICLE, "imageGallery"))
                .isInstanceOf(BusinessException.class);
        assertThat(fixtures.registry.resolveFrozen(withRef(old, 2, new ContentProductionRefDTO("neutral_article", 1))))
                .isSameAs(fixtures.article);
    }

    static CreativeFrozenInputDTO withRef(CreativeFrozenInputDTO old, int schema, ContentProductionRefDTO ref) {
        return new CreativeFrozenInputDTO(schema, old.workspaceId(), old.briefId(), old.briefHeadVersion(), old.input(),
                old.accountProfile(), old.requirements(), old.source(), old.platform(), old.textSteps(), old.imageSteps(),
                old.maximumQuotaUnits(), ref);
    }
}
