package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.AccountProfileSourceEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.common.util.TextValues;
import com.pip.studio.module.account.entity.TbAccountProfile;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.mapper.TbAccountProfileMapper;
import com.pip.studio.module.account.model.dto.AccountProfileSnapshotDTO;
import com.pip.studio.module.account.model.dto.AccountProfileSpecDTO;
import com.pip.studio.module.account.model.form.AccountProfileSaveForm;
import com.pip.studio.module.account.model.form.PlatformAccountSaveForm;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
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
@RequiredArgsConstructor
public class AccountProfileService {
    /** 当前可读写画像格式版本。 */
    private static final int SCHEMA_VERSION = 1;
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

    /**
     * 读取账号当前画像及身份版本；无画像时返回空偏好，不在 GET 中补建记录。
     *
     * @param context 明确空间及真实操作者，重新核验账号读取权限
     * @param accountId 明确账号 ID
     * @return 当前画像快照，供编辑及 Brief 冻结，不是历史版本查询
     */
    public AccountProfileSnapshotDTO snapshot(WorkspaceRequestContext context, Long accountId) {
        var identity = identityService.snapshot(context, accountId);
        return snapshot(context.getWorkspaceId(), accountId, identity.identityVersion(), profileFor(context.getWorkspaceId(), accountId));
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
        if (form == null || !validator.validate(form).isEmpty() || !Objects.equals(form.schemaVersion(), SCHEMA_VERSION)) {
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
        return persist(context, account, row, normalize(form.profile()), null);
    }

    // 旧微信设置显式保存同样走画像版本 Owner；未展示的语言和限制项保留，不清空新接口的配置。
    @Transactional(rollbackFor = Exception.class)
    AccountProfileSnapshotDTO saveSettingsProfile(WorkspaceRequestContext context, Long accountId, PlatformAccountSaveForm form) {
        TbPlatformAccount account = identityService.lockAccount(context, accountId, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        TbAccountProfile row = profileFor(context.getWorkspaceId(), accountId);
        AccountProfileSpecDTO previous = readSpec(row);
        List<String> topics = Arrays.stream(text(form.getTopics()).split("\\R")).map(AccountProfileService::text)
                .filter(value -> !value.isEmpty()).toList();
        AccountProfileSpecDTO next = new AccountProfileSpecDTO(text(form.getNotes()),
                topics.isEmpty() ? "" : topics.getFirst(), topics, text(form.getAudience()),
                previous.languageTag(), TextValues.blankDefault(form.getWritingPersona(), "industry-observer"),
                text(form.getStyleProfile()), TextValues.blankDefault(form.getDefaultTheme(), "professional-clean"),
                new AccountProfileSpecDTO.Constraints(text(form.getTone()), text(form.getNotes()),
                        previous.constraints().avoidTerms(), previous.constraints().mustPreserve()));
        ObjectNode metadata = object(row == null ? "{}" : row.getMetaJson());
        metadata.put("notes", text(form.getNotes()));
        metadata.put("defaultTheme", TextValues.blankDefault(form.getDefaultTheme(), "professional-clean"));
        metadata.put("source", "settings");
        return persist(context, account, row, normalize(next), metadata);
    }

    private AccountProfileSnapshotDTO persist(WorkspaceRequestContext context, TbPlatformAccount account,
                                              TbAccountProfile row, AccountProfileSpecDTO next, ObjectNode metadata) {
        if (!validator.validate(next).isEmpty()) {
            throw new BusinessException(Code.ACCOUNT_PROFILE_INVALID);
        }
        boolean creating = row == null;
        AccountProfileSpecDTO previous = readSpec(row);
        int previousVersion = creating ? 0 : row.getProfileVersion();
        boolean changed = creating || !Objects.equals(previous, next)
                || !AccountProfileSourceEnum.USER_CONFIRMED.getValue().equals(row.getProfileSource());
        if (!changed && (metadata == null || metadata.equals(object(row.getMetaJson())))) {
            return snapshot(context.getWorkspaceId(), account.getId(), account.getIdentityVersion(), row);
        }
        if (creating) {
            row = new TbAccountProfile();
            row.setWorkspaceId(context.getWorkspaceId());
            row.setPlatformAccountId(account.getId());
            row.setVersion(0L);
            row.setProfileVersion(INITIAL_PROFILE_VERSION);
            row.setMetaJson("{}");
            row.setConstraintJson("{}");
            row.setCreateUserId(context.getOperatorUserId());
        } else if (changed) {
            if (previousVersion == Integer.MAX_VALUE) {
                throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
            }
            row.setProfileVersion(previousVersion + 1);
        }
        row.setProfileSchemaVersion(SCHEMA_VERSION);
        row.setProfileSource(AccountProfileSourceEnum.USER_CONFIRMED.getValue());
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
        row.setConstraintJson(constraint.toString());
        if (metadata != null) {
            row.setMetaJson(metadata.toString());
        }
        row.setUpdateUserId(context.getOperatorUserId());
        try {
            int affected = creating ? profileMapper.insert(row) : profileMapper.updateById(row);
            if (affected != 1) {
                throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
            }
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
        }
        auditLogService.recordWorkspaceAction(context, PROFILE_RESOURCE, row.getId(), SAVE_PROFILE_ACTION,
                String.valueOf(previousVersion), String.valueOf(row.getProfileVersion()),
                JsonPayloads.objectNode().put("accountId", String.valueOf(account.getId()))
                        .put("identityVersion", account.getIdentityVersion()).put("profileVersion", row.getProfileVersion()));
        return snapshot(context.getWorkspaceId(), account.getId(), account.getIdentityVersion(), row);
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

    private AccountProfileSnapshotDTO snapshot(Long workspaceId, Long accountId, Integer identityVersion, TbAccountProfile row) {
        if (identityVersion == null || identityVersion < INITIAL_PROFILE_VERSION) {
            throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
        }
        AccountProfileSpecDTO spec = readSpec(row);
        return new AccountProfileSnapshotDTO(workspaceId, accountId, identityVersion,
                row == null ? 0 : row.getProfileVersion(), SCHEMA_VERSION,
                row == null ? null : row.getProfileSource(), spec);
    }

    private AccountProfileSpecDTO readSpec(TbAccountProfile row) {
        if (row == null) {
            return normalize(new AccountProfileSpecDTO("", "", List.of(), "", "", "", "", "", null));
        }
        if (row.getProfileVersion() == null || row.getProfileVersion() < INITIAL_PROFILE_VERSION
                || !Objects.equals(row.getProfileSchemaVersion(), SCHEMA_VERSION)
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
                        textArray(constraint.get("mustPreserve")))));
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
                        constraints == null ? List.of() : normalizeList(constraints.mustPreserve())));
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
