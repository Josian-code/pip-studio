package com.pip.studio.module.content.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.CreativeBriefIssueEnum;
import com.pip.studio.common.enums.CreativeRequirementFieldEnum;
import com.pip.studio.common.enums.CreativeRequirementOriginEnum;
import com.pip.studio.common.enums.AccountCanvasModeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.AccountProfileSnapshotDTO;
import com.pip.studio.module.account.model.dto.AccountProfileSpecDTO;
import com.pip.studio.module.account.model.dto.AccountContentDefaultsDTO;
import com.pip.studio.module.content.model.dto.CreativeRequirementMergeDTO;
import com.pip.studio.module.content.model.dto.CreativeRequirementsDTO;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.IllformedLocaleException;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** 临时创作条件的规范化和可解释合并；不写画像、不拼 Prompt、不调用模型。 */
@Service
@RequiredArgsConstructor
public class CreativeRequirementService {
    private final Validator validator;

    /**
     * 校验并规范化本次条件，保留 null 继承与空值清空的差别。
     *
     * @param value 可空的用户条件
     * @return 规范化条件，无持久化及外部副作用
     */
    public CreativeRequirementsDTO normalize(CreativeRequirementsDTO value) {
        var input = value == null ? CreativeRequirementsDTO.empty() : value;
        if (!validator.validate(input).isEmpty()) {
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        }
        String language = trim(input.languageTag());
        if (language != null && !language.isEmpty()) {
            try {
                language = new Locale.Builder().setLanguageTag(language).build().toLanguageTag();
            } catch (IllformedLocaleException exception) {
                throw new BusinessException(Code.CREATIVE_BRIEF_INVALID, "语言标签不合法");
            }
        }
        return new CreativeRequirementsDTO(trim(input.positioning()), trim(input.audience()), trim(input.domain()),
                language, trim(input.writingPersona()), trim(input.writingStyle()), trim(input.visualStyle()),
                trim(input.tone()), trim(input.notes()), normalizeList(input.topics()), normalizeList(input.avoidTerms()),
                normalizeList(input.mustPreserve()), input.widthPx(), input.heightPx(), input.imageCount(),
                input.requestTranscript(), input.targetWords(), input.paragraphCount());
    }

