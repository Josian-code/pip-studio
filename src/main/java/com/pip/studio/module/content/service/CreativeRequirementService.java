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
                input.requestTranscript(), input.targetWords(), input.paragraphCount(), normalizeMedia(input.mediaPreferences()),
                input.articleImageCount(), normalizeGallery(input.galleryPlan()));
    }

    private CreativeRequirementsDTO.GalleryPlan normalizeGallery(CreativeRequirementsDTO.GalleryPlan plan) {
        if (plan == null) return null;
        String title = plan.title() == null ? "" : plan.title().strip();
        String caption = plan.caption() == null ? "" : plan.caption().strip();
        // 空页占位，避免去重或压缩后把文案画到别页。
        var pages = plan.pages().stream().map(String::strip).toList();
        if (title.isEmpty() && caption.isEmpty() && pages.stream().allMatch(String::isEmpty)) return null;
        return new CreativeRequirementsDTO.GalleryPlan(title, caption, pages);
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
        var imageStyle = contentType == CreationContentTypeEnum.IMAGE && input.mediaPreferences() != null
                && input.mediaPreferences().image() != null ? input.mediaPreferences().image().style() : null;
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
                contentType == CreationContentTypeEnum.IMAGE ? null : choose(CreativeRequirementFieldEnum.WRITING_STYLE, input.writingStyle(), inherited.writingStyle(), "", origins),
                choose(CreativeRequirementFieldEnum.VISUAL_STYLE, imageStyle != null ? imageStyle : input.visualStyle(),
                        inherited.visualStyle(), "", origins),
                choose(CreativeRequirementFieldEnum.TONE, input.tone(), inherited.tone(), "", origins),
                sceneNotes(choose(CreativeRequirementFieldEnum.NOTES, input.notes(), inherited.notes(), "", origins), contentType, snapshot),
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
                contentType == CreationContentTypeEnum.IMAGE ? null : chooseDefault(CreativeRequirementFieldEnum.TARGET_WORDS, input.targetWords(),
                        accountArticle == null ? null : accountArticle.targetWords(), platformArticle == null ? null : platformArticle.targetWords(), origins),
                contentType == CreationContentTypeEnum.IMAGE ? null : chooseDefault(CreativeRequirementFieldEnum.PARAGRAPH_COUNT, input.paragraphCount(),
                        accountArticle == null ? null : accountArticle.paragraphCount(), platformArticle == null ? null : platformArticle.paragraphCount(), origins), null,
                contentType != CreationContentTypeEnum.ARTICLE ? null : chooseDefault(CreativeRequirementFieldEnum.ARTICLE_IMAGE_COUNT, input.articleImageCount(),
                        accountArticle == null ? null : accountArticle.imageCount(), platformArticle == null ? null : platformArticle.imageCount(), origins));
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
        if (media != null) addMediaOrigins(input, account, contentType, origins);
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

    /** 只采用当前媒介，逐字段覆盖；供冻结恢复复核原快照，不读取当前账号。 */
    static AccountProfileSpecDTO.MediaPreferences selectMedia(AccountProfileSpecDTO account,
            CreativeRequirementsDTO input, CreationContentTypeEnum contentType) {
        var preferences = account == null ? null : account.mediaPreferences();
        var overrides = input.mediaPreferences();
        if (contentType == CreationContentTypeEnum.ARTICLE) {
            var text = preferences == null ? null : preferences.text();
            var user = overrides == null ? null : overrides.text();
            if (user == null) return text == null ? null
                    : new AccountProfileSpecDTO.MediaPreferences(text, null, null, null, null);
            var selected = new AccountProfileSpecDTO.TextPreferences(
                    inherit(user.structure(), text == null ? null : text.structure()),
                    inherit(user.lengthPreference(), text == null ? null : text.lengthPreference()),
                    inherit(user.referenceStyle(), text == null ? null : text.referenceStyle()));
            return new AccountProfileSpecDTO.MediaPreferences(selected, null, null, null, null);
        }
        if (contentType != CreationContentTypeEnum.IMAGE) return null;
        var image = preferences == null ? null : preferences.image();
        var user = overrides == null ? null : overrides.image();
        if (image == null && user == null) return null;
        var selected = new AccountProfileSpecDTO.ImagePreferences(
                user != null && user.style() != null ? user.style()
                        : input.visualStyle() == null && image != null ? image.style() : null,
                inherit(user == null ? null : user.composition(), image == null ? null : image.composition()),
                null, null);
        if (selected.style() == null && selected.composition() == null && selected.aspectRatio() == null && selected.imageCount() == null) {
            return null;
        }
        return new AccountProfileSpecDTO.MediaPreferences(null, selected, null, null, null);
    }

    /** null 继承，空字符串是明确覆盖；空模块不改变历史输入序列化。 */
    private CreativeRequirementsDTO.MediaPreferences normalizeMedia(CreativeRequirementsDTO.MediaPreferences value) {
        if (value == null) return null;
        var text = value.text() == null ? null : new CreativeRequirementsDTO.TextPreferences(
                trim(value.text().structure()), trim(value.text().lengthPreference()), trim(value.text().referenceStyle()));
        if (text != null && text.structure() == null && text.lengthPreference() == null && text.referenceStyle() == null) text = null;
        var image = value.image() == null ? null : new CreativeRequirementsDTO.ImagePreferences(
                trim(value.image().style()), trim(value.image().composition()));
        if (image != null && image.style() == null && image.composition() == null) image = null;
        return text == null && image == null ? null : new CreativeRequirementsDTO.MediaPreferences(text, image);
    }

    private static <T> T inherit(T user, T account) { return user != null ? user : account; }

    /** 来源按实际字段标记，恢复默认不会伪装成本次明确选择。 */
    private void addMediaOrigins(CreativeRequirementsDTO input, AccountProfileSpecDTO account, CreationContentTypeEnum type,
            List<CreativeRequirementMergeDTO.FieldOrigin> origins) {
        var media = account == null ? null : account.mediaPreferences();
        var overrides = input.mediaPreferences();
        List<CreativeRequirementMergeDTO.FieldOrigin> fields = new ArrayList<>();
        if (type == CreationContentTypeEnum.ARTICLE) {
            var inherited = media == null ? null : media.text();
            var user = overrides == null ? null : overrides.text();
            mediaOrigin(CreativeRequirementFieldEnum.TEXT_STRUCTURE, user == null ? null : user.structure(),
                    inherited == null ? null : inherited.structure(), fields);
            mediaOrigin(CreativeRequirementFieldEnum.TEXT_LENGTH_PREFERENCE, user == null ? null : user.lengthPreference(),
                    inherited == null ? null : inherited.lengthPreference(), fields);
            mediaOrigin(CreativeRequirementFieldEnum.TEXT_REFERENCE_STYLE, user == null ? null : user.referenceStyle(),
                    inherited == null ? null : inherited.referenceStyle(), fields);
        } else if (type == CreationContentTypeEnum.IMAGE) {
            var inherited = media == null ? null : media.image();
            var user = overrides == null ? null : overrides.image();
            mediaOrigin(CreativeRequirementFieldEnum.IMAGE_STYLE, user == null ? null : user.style(),
                    input.visualStyle() != null || inherited == null ? null : inherited.style(), fields);
            mediaOrigin(CreativeRequirementFieldEnum.IMAGE_COMPOSITION, user == null ? null : user.composition(),
                    inherited == null ? null : inherited.composition(), fields);
        }
        boolean user = fields.stream().anyMatch(field -> field.origin() == CreativeRequirementOriginEnum.USER);
        boolean inherited = fields.stream().anyMatch(field -> field.origin() == CreativeRequirementOriginEnum.ACCOUNT);
        var origin = user ? inherited ? CreativeRequirementOriginEnum.COMBINED : CreativeRequirementOriginEnum.USER
                : CreativeRequirementOriginEnum.ACCOUNT;
        origins.add(new CreativeRequirementMergeDTO.FieldOrigin(CreativeRequirementFieldEnum.MEDIA_PREFERENCES, origin, false));
        origins.addAll(fields);
    }

    private void mediaOrigin(CreativeRequirementFieldEnum field, String user, String inherited,
            List<CreativeRequirementMergeDTO.FieldOrigin> origins) {
        origins.add(new CreativeRequirementMergeDTO.FieldOrigin(field, user != null ? CreativeRequirementOriginEnum.USER
                : inherited != null && !inherited.isBlank() ? CreativeRequirementOriginEnum.ACCOUNT : CreativeRequirementOriginEnum.DEFAULT, false));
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

    private static final java.util.regex.Pattern TAIL_LINE = java.util.regex.Pattern.compile(
            "^\\s*(?:自动追加|文末)?(关注|风险)(?:提示(?:文案)?|文案)\\s*[:：=].*$");

    /** 局部和整稿修订均不重新执行平台文末配置或原篇幅要求。 */
    static String bodyWording(String notes) {
        if (notes == null) return "";
        return notes.lines().filter(line -> !TAIL_LINE.matcher(line).matches() && !line.startsWith("创作设置："))
                .collect(java.util.stream.Collectors.joining("\n")).strip();
    }

    private String sceneNotes(String notes, CreationContentTypeEnum type, AccountProfileSnapshotDTO snapshot) {
        boolean article = type == CreationContentTypeEnum.ARTICLE;
        if (article && snapshot != null && "wechat_mp".equals(snapshot.platformKey())) return notes;
        return notes.lines().filter(line -> {
            var tail = TAIL_LINE.matcher(line);
            return !tail.matches() || article && "风险".equals(tail.group(1));
        }).collect(java.util.stream.Collectors.joining("\n"));
    }

    private String trim(String value) {
        return value == null ? null : value.strip();
    }
}
