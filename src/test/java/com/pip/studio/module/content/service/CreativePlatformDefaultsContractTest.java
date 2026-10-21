package com.pip.studio.module.content.service;

import com.pip.studio.common.enums.AccountCanvasModeEnum;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.CreativeBriefIssueEnum;
import com.pip.studio.common.enums.CreativeRequirementFieldEnum;
import com.pip.studio.common.enums.CreativeRequirementOriginEnum;
import com.pip.studio.module.account.model.dto.AccountContentDefaultsDTO;
import com.pip.studio.module.account.model.dto.AccountProfileSnapshotDTO;
import com.pip.studio.module.account.model.dto.AccountProfileSpecDTO;
import com.pip.studio.module.content.model.dto.CreativeRequirementsDTO;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 平台建议和账号覆盖的优先级以及画布原子性；不调用模型或第三方。 */
class CreativePlatformDefaultsContractTest {
    @Test void perFieldDefaultsPreserveAccountOverridesAndReportTheRealSource() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var service = new CreativeRequirementService(factory.getValidator());
            var account = new AccountContentDefaultsDTO(new AccountContentDefaultsDTO.Article(1200, null, null),
                    new AccountContentDefaultsDTO.Image(null, 3), null, null);
            var platform = new AccountContentDefaultsDTO(new AccountContentDefaultsDTO.Article(2400, 6, 2),
                    new AccountContentDefaultsDTO.Image(pixels(1280, 720), 5), null, null);
            var snapshot = snapshot(account, platform);
            var image = service.merge(CreativeRequirementsDTO.empty(), snapshot, CreationContentTypeEnum.IMAGE);
            assertThat(image.effective().widthPx()).isEqualTo(1280);
            assertThat(image.effective().heightPx()).isEqualTo(720);
            assertThat(image.effective().imageCount()).isEqualTo(3);
            assertThat(image.origins()).anyMatch(origin -> origin.field() == CreativeRequirementFieldEnum.WIDTH_PX
                    && origin.origin() == CreativeRequirementOriginEnum.PLATFORM);
            assertThat(image.origins()).anyMatch(origin -> origin.field() == CreativeRequirementFieldEnum.IMAGE_COUNT
                    && origin.origin() == CreativeRequirementOriginEnum.ACCOUNT);
            assertThat(snapshot.profile().contentDefaults().image().canvas()).isNull();
            var explicit = new CreativeRequirementsDTO(null, null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, 800, null);
            var article = service.merge(explicit, snapshot, CreationContentTypeEnum.ARTICLE);
            assertThat(article.effective().targetWords()).isEqualTo(800);
            assertThat(article.effective().paragraphCount()).isEqualTo(6);
            assertThat(article.effective().imageCount()).isNull();
            assertThat(article.origins()).anyMatch(origin -> origin.field() == CreativeRequirementFieldEnum.TARGET_WORDS
                    && origin.origin() == CreativeRequirementOriginEnum.USER);
            assertThat(article.origins()).anyMatch(origin -> origin.field() == CreativeRequirementFieldEnum.PARAGRAPH_COUNT
                    && origin.origin() == CreativeRequirementOriginEnum.PLATFORM);
        }
    }

    @Test void explicitIncompleteCanvasDoesNotBorrowAMissingDimensionFromDefaults() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var service = new CreativeRequirementService(factory.getValidator());
            var snapshot = snapshot(null, new AccountContentDefaultsDTO(null,
                    new AccountContentDefaultsDTO.Image(pixels(1280, 720), 3), null, null));
            var input = new CreativeRequirementsDTO(null, null, null, null, null, null, null, null, null,
                    null, null, null, 640, null, null);
            var merge = service.merge(input, snapshot, CreationContentTypeEnum.IMAGE);
            assertThat(merge.effective().widthPx()).isEqualTo(640);
            assertThat(merge.effective().heightPx()).isNull();
            assertThat(merge.issues()).containsExactly(CreativeBriefIssueEnum.DIMENSIONS_INCOMPLETE);
            assertThat(merge.contentDefaults().image().canvas()).isNull();
        }
    }

    @Test void accountRatioReplacesPlatformPixelsAsAWholeAndUnsupportedMediaIsNotAdopted() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var service = new CreativeRequirementService(factory.getValidator());
            var canvas = new AccountContentDefaultsDTO.Canvas(AccountCanvasModeEnum.RATIO, 16, 9, null, null);
            var snapshot = snapshot(new AccountContentDefaultsDTO(null, new AccountContentDefaultsDTO.Image(canvas, null), null, null),
                    new AccountContentDefaultsDTO(null, new AccountContentDefaultsDTO.Image(pixels(1024, 1024), 5), null, null));
            var merge = service.merge(CreativeRequirementsDTO.empty(), snapshot, CreationContentTypeEnum.IMAGE);
            assertThat(merge.effective().widthPx()).isNull();
            assertThat(merge.effective().heightPx()).isNull();
            assertThat(merge.contentDefaults().image().canvas()).isEqualTo(canvas);
            assertThat(merge.effective().imageCount()).isEqualTo(5);
            assertThat(service.merge(CreativeRequirementsDTO.empty(), snapshot, CreationContentTypeEnum.VIDEO).contentDefaults()).isNull();
        }
    }

    private AccountContentDefaultsDTO.Canvas pixels(int width, int height) {
        return new AccountContentDefaultsDTO.Canvas(AccountCanvasModeEnum.PIXELS, null, null, width, height);
    }

    private AccountProfileSnapshotDTO snapshot(AccountContentDefaultsDTO account, AccountContentDefaultsDTO platform) {
        return new AccountProfileSnapshotDTO(1L, 2L, 1, 3, 3, "userConfirmed",
                new AccountProfileSpecDTO("", "", List.of(), "", "", "", "", "", null, null, account),
                platform, List.of("article", "image"), null);
    }
}