    /**
     * 合并本次明确要求与服务端画像快照；保留项合并，其余软偏好允许本次覆盖。
     *
     * @param input 已规范化的本次要求
     * @param snapshot 服务器采用的画像，通用模式为空
     * @param contentType 当前成品形式，未选择时不采用媒介模块
     * @return 有效条件、来源及字面冲突；不表示平台硬约束已通过
     */
    public CreativeRequirementMergeDTO merge(CreativeRequirementsDTO input, AccountProfileSnapshotDTO snapshot, CreationContentTypeEnum contentType) {
        var account = snapshot == null ? null : snapshot.profile();
        var inherited = accountRequirements(account);
        var media = selectMedia(account, input, contentType);
        var defaults = selectDefaults(snapshot, input, contentType);
        var image = defaults == null ? null : defaults.image();
        var canvas = image == null ? null : image.canvas();
        var accountImage = contentType == CreationContentTypeEnum.IMAGE ? accountImage(snapshot) : null;
        var platformImage = contentType == CreationContentTypeEnum.IMAGE && snapshot != null
                && snapshot.platformContentDefaults() != null ? snapshot.platformContentDefaults().image() : null;
        var accountArticle = contentType == CreationContentTypeEnum.ARTICLE && account != null && account.contentDefaults() != null
                ? account.contentDefaults().article() : null;
        var platformArticle = contentType == CreationContentTypeEnum.ARTICLE && snapshot != null
                && snapshot.platformContentDefaults() != null ? snapshot.platformContentDefaults().article() : null;
        var canvasOrigin = input.widthPx() != null || input.heightPx() != null
                ? CreativeRequirementOriginEnum.USER : defaultOrigin(accountImage == null ? null : accountImage.canvas(),
                    platformImage == null ? null : platformImage.canvas());
        List<CreativeRequirementMergeDTO.FieldOrigin> origins = new ArrayList<>();
        List<String> preserve = Stream.concat(list(inherited.mustPreserve()).stream(), list(input.mustPreserve()).stream())
                .distinct().toList();
        var preserveOrigin = list(inherited.mustPreserve()).isEmpty()
                ? (input.mustPreserve() == null ? CreativeRequirementOriginEnum.DEFAULT : CreativeRequirementOriginEnum.USER)
                : (list(input.mustPreserve()).isEmpty() ? CreativeRequirementOriginEnum.ACCOUNT : CreativeRequirementOriginEnum.COMBINED);
        origins.add(new CreativeRequirementMergeDTO.FieldOrigin(CreativeRequirementFieldEnum.MUST_PRESERVE, preserveOrigin, true));
        var effective = new CreativeRequirementsDTO(
                choose(CreativeRequirementFieldEnum.POSITIONING, input.positioning(), inherited.positioning(), "", origins),
                choose(CreativeRequirementFieldEnum.AUDIENCE, input.audience(), inherited.audience(), "", origins),
                choose(CreativeRequirementFieldEnum.DOMAIN, input.domain(), inherited.domain(), "", origins),
                choose(CreativeRequirementFieldEnum.LANGUAGE_TAG, input.languageTag(), inherited.languageTag(), "", origins),
                choose(CreativeRequirementFieldEnum.WRITING_PERSONA, input.writingPersona(), inherited.writingPersona(), "", origins),
                choose(CreativeRequirementFieldEnum.WRITING_STYLE, input.writingStyle(), inherited.writingStyle(), "", origins),
                choose(CreativeRequirementFieldEnum.VISUAL_STYLE, input.visualStyle(), inherited.visualStyle(), "", origins),
                choose(CreativeRequirementFieldEnum.TONE, input.tone(), inherited.tone(), "", origins),
                choose(CreativeRequirementFieldEnum.NOTES, input.notes(), inherited.notes(), "", origins),
                choose(CreativeRequirementFieldEnum.TOPICS, input.topics(), inherited.topics(), List.of(), origins),
                choose(CreativeRequirementFieldEnum.AVOID_TERMS, input.avoidTerms(), inherited.avoidTerms(), List.of(), origins),
                preserve,
                chooseCanvas(CreativeRequirementFieldEnum.WIDTH_PX, input.widthPx(),
                        canvas != null && canvas.mode() == AccountCanvasModeEnum.PIXELS ? canvas.widthPx() : null, canvasOrigin, origins),
                chooseCanvas(CreativeRequirementFieldEnum.HEIGHT_PX, input.heightPx(),
                        canvas != null && canvas.mode() == AccountCanvasModeEnum.PIXELS ? canvas.heightPx() : null, canvasOrigin, origins),
                chooseDefault(CreativeRequirementFieldEnum.IMAGE_COUNT, input.imageCount(),
                        accountImage == null ? null : accountImage.imageCount(), platformImage == null ? null : platformImage.imageCount(), origins),
                input.requestTranscript(),
                chooseDefault(CreativeRequirementFieldEnum.TARGET_WORDS, input.targetWords(),
                        accountArticle == null ? null : accountArticle.targetWords(), platformArticle == null ? null : platformArticle.targetWords(), origins),
                chooseDefault(CreativeRequirementFieldEnum.PARAGRAPH_COUNT, input.paragraphCount(),
                        accountArticle == null ? null : accountArticle.paragraphCount(), platformArticle == null ? null : platformArticle.paragraphCount(), origins));
        List<CreativeBriefIssueEnum> issues = new ArrayList<>();
        if ((effective.widthPx() == null) != (effective.heightPx() == null)) {
            issues.add(CreativeBriefIssueEnum.DIMENSIONS_INCOMPLETE);
        }
        // 仅发现字面包含的冲突；不把本地检查冒充事实核验或语义审核。
        if (preserve.stream().map(value -> value.toLowerCase(Locale.ROOT))
                .anyMatch(value -> effective.avoidTerms().stream()
                        .map(term -> term.toLowerCase(Locale.ROOT)).anyMatch(value::contains))) {
            issues.add(CreativeBriefIssueEnum.PRESERVATION_CONFLICT);
        }
        if (media != null) origins.add(new CreativeRequirementMergeDTO.FieldOrigin(
                CreativeRequirementFieldEnum.MEDIA_PREFERENCES, CreativeRequirementOriginEnum.ACCOUNT, false));
        if (defaults != null) {
            var countOrigin = defaultOrigin(accountImage == null ? null : accountImage.imageCount(),
                    platformImage == null ? null : platformImage.imageCount());
            var origin = image.canvas() == null ? countOrigin : image.imageCount() == null || countOrigin == canvasOrigin
                    ? canvasOrigin : CreativeRequirementOriginEnum.COMBINED;
            origins.add(new CreativeRequirementMergeDTO.FieldOrigin(CreativeRequirementFieldEnum.CONTENT_DEFAULTS, origin, false));
        }
        return new CreativeRequirementMergeDTO(effective, List.copyOf(origins), List.copyOf(issues), media, defaults);
    }

