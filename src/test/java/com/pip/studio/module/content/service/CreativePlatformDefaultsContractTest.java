package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.AccountCanvasModeEnum;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.CreationEntryEnum;
import com.pip.studio.common.enums.CreationMethodEnum;
import com.pip.studio.common.enums.CreationModeEnum;
import com.pip.studio.common.enums.CreativeBriefIssueEnum;
import com.pip.studio.common.enums.CreativeBriefStatusEnum;
import com.pip.studio.common.enums.CreativeRequirementFieldEnum;
import com.pip.studio.common.enums.CreativeRequirementOriginEnum;
import com.pip.studio.module.account.model.dto.AccountContentDefaultsDTO;
import com.pip.studio.module.account.model.dto.AccountProfileSnapshotDTO;
import com.pip.studio.module.account.model.dto.AccountProfileSpecDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefInputDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefPreparationDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefPreviewDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefSnapshotDTO;
import com.pip.studio.module.content.model.dto.CreativeFrozenInputDTO;
import com.pip.studio.module.content.model.dto.CreativeRequirementsDTO;
import com.pip.studio.module.content.model.vo.CreativeBriefPreparationVO;
import com.pip.studio.module.content.model.vo.CreativeBriefPreviewVO;
import com.pip.studio.module.content.model.vo.CreativeBriefSnapshotVO;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 平台建议的合并、HTTP 回显及历史兼容；不调用数据库、模型或第三方。 */
class CreativePlatformDefaultsContractTest {
    @Test void onlyWechatArticlesReceiveFollowInstructions() {
        var notes = "保留品牌名\n文末关注提示：开启\n关注提示文案：关注小店日记\n文末风险提示：自动";
        var input = new CreativeRequirementsDTO(null, "店主", null, null, null, "清单", null, "亲切", notes,
                null, null, null, null, null, null, null, 800, 3);
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var service = new CreativeRequirementService(factory.getValidator());
            var base = snapshot(null, null);
            var wechat = new AccountProfileSnapshotDTO(1L, 2L, 1, 1, 3, "userConfirmed", base.profile(),
                    null, List.of("article", "image"), null, "wechat_mp");
            assertThat(service.merge(input, wechat, CreationContentTypeEnum.ARTICLE).effective().notes()).isEqualTo(notes);
            var image = service.merge(input, wechat, CreationContentTypeEnum.IMAGE).effective();
            assertThat(image.notes()).isEqualTo("保留品牌名");
            assertThat(image.audience()).isEqualTo("店主");
            assertThat(image.tone()).isEqualTo("亲切");
            assertThat(image.targetWords()).isNull();
            assertThat(image.writingStyle()).isNull();
            for (var profile : java.util.Arrays.asList(base, null)) {
                assertThat(service.merge(input, profile, CreationContentTypeEnum.ARTICLE).effective().notes())
                        .isEqualTo("保留品牌名\n文末风险提示：自动");
            }
        }
    }

    @Test void savedAndPreparedResponsesPreserveTheAdoptedPlatformDefaults() throws Exception {
        var json = new ObjectMapper();
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var service = new CreativeRequirementService(factory.getValidator());
            var base = snapshot(new AccountContentDefaultsDTO(new AccountContentDefaultsDTO.Article(null, 1, null), null, null, null),
                    new AccountContentDefaultsDTO(new AccountContentDefaultsDTO.Article(800, 6, 3), null, null, null));
            var profile = new AccountProfileSnapshotDTO(base.workspaceId(), base.accountId(), base.identityVersion(),
                    base.profileVersion(), base.schemaVersion(), base.source(), base.profile(), base.platformContentDefaults(),
                    base.platformDeclaredContentTypes(), List.of());
            var restored = json.readValue(json.writeValueAsString(profile), AccountProfileSnapshotDTO.class);
            var input = new CreativeBriefInputDTO(CreationEntryEnum.CREATION, CreationModeEnum.SOCIAL, CreationMethodEnum.INDEPENDENT,
                    CreationContentTypeEnum.ARTICLE, null, profile.accountId(), null, "本次创作", CreativeRequirementsDTO.empty(),
                    List.of(), null, List.of());
            var merge = service.merge(input.requirements(), restored, input.contentType());
            assertThat(merge.effective().articleImageCount()).isEqualTo(3);
            var noPictures = json.readValue("{\"articleImageCount\":0}", CreativeRequirementsDTO.class);
            assertThat(service.merge(service.normalize(noPictures), restored, input.contentType()).effective().articleImageCount()).isZero();
            assertThat(service.merge(noPictures, restored, CreationContentTypeEnum.IMAGE).effective().articleImageCount()).isNull();
            var preview = new CreativeBriefPreviewDTO(input, restored, merge, List.of(), true, false);
            var saved = new CreativeBriefSnapshotDTO(3L, profile.workspaceId(), 1L, 1, CreativeBriefStatusEnum.INCOMPLETE, null, preview);
            var frozen = new CreativeFrozenInputDTO(3, profile.workspaceId(), saved.briefId(), saved.version(), input, restored, merge,
                    null, null, List.of(), List.of(), BigDecimal.ZERO, null);
            JsonNode savedJson = json.valueToTree(CreativeBriefSnapshotVO.from(saved));
            JsonNode preparedJson = json.valueToTree(CreativeBriefPreparationVO.from(new CreativeBriefPreparationDTO(frozen, "saved-hash")));
            var savedProfile = savedJson.path("preview").path("accountProfile");
            assertThat(savedProfile.path("platformContentDefaults").path("article").path("targetWords").asInt()).isEqualTo(800);
            assertThat(savedProfile.path("platformDeclaredContentTypes")).isEqualTo(json.valueToTree(List.of("article", "image")));
            assertThat(savedProfile.path("preferredContentTypes").isArray()).isTrue();
            assertThat(savedProfile.path("preferredContentTypes").size()).isZero();
            assertThat(savedProfile.path("profile").path("contentDefaults").path("article").has("targetWords")).isFalse();
            assertThat(savedProfile.path("profile").path("contentDefaults").path("article").path("paragraphCount").asInt()).isEqualTo(1);
            assertThat(savedJson.path("preview").path("requirements").path("effective").path("targetWords").asInt()).isEqualTo(800);
            assertThat(savedJson.path("preview").path("requirements").path("effective").path("paragraphCount").asInt()).isEqualTo(1);
            assertThat(preparedJson.path("accountProfile")).isEqualTo(savedProfile);
            assertThat(preparedJson.path("requirements")).isEqualTo(savedJson.path("preview").path("requirements"));
        }
    }

    @Test void legacyProfileProjectionDoesNotInventPlatformDefaultsOrPreferences() throws Exception {
        var json = new ObjectMapper();
        var base = snapshot(null, null);
        var legacy = new AccountProfileSnapshotDTO(base.workspaceId(), base.accountId(), base.identityVersion(),
                base.profileVersion(), base.schemaVersion(), base.source(), base.profile());
        var persisted = json.writeValueAsString(legacy);
        var restored = json.readValue(persisted, AccountProfileSnapshotDTO.class);
        JsonNode projected = json.valueToTree(CreativeBriefPreviewVO.ProfileVO.from(restored));
        assertThat(projected.has("platformContentDefaults")).isFalse();
        assertThat(projected.has("platformDeclaredContentTypes")).isFalse();
        assertThat(projected.has("preferredContentTypes")).isFalse();
        assertThat(projected.path("accountId").isTextual()).isTrue();
        assertThat(projected.path("workspaceId").isTextual()).isTrue();
        assertThat(json.writeValueAsString(restored)).isEqualTo(persisted);
        assertThat(CreativeBriefPreviewVO.ProfileVO.from(null)).isNull();
    }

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

    @Test void automaticParagraphsOverrideLegacyDefaultsAndNewPlatformsDoNotInventCounts() throws Exception {
        var json = new ObjectMapper();
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var fresh = com.pip.studio.module.account.model.dto.AccountContentPolicy.platformDefaults(List.of("article"), null);
            assertThat(fresh.article().targetWords()).isEqualTo(800);
            assertThat(fresh.article().paragraphCount()).isNull();
            assertThat(fresh.article().imageCount()).isNull();
            var service = new CreativeRequirementService(factory.getValidator());
            var explicit = json.readValue("{\"paragraphCount\":0,\"writingStyle\":\"\",\"mediaPreferences\":{\"text\":{\"structure\":\"\",\"lengthPreference\":\"\"}}}", CreativeRequirementsDTO.class);
            assertThat(factory.getValidator().validate(explicit)).isEmpty();
            var legacy = snapshot(null, new AccountContentDefaultsDTO(new AccountContentDefaultsDTO.Article(800, 6, 3), null, null, null));
            assertThat(service.merge(explicit, legacy, CreationContentTypeEnum.ARTICLE).effective().paragraphCount()).isZero();
            assertThat(service.merge(CreativeRequirementsDTO.empty(), legacy, CreationContentTypeEnum.ARTICLE).effective().paragraphCount()).isEqualTo(6);
            var auto = new AccountContentDefaultsDTO.Article(null, 0, 0);
            assertThat(factory.getValidator().validate(auto)).isEmpty();
            assertThat(service.merge(CreativeRequirementsDTO.empty(), snapshot(new AccountContentDefaultsDTO(auto, null, null, null), legacy.platformContentDefaults()), CreationContentTypeEnum.ARTICLE).effective().paragraphCount()).isZero();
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
