package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.type.LogicalType;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.AccountProfileSourceEnum;
import com.pip.studio.common.enums.AccountCanvasModeEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.common.util.TextValues;
import com.pip.studio.module.account.entity.TbAccountProfile;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.mapper.TbAccountProfileMapper;
import com.pip.studio.module.account.model.dto.AccountProfileSnapshotDTO;
import com.pip.studio.module.account.model.dto.AccountProfileSpecDTO;
import com.pip.studio.module.account.model.dto.AccountContentDefaultsDTO;
import com.pip.studio.module.account.model.dto.AccountContentPolicy;
import com.pip.studio.module.account.model.form.AccountContentDefaultsSaveForm;
import com.pip.studio.module.account.model.form.AccountProfileSaveForm;
import com.pip.studio.module.account.model.form.PlatformAccountSaveForm;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import jakarta.validation.Validator;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.IllformedLocaleException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** 长期画像的读取与版本化保存，不合并本次 Brief 约束，不调用模型。 */
@Service
public class AccountProfileService {
    /** 有类型媒介偏好在历史 JSON 中使用的稳定命名空间。 */
    private static final String MEDIA_PREFERENCES_KEY = "mediaPreferences";
    /** 独立维护的创作默认命名空间，不覆盖共同画像。 */
    private static final String CONTENT_DEFAULTS_KEY = "contentDefaults";
    /** 新画像首个业务版本；无记录的 HTTP 版本为零。 */
    private static final int INITIAL_PROFILE_VERSION = 1;
    /** 检测历史重复有效画像所需的最少行数。 */
    private static final String DUPLICATE_DETECTION_LIMIT = "limit 2";
    /** 画像保存审计资源类型。 */
    private static final String PROFILE_RESOURCE = "account_profile";
    /** 用户明确保存长期画像的审计动作。 */
    private static final String SAVE_PROFILE_ACTION = "account.profile.save";

    private final TbAccountProfileMapper profileMapper;
    private final PlatformAccountIdentityService identityService;
    private final AuditLogService auditLogService;
    private final Validator validator;
    private final ObjectMapper objectMapper;