    /** 画布整体采用，数量独立继承；本次只给一个维度时保留错误，不从默认拼接另一个。 */
    private AccountContentDefaultsDTO selectDefaults(AccountProfileSnapshotDTO snapshot, CreativeRequirementsDTO input,
            CreationContentTypeEnum contentType) {
        if (snapshot == null || contentType != CreationContentTypeEnum.IMAGE) return null;
        var image = inheritedImage(snapshot);
        if (image == null) return null;
        var canvas = input.widthPx() == null && input.heightPx() == null ? image.canvas() : null;
        var count = input.imageCount() == null ? image.imageCount() : null;
        return canvas == null && count == null ? null
                : new AccountContentDefaultsDTO(null, new AccountContentDefaultsDTO.Image(canvas, count), null, null);
    }

    /** 只从快照解析，供恢复校验复用；不读取当前平台，不能改变已冻结任务。 */
    static AccountContentDefaultsDTO.Article inheritedArticle(AccountProfileSnapshotDTO snapshot) {
        if (snapshot == null) return null;
        var defaults = snapshot.profile() == null ? null : snapshot.profile().contentDefaults();
        var account = defaults == null ? null : defaults.article();
        var platform = snapshot.platformContentDefaults() == null ? null : snapshot.platformContentDefaults().article();
        if (account == null) return platform;
        if (platform == null) return account;
        return new AccountContentDefaultsDTO.Article(
                account.targetWords() != null ? account.targetWords() : platform.targetWords(),
                account.paragraphCount() != null ? account.paragraphCount() : platform.paragraphCount(),
                account.imageCount() != null ? account.imageCount() : platform.imageCount());
    }

    static AccountContentDefaultsDTO.Image inheritedImage(AccountProfileSnapshotDTO snapshot) {
        if (snapshot == null) return null;
        var account = accountImage(snapshot);
        var platform = snapshot.platformContentDefaults() == null ? null : snapshot.platformContentDefaults().image();
        if (account == null) return platform;
        if (platform == null) return account;
        return new AccountContentDefaultsDTO.Image(account.canvas() != null ? account.canvas() : platform.canvas(),
                account.imageCount() != null ? account.imageCount() : platform.imageCount());
    }

    /** 历史比例/数量仅在旧格式且未保存新默认时读取；v3 清空不复活旧字段。 */
    private static AccountContentDefaultsDTO.Image accountImage(AccountProfileSnapshotDTO snapshot) {
        if (snapshot == null || snapshot.profile() == null) return null;
        var account = snapshot.profile();
        var defaults = account.contentDefaults();
        var image = defaults == null ? null : defaults.image();
        if (snapshot.schemaVersion() < AccountProfileSpecDTO.SCHEMA_VERSION && image == null
                && account.mediaPreferences() != null && account.mediaPreferences().image() != null) {
            var legacy = account.mediaPreferences().image();
            AccountContentDefaultsDTO.Canvas canvas = null;
            if (legacy.aspectRatio() != null && !legacy.aspectRatio().isBlank()) {
                var ratio = legacy.aspectRatio().split(":");
                canvas = new AccountContentDefaultsDTO.Canvas(AccountCanvasModeEnum.RATIO,
                        Integer.parseInt(ratio[0]), Integer.parseInt(ratio[1]), null, null);
            }
            image = new AccountContentDefaultsDTO.Image(canvas, legacy.imageCount());
        }
        return image;
    }

    /** 只采用当前已实现媒介模块；本次明确要求可清除软偏好，未来模块绝不进入现有 Prompt。 */
    private AccountProfileSpecDTO.MediaPreferences selectMedia(AccountProfileSpecDTO account,
            CreativeRequirementsDTO input, CreationContentTypeEnum contentType) {
        if (account == null || account.mediaPreferences() == null) return null;
        var preferences = account.mediaPreferences();
        if (contentType == CreationContentTypeEnum.ARTICLE && preferences.text() != null) {
            return new AccountProfileSpecDTO.MediaPreferences(preferences.text(), null, null, null, null);
        }
        if (contentType != CreationContentTypeEnum.IMAGE || preferences.image() == null) return null;
        var image = preferences.image();
        var selected = new AccountProfileSpecDTO.ImagePreferences(
                input.visualStyle() == null ? image.style() : null,
                image.composition(),
                null, null);
        if (selected.style() == null && selected.composition() == null && selected.aspectRatio() == null && selected.imageCount() == null) {
            return null;
        }
        return new AccountProfileSpecDTO.MediaPreferences(null, selected, null, null, null);
    }

    private CreativeRequirementsDTO accountRequirements(AccountProfileSpecDTO account) {
        if (account == null) {
            return CreativeRequirementsDTO.empty();
        }
        var limits = account.constraints();
        return new CreativeRequirementsDTO(account.positioning(), account.audience(), account.domain(), account.languageTag(),
                account.writingPersona(), account.writingStyle(), account.visualStyle(),
                limits == null ? null : limits.tone(), limits == null ? null : limits.notes(), account.topics(),
                limits == null ? null : limits.avoidTerms(), limits == null ? null : limits.mustPreserve(), null, null, null);
    }

    private <T> T choose(CreativeRequirementFieldEnum field, T user, T account, T neutral,
                         List<CreativeRequirementMergeDTO.FieldOrigin> origins) {
        boolean inherited = account != null && !(account instanceof String text && text.isBlank())
                && !(account instanceof List<?> values && values.isEmpty());
        var origin = user != null ? CreativeRequirementOriginEnum.USER
                : inherited ? CreativeRequirementOriginEnum.ACCOUNT : CreativeRequirementOriginEnum.DEFAULT;
        origins.add(new CreativeRequirementMergeDTO.FieldOrigin(field, origin, false));
        return user != null ? user : inherited ? account : neutral;
    }

    private <T> T chooseDefault(CreativeRequirementFieldEnum field, T user, T account, T platform,
            List<CreativeRequirementMergeDTO.FieldOrigin> origins) {
        var origin = user != null ? CreativeRequirementOriginEnum.USER : defaultOrigin(account, platform);
        origins.add(new CreativeRequirementMergeDTO.FieldOrigin(field, origin, false));
        return user != null ? user : account != null ? account : platform;
    }

    private Integer chooseCanvas(CreativeRequirementFieldEnum field, Integer user, Integer inherited,
            CreativeRequirementOriginEnum source, List<CreativeRequirementMergeDTO.FieldOrigin> origins) {
        var origin = source == CreativeRequirementOriginEnum.USER && user == null
                ? CreativeRequirementOriginEnum.DEFAULT : source;
        origins.add(new CreativeRequirementMergeDTO.FieldOrigin(field, origin, false));
        return user != null ? user : inherited;
    }

    private CreativeRequirementOriginEnum defaultOrigin(Object account, Object platform) {
        return account != null ? CreativeRequirementOriginEnum.ACCOUNT
                : platform != null ? CreativeRequirementOriginEnum.PLATFORM : CreativeRequirementOriginEnum.DEFAULT;
    }

    private List<String> normalizeList(List<String> values) {
        return values == null ? null : values.stream().map(String::strip).distinct().toList();
    }

    private List<String> list(List<String> values) {
        return values == null ? List.of() : values;
    }

    private String trim(String value) {
        return value == null ? null : value.strip();
    }
}