    public AccountProfileService(TbAccountProfileMapper profileMapper, PlatformAccountIdentityService identityService,
                                 AuditLogService auditLogService, Validator validator, ObjectMapper objectMapper) {
        this.profileMapper = profileMapper;
        this.identityService = identityService;
        this.auditLogService = auditLogService;
        this.validator = validator;
        // 仅新媒介命名空间使用严格标量读取，不改变旧共同画像和历史元数据的读取语义。
        this.objectMapper = objectMapper.copy().disable(MapperFeature.ALLOW_COERCION_OF_SCALARS);
        this.objectMapper.coercionConfigFor(LogicalType.Textual)
                .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail);
    }

    /**
     * 读取账号当前画像及身份版本；无画像时返回空偏好，不在 GET 中补建记录。
     *
     * @param context 明确空间及真实操作者，重新核验账号读取权限
     * @param accountId 明确账号 ID
     * @return 当前画像快照，供编辑及 Brief 冻结，不是历史版本查询
     */
    public AccountProfileSnapshotDTO snapshot(WorkspaceRequestContext context, Long accountId) {
        var identity = identityService.snapshot(context, accountId);
        return snapshot(context.getWorkspaceId(), accountId, identity.identityVersion(), profileFor(context.getWorkspaceId(), accountId),
                identity.platformKey(), identity.preferredContentTypes());
    }

    // 仅账号 Owner 在已验证全局管理权限和真实归属后复用；不伪造 Workspace 成员上下文。
    AccountProfileSnapshotDTO snapshot(TbPlatformAccount account) {
        return snapshot(account.getWorkspaceId(), account.getId(), account.getIdentityVersion(),
                profileFor(account.getWorkspaceId(), account.getId()), account.getPlatformKey(),
                AccountContentPolicy.types(account.getContentTypesJson(), true));
    }

    /**
     * 在账号行锁内保存长期画像，并检查客户端看到的身份与画像版本。
     * 同样内容和来源重复保存不增版本；身份变化、旧版本或历史重复行会被拒绝。
     *
     * @param context 明确空间及当前操作者
     * @param form 完整画像、预期版本及格式版本
     * @return 保存后快照，画像写入与审计在同一事务，无模型或平台副作用
     */
    @Transactional(rollbackFor = Exception.class)
    public AccountProfileSnapshotDTO save(WorkspaceRequestContext context, AccountProfileSaveForm form) {
        if (form == null || !validator.validate(form).isEmpty() || !AccountProfileSpecDTO.supportsSchema(form.schemaVersion(), form.profile())) {
            throw new BusinessException(Code.ACCOUNT_PROFILE_INVALID);
        }
        TbPlatformAccount account = identityService.lockAccount(context, form.accountId(), WorkspacePermissionEnum.ACCOUNT_MANAGE);
        if (!Objects.equals(account.getWorkspaceId(), form.workspaceId())) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        TbAccountProfile row = profileFor(context.getWorkspaceId(), account.getId());
        if (!Objects.equals(account.getIdentityVersion(), form.expectedIdentityVersion())
                || !Objects.equals(row == null ? 0 : row.getProfileVersion(), form.expectedProfileVersion())) {
            throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
        }
        AccountProfileSpecDTO previous = readSpec(row);
        AccountProfileSpecDTO next = normalize(form.profile());
        // 旧格式没有媒介字段：保留已由新版保存的模块；v2 完整表单中的 null 明确清除。
        if (form.schemaVersion() == AccountProfileSpecDTO.LEGACY_SCHEMA_VERSION) {
            next = withMedia(next, previous.mediaPreferences());
        }
        // 画像区域只能改画像；旧、新客户端都不能通过全量画像覆盖另一配置区域。
        next = withDefaults(next, previous.contentDefaults());
        return persist(context, account, row, next, null, Math.max(
                row == null ? AccountProfileSpecDTO.LEGACY_SCHEMA_VERSION : row.getProfileSchemaVersion(),
                Math.min(form.schemaVersion(), AccountProfileSpecDTO.MEDIA_SCHEMA_VERSION)));
    }

    /**
     * 在相同账号锁和画像 CAS 下独立保存创作默认，并保留画像及表达偏好。
     * 明确保存后移除旧媒介模块的尺寸/数量，避免清空默认后旧值再次生效。
     *
     * @param context 明确空间及真实操作者，重新核验账号管理权限
     * @param form 创作默认与用户已查看的身份、画像版本；null 清空
     * @return 保存后的统一快照，无模型调用或平台副作用
     */
    @Transactional(rollbackFor = Exception.class)
    public AccountProfileSnapshotDTO saveDefaults(WorkspaceRequestContext context, AccountContentDefaultsSaveForm form) {
        if (form == null || !validator.validate(form).isEmpty()
                || !Objects.equals(form.schemaVersion(), AccountProfileSpecDTO.SCHEMA_VERSION)) {
            throw new BusinessException(Code.ACCOUNT_PROFILE_INVALID);
        }
        var account = identityService.lockAccount(context, form.accountId(), WorkspacePermissionEnum.ACCOUNT_MANAGE);
        if (!Objects.equals(account.getWorkspaceId(), form.workspaceId())) throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        var row = profileFor(context.getWorkspaceId(), account.getId());
        if (!Objects.equals(account.getIdentityVersion(), form.expectedIdentityVersion())
                || !Objects.equals(row == null ? 0 : row.getProfileVersion(), form.expectedProfileVersion())) {
            throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
        }
        var previous = readSpec(row);
        if (Boolean.TRUE.equals(form.updatePreferredContentTypes())) {
            var preferred = AccountContentPolicy.normalizeTypes(form.preferredContentTypes(), Code.ACCOUNT_PROFILE_INVALID);
            var platform = identityService.platform(account.getPlatformKey());
            if (platform == null || preferred != null && !platform.declaredContentTypes().containsAll(preferred)) {
                throw new BusinessException(Code.ACCOUNT_PROFILE_INVALID, "常用类型只能选择平台已登记的投放形式");
            }
            account.setContentTypesJson(preferred == null ? null : JsonPayloads.toJsonString(preferred));
        }
        var media = withoutLegacyImageDefaults(previous.mediaPreferences());
        var next = withDefaults(withMedia(previous, media), normalizeDefaults(form.contentDefaults()));
        return persist(context, account, row, next, null, AccountProfileSpecDTO.SCHEMA_VERSION, true);
    }

    /** 账号管理门面已锁定并授权的同一账号；复用规范化与持久化，不伪造成员身份。 */
    AccountProfileSnapshotDTO saveForAdmin(TbPlatformAccount account, Long actorId,
            com.pip.studio.module.account.model.form.PlatformAccountAdminRecordSaveForm.Preferences form) {
        if (form == null || !validator.validate(form).isEmpty()) throw new BusinessException(Code.ACCOUNT_PROFILE_INVALID);
        var row = profileFor(account.getWorkspaceId(), account.getId());
        if (!Objects.equals(account.getIdentityVersion(), form.expectedIdentityVersion())
                || !Objects.equals(row == null ? 0 : row.getProfileVersion(), form.expectedProfileVersion())) {
            throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
        }
        var preferred = AccountContentPolicy.normalizeTypes(form.preferredContentTypes(), Code.ACCOUNT_PROFILE_INVALID);
        var platform = identityService.platform(account.getPlatformKey());
        if (platform == null || preferred != null && !platform.declaredContentTypes().containsAll(preferred)) {
            throw new BusinessException(Code.ACCOUNT_PROFILE_INVALID, "常用类型只能选择平台支持的内容形式");
        }
        account.setContentTypesJson(preferred == null ? null : JsonPayloads.toJsonString(preferred));
        var next = normalize(form.profile());
        return persist(null, account, row, next, null, AccountProfileSpecDTO.SCHEMA_VERSION, true, actorId);
    }

    // 旧微信设置显式保存同样走画像版本 Owner；未展示的语言和限制项保留，不清空新接口的配置。
    @Transactional(rollbackFor = Exception.class)
    AccountProfileSnapshotDTO saveSettingsProfile(WorkspaceRequestContext context, Long accountId, PlatformAccountSaveForm form) {
        TbPlatformAccount account = identityService.lockAccount(context, accountId, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        TbAccountProfile row = profileFor(context.getWorkspaceId(), accountId);
        AccountProfileSpecDTO previous = readSpec(row);
        List<String> topics = Arrays.stream(text(form.getTopics()).split("\\R")).map(AccountProfileService::text)
                .filter(value -> !value.isEmpty()).toList();
        AccountProfileSpecDTO next = new AccountProfileSpecDTO(previous.positioning(),
                previous.domain(), topics, text(form.getAudience()),
                previous.languageTag(), TextValues.blankDefault(form.getWritingPersona(), "industry-observer"),
                text(form.getStyleProfile()), previous.visualStyle(),
                new AccountProfileSpecDTO.Constraints(text(form.getTone()), text(form.getNotes()),
                        previous.constraints().avoidTerms(), previous.constraints().mustPreserve()), previous.mediaPreferences(),
                previous.contentDefaults());
        ObjectNode metadata = object(row == null ? "{}" : row.getMetaJson());
        metadata.put("notes", text(form.getNotes()));
        metadata.put("defaultTheme", TextValues.blankDefault(form.getDefaultTheme(), "professional-clean"));
        metadata.put("source", "settings");
        return persist(context, account, row, normalize(next), metadata,
                row == null ? AccountProfileSpecDTO.LEGACY_SCHEMA_VERSION : row.getProfileSchemaVersion());
    }

    private AccountProfileSnapshotDTO persist(WorkspaceRequestContext context, TbPlatformAccount account,
                                              TbAccountProfile row, AccountProfileSpecDTO next, ObjectNode metadata, int schemaVersion) {
        return persist(context, account, row, next, metadata, schemaVersion, false);
    }

    private AccountProfileSnapshotDTO persist(WorkspaceRequestContext context, TbPlatformAccount account,
                                              TbAccountProfile row, AccountProfileSpecDTO next, ObjectNode metadata,
                                              int schemaVersion, boolean defaultsSave) {
        return persist(context, account, row, next, metadata, schemaVersion, defaultsSave, null);
    }

    private AccountProfileSnapshotDTO persist(WorkspaceRequestContext context, TbPlatformAccount account,
            TbAccountProfile row, AccountProfileSpecDTO next, ObjectNode metadata,
            int schemaVersion, boolean defaultsSave, Long administratorId) {
        Long operatorId = administratorId == null ? context.getOperatorUserId() : administratorId;
        if (schemaVersion == AccountProfileSpecDTO.SCHEMA_VERSION) {
            next = withMedia(next, withoutLegacyImageDefaults(next.mediaPreferences()));
        }
        if (!validator.validate(next).isEmpty()) {
            throw new BusinessException(Code.ACCOUNT_PROFILE_INVALID);
        }
        boolean creating = row == null;
        AccountProfileSpecDTO previous = readSpec(row);
        int previousVersion = creating ? 0 : row.getProfileVersion();
        boolean changed = creating || !Objects.equals(previous, next)
                || !Objects.equals(row == null ? null : row.getContentTypesJson(), account.getContentTypesJson())
                || defaultsSave && row.getProfileSchemaVersion() < schemaVersion
                || !AccountProfileSourceEnum.USER_CONFIRMED.getValue().equals(row.getProfileSource());
        if (!changed && (metadata == null || metadata.equals(object(row.getMetaJson())))) {
            return snapshot(account.getWorkspaceId(), account.getId(), account.getIdentityVersion(), row,
                    account.getPlatformKey(), AccountContentPolicy.types(account.getContentTypesJson(), true));
        }
        if (creating) {
            row = new TbAccountProfile();
            row.setWorkspaceId(account.getWorkspaceId());
            row.setPlatformAccountId(account.getId());
            row.setVersion(0L);
            row.setProfileVersion(INITIAL_PROFILE_VERSION);
            row.setMetaJson("{}");
            row.setConstraintJson("{}");
            row.setCreateUserId(operatorId);
        } else if (changed) {
            if (previousVersion == Integer.MAX_VALUE) {
                throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
            }
            row.setProfileVersion(previousVersion + 1);
        }
        row.setProfileSchemaVersion(schemaVersion);
        row.setProfileSource(AccountProfileSourceEnum.USER_CONFIRMED.getValue());
        row.setContentTypesJson(account.getContentTypesJson());
        row.setIpPositioning(next.positioning());
        row.setDomain(next.domain());
        row.setTopicsJson(JsonPayloads.toTextArrayJson(next.topics()));
        row.setAudience(next.audience());
        row.setLanguageTag(next.languageTag());
        row.setWritingPersona(next.writingPersona());
        row.setStyleProfile(next.writingStyle());
        row.setVisualStyle(next.visualStyle());
        ObjectNode constraint = object(row.getConstraintJson());
        constraint.setAll((ObjectNode) JsonPayloads.toJsonNode(next.constraints()));
        if (next.mediaPreferences() == null) constraint.remove(MEDIA_PREFERENCES_KEY);
        else constraint.set(MEDIA_PREFERENCES_KEY, objectMapper.valueToTree(next.mediaPreferences()));
        if (next.contentDefaults() == null) constraint.remove(CONTENT_DEFAULTS_KEY);
        else constraint.set(CONTENT_DEFAULTS_KEY, objectMapper.valueToTree(next.contentDefaults()));
        row.setConstraintJson(constraint.toString());
        if (metadata != null) {
            row.setMetaJson(metadata.toString());
        }
        row.setUpdateUserId(operatorId);
        try {
            int affected = creating ? profileMapper.insert(row) : profileMapper.updateById(row);
            if (affected != 1) {
                throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
            }
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
        }
        var summary = JsonPayloads.objectNode().put("workspaceId", account.getWorkspaceId())
                .put("accountId", String.valueOf(account.getId())).put("identityVersion", account.getIdentityVersion())
                .put("profileVersion", row.getProfileVersion());
        if (administratorId == null) {
            auditLogService.recordWorkspaceAction(context, PROFILE_RESOURCE, row.getId(), SAVE_PROFILE_ACTION,
                    String.valueOf(previousVersion), String.valueOf(row.getProfileVersion()), summary);
        } else {
            auditLogService.recordSystemAction(administratorId, PROFILE_RESOURCE, row.getId(), "socialPlatform.account.savePreferences",
                    String.valueOf(previousVersion), String.valueOf(row.getProfileVersion()), "succeeded",
                    String.valueOf(Code.SUCCESS.getCode()), summary);
        }
        return snapshot(account.getWorkspaceId(), account.getId(), account.getIdentityVersion(), row,
                account.getPlatformKey(), AccountContentPolicy.types(account.getContentTypesJson(), true));
    }

    private TbAccountProfile profileFor(Long workspaceId, Long accountId) {
        var rows = profileMapper.selectList(Wrappers.<TbAccountProfile>lambdaQuery()
                .eq(TbAccountProfile::getWorkspaceId, workspaceId).eq(TbAccountProfile::getPlatformAccountId, accountId)
                .orderByAsc(TbAccountProfile::getId).last(DUPLICATE_DETECTION_LIMIT));
        if (rows.size() > 1) {
            throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
        }
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private AccountProfileSnapshotDTO snapshot(Long workspaceId, Long accountId, Integer identityVersion, TbAccountProfile row,
            String platformKey, List<String> preferred) {
        if (identityVersion == null || identityVersion < INITIAL_PROFILE_VERSION) {
            throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
        }
        AccountProfileSpecDTO spec = readSpec(row);
        var platform = identityService.platform(platformKey);
        return new AccountProfileSnapshotDTO(workspaceId, accountId, identityVersion,
                row == null ? 0 : row.getProfileVersion(),
                row == null ? AccountProfileSpecDTO.SCHEMA_VERSION : row.getProfileSchemaVersion(),
                row == null ? null : row.getProfileSource(), spec, platform == null ? null : AccountContentPolicy.platformDefaults(platform.declaredContentTypes(), platform.contentDefaults()),
                platform == null ? List.of() : platform.declaredContentTypes(), preferred, platformKey);
    }

    private AccountProfileSpecDTO readSpec(TbAccountProfile row) {
        if (row == null) {
            return normalize(new AccountProfileSpecDTO("", "", List.of(), "", "", "", "", "", null, null));
        }
        if (row.getProfileVersion() == null || row.getProfileVersion() < INITIAL_PROFILE_VERSION
                || (row.getProfileSchemaVersion() == null
                    || row.getProfileSchemaVersion() < AccountProfileSpecDTO.LEGACY_SCHEMA_VERSION
                        || row.getProfileSchemaVersion() > AccountProfileSpecDTO.SCHEMA_VERSION)
                || Arrays.stream(AccountProfileSourceEnum.values()).noneMatch(value -> value.getValue().equals(row.getProfileSource()))) {
            throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
        }
        ObjectNode constraint = object(row.getConstraintJson());
        JsonNode topics = JsonPayloads.parseJson(TextValues.blankDefault(row.getTopicsJson(), "[]"));
        if (topics == null) {
            throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
        }
        return normalize(new AccountProfileSpecDTO(row.getIpPositioning(), row.getDomain(),
                textArray(topics), row.getAudience(), row.getLanguageTag(),
                row.getWritingPersona(), row.getStyleProfile(), row.getVisualStyle(),
                new AccountProfileSpecDTO.Constraints(JsonPayloads.textField(constraint, "tone"),
                        JsonPayloads.textField(constraint, "notes"), textArray(constraint.get("avoidTerms")),
                        textArray(constraint.get("mustPreserve"))), readMedia(constraint, row.getProfileSchemaVersion()),
                readDefaults(constraint, row.getProfileSchemaVersion())));
    }

    private AccountProfileSpecDTO normalize(AccountProfileSpecDTO input) {
        String language = text(input.languageTag());
        if (!language.isEmpty()) {
            try {
                language = new Locale.Builder().setLanguageTag(language).build().toLanguageTag();
            } catch (IllformedLocaleException exception) {
                throw new BusinessException(Code.ACCOUNT_PROFILE_INVALID, "语言标签不合法");
            }
        }
        var constraints = input.constraints();
        return new AccountProfileSpecDTO(text(input.positioning()), text(input.domain()), normalizeList(input.topics()),
                text(input.audience()), language, text(input.writingPersona()), text(input.writingStyle()), text(input.visualStyle()),
                new AccountProfileSpecDTO.Constraints(constraints == null ? "" : text(constraints.tone()),
                        constraints == null ? "" : text(constraints.notes()),
                        constraints == null ? List.of() : normalizeList(constraints.avoidTerms()),
                        constraints == null ? List.of() : normalizeList(constraints.mustPreserve())), normalizeMedia(input.mediaPreferences()),
                normalizeDefaults(input.contentDefaults()));
    }

    /** 只读取本模块有类型的扩展命名空间；历史格式不得夹带未声明的新字段。 */
    private AccountProfileSpecDTO.MediaPreferences readMedia(ObjectNode constraint, int schemaVersion) {
        JsonNode node = constraint.get(MEDIA_PREFERENCES_KEY);
        if (node == null || node.isNull()) return null;
        if (schemaVersion < AccountProfileSpecDTO.MEDIA_SCHEMA_VERSION) {
            throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
        }
        try {
            AccountProfileSpecDTO.MediaPreferences value = objectMapper.readerFor(AccountProfileSpecDTO.MediaPreferences.class)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT).readValue(node.toString());
            if (!validator.validate(value).isEmpty()) throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
            return value;
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
        }
    }

    /** 以严格类型读取新默认；不把字符串数字或未知参数当作可用配置。 */
    private AccountContentDefaultsDTO readDefaults(ObjectNode constraint, int schemaVersion) {
        JsonNode node = constraint.get(CONTENT_DEFAULTS_KEY);
        if (node == null || node.isNull()) return null;
        if (schemaVersion != AccountProfileSpecDTO.SCHEMA_VERSION) throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
        try {
            AccountContentDefaultsDTO value = objectMapper.readerFor(AccountContentDefaultsDTO.class)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT).readValue(node.toString());
            if (!validator.validate(value).isEmpty()) throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
            return value;
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
        }
    }

    /** 空模块统一省略；比例约分，等效默认值重复保存不制造新业务版本。 */
    private AccountContentDefaultsDTO normalizeDefaults(AccountContentDefaultsDTO input) {
        return AccountContentPolicy.normalizeDefaults(input);
    }

    /** 空模块不写入 JSON；同一有效偏好的空白和重复语言不制造业务版本变化。 */
    private AccountProfileSpecDTO.MediaPreferences normalizeMedia(AccountProfileSpecDTO.MediaPreferences input) {
        if (input == null) return null;
        var text = input.text();
        var image = input.image();
        var video = input.video();
        var audio = input.audio();
        var code = input.code();
        var normalizedText = text == null ? null : new AccountProfileSpecDTO.TextPreferences(
                optional(text.structure()), optional(text.lengthPreference()), optional(text.referenceStyle()));
        if (normalizedText != null && normalizedText.structure() == null && normalizedText.lengthPreference() == null
                && normalizedText.referenceStyle() == null) normalizedText = null;
        var normalizedImage = image == null ? null : new AccountProfileSpecDTO.ImagePreferences(
                optional(image.style()), optional(image.composition()), optional(image.aspectRatio()), image.imageCount());
        if (normalizedImage != null && normalizedImage.style() == null && normalizedImage.composition() == null
                && normalizedImage.aspectRatio() == null && normalizedImage.imageCount() == null) normalizedImage = null;
        var normalizedVideo = video == null ? null : new AccountProfileSpecDTO.VideoPreferences(
                optional(video.narrativeStyle()), optional(video.pace()), optional(video.durationPreference()), optional(video.subtitleStyle()));
        if (normalizedVideo != null && normalizedVideo.narrativeStyle() == null && normalizedVideo.pace() == null
                && normalizedVideo.durationPreference() == null && normalizedVideo.subtitleStyle() == null) normalizedVideo = null;
        var normalizedAudio = audio == null ? null : new AccountProfileSpecDTO.AudioPreferences(
                optional(audio.voiceStyle()), optional(audio.pace()), optional(audio.durationPreference()), optional(audio.musicStyle()));
        if (normalizedAudio != null && normalizedAudio.voiceStyle() == null && normalizedAudio.pace() == null
                && normalizedAudio.durationPreference() == null && normalizedAudio.musicStyle() == null) normalizedAudio = null;
        var languages = code == null || code.languages() == null ? List.<String>of()
                : normalizeList(code.languages()).stream().distinct().toList();
        var normalizedCode = code == null ? null : new AccountProfileSpecDTO.CodePreferences(
                languages.isEmpty() ? null : languages, optional(code.style()), optional(code.documentationStyle()), optional(code.exampleDepth()));
        if (normalizedCode != null && normalizedCode.languages() == null && normalizedCode.style() == null
                && normalizedCode.documentationStyle() == null && normalizedCode.exampleDepth() == null) normalizedCode = null;
        return normalizedText == null && normalizedImage == null && normalizedVideo == null && normalizedAudio == null && normalizedCode == null
                ? null : new AccountProfileSpecDTO.MediaPreferences(normalizedText, normalizedImage, normalizedVideo, normalizedAudio, normalizedCode);
    }

    /** 旧格式保存只更新原有共同字段，并保留其无法表达的新版媒介模块。 */
    private AccountProfileSpecDTO withMedia(AccountProfileSpecDTO profile, AccountProfileSpecDTO.MediaPreferences media) {
        return new AccountProfileSpecDTO(profile.positioning(), profile.domain(), profile.topics(), profile.audience(),
                profile.languageTag(), profile.writingPersona(), profile.writingStyle(), profile.visualStyle(), profile.constraints(), media,
                profile.contentDefaults());
    }

    private AccountProfileSpecDTO withDefaults(AccountProfileSpecDTO profile, AccountContentDefaultsDTO defaults) {
        return new AccountProfileSpecDTO(profile.positioning(), profile.domain(), profile.topics(), profile.audience(),
                profile.languageTag(), profile.writingPersona(), profile.writingStyle(), profile.visualStyle(), profile.constraints(),
                profile.mediaPreferences(), defaults);
    }

    /** 已明确保存统一默认后，旧画像请求不能重新写入另一份图片规格。 */
    private AccountProfileSpecDTO.MediaPreferences withoutLegacyImageDefaults(AccountProfileSpecDTO.MediaPreferences media) {
        if (media == null || media.image() == null) return media;
        var image = media.image();
        return normalizeMedia(new AccountProfileSpecDTO.MediaPreferences(media.text(),
                new AccountProfileSpecDTO.ImagePreferences(image.style(), image.composition(), null, null),
                media.video(), media.audio(), media.code()));
    }

    private static String optional(String value) {
        String normalized = text(value);
        return normalized.isEmpty() ? null : normalized;
    }

    private List<String> normalizeList(List<String> values) {
        return values == null ? List.of() : values.stream().map(AccountProfileService::text).toList();
    }

    private List<String> textArray(JsonNode node) {
        if (node == null || node.isNull()) {
            return List.of();
        }
        if (!node.isArray()) {
            throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
        }
        for (JsonNode value : node) {
            if (!value.isTextual()) {
                throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
            }
        }
        return JsonPayloads.parseTextArray(node.toString());
    }

    private ObjectNode object(String value) {
        JsonNode node = JsonPayloads.parseJson(TextValues.blankDefault(value, "{}"));
        if (!(node instanceof ObjectNode object)) {
            throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
        }
        return object.deepCopy();
    }

    private static String text(String value) {
        return TextValues.trimToEmpty(value);
    }
}
