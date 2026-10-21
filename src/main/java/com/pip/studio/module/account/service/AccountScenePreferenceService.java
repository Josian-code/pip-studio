package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.common.util.TextValues;
import com.pip.studio.module.account.entity.TbPublishPreference;
import com.pip.studio.module.account.mapper.TbPublishPreferenceMapper;
import com.pip.studio.module.account.model.form.AccountScenePreferenceSaveForm;
import com.pip.studio.module.account.model.vo.AccountScenePreferenceVO;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.material.service.TemplateOptionService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import jakarta.validation.Validator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

/** 原位维护已有消费者的场景软偏好，画像、身份和凭据不经本服务写入。 */
@Service
public class AccountScenePreferenceService {
    /** 现有微信图文消费者的默认排版主题。 */
    private static final String DEFAULT_THEME = "professional-clean";
    /** 微信贴图消费者默认画布，单位：像素。 */
    private static final String DEFAULT_RATIO = "1280:1707";
    /** 微信贴图默认张数，单位：张。 */
    private static final int DEFAULT_COUNT = 3;
    /** 微信贴图默认文案长度，单位：字。 */
    private static final int DEFAULT_CAPTION_WORDS = 120;
    /** 现有图片生产支持的画布边界，单位：像素。 */
    private static final int MIN_SIZE = 512, MAX_SIZE = 4096;
    /** 仅多读一条检测重复事实，单位：行。 */
    private static final String DUPLICATE_DETECTION_LIMIT = "limit 2";
    /** 复用当前草稿和人工触发模式；偏好不会开启自动发送。 */
    private static final String DRAFT_MODE = "wechat_draft", MANUAL_FREQUENCY = "manual";
    /** 现有消费者的默认风险条件，发送须进入 Job 并明确确认。 */
    private static final String DEFAULT_RISK_RULE = "{\"draftSubmitRequiresJob\":true,\"highCostRequiresCommand\":true}";
    /** 场景偏好的审计资源及动作，不对应外部发送。 */
    private static final String RESOURCE = "account_scene_preference", ACTION = "account.scenePreference.save";
    private final TbPublishPreferenceMapper preferences;
    private final PlatformAccountIdentityService identities;
    private final TemplateOptionService templates;
    private final AuditLogService audit;
    private final Validator validator;
    private final AccountProfileService profiles;

    @Autowired
    public AccountScenePreferenceService(TbPublishPreferenceMapper preferences, PlatformAccountIdentityService identities,
            TemplateOptionService templates, AuditLogService audit, Validator validator, AccountProfileService profiles) {
        this.preferences = preferences; this.identities = identities; this.templates = templates;
        this.audit = audit; this.validator = validator; this.profiles = profiles;
    }

    /** 历史测试及未使用统一默认的消费者构造，不创建新的配置 Owner。 */
    public AccountScenePreferenceService(TbPublishPreferenceMapper preferences, PlatformAccountIdentityService identities,
            TemplateOptionService templates, AuditLogService audit, Validator validator) {
        this(preferences, identities, templates, audit, validator, null);
    }

    /** 只读查询显式账号的已有偏好，无记录不在 GET 中初始化。 */
    public AccountScenePreferenceVO snapshot(WorkspaceRequestContext context, Long accountId) {
        var identity = identities.snapshot(context, accountId);
        boolean supported = PlatformAccountService.PLATFORM_WECHAT_MP.equals(identity.platformKey());
        return view(context.getWorkspaceId(), accountId, identity.identityVersion(), supported,
                supported ? row(context.getWorkspaceId(), accountId) : null);
    }

    /** 在账号锁内校验身份和偏好版本，保留未展示的元数据与历史发送设置。 */
    @Transactional(rollbackFor = Exception.class)
    public AccountScenePreferenceVO save(WorkspaceRequestContext context, AccountScenePreferenceSaveForm form) {
        if (form == null || !validator.validate(form).isEmpty()) throw new BusinessException(Code.ACCOUNT_CONFIG_INVALID);
        if (!Objects.equals(context.getWorkspaceId(), form.workspaceId())) throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        var account = identities.lockAccount(context, form.accountId(), WorkspacePermissionEnum.ACCOUNT_MANAGE);
        if (!PlatformAccountService.PLATFORM_WECHAT_MP.equals(account.getPlatformKey())) throw new BusinessException(Code.ACCOUNT_CONFIG_INVALID);
        var row = row(context.getWorkspaceId(), form.accountId());
        Long before = row == null ? null : row.getVersion();
        if (!Objects.equals(before, form.expectedVersion()) || !Objects.equals(account.getIdentityVersion(), form.expectedIdentityVersion())) {
            throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
        }
        String[] size = form.stickerDefaultRatio().split(":");
        for (String dimension : size) {
            int pixels = Integer.parseInt(dimension);
            if (pixels < MIN_SIZE || pixels > MAX_SIZE) throw new BusinessException(Code.ACCOUNT_CONFIG_INVALID);
        }
        ObjectNode meta = metadata(row);
        // 统一默认已经被明确保存时，旧入口仅维护排版/文案；历史规格只读保留。
        var profile = profiles == null ? null : profiles.snapshot(context, form.accountId());
        if (profile != null && profile.profileVersion() > 0 && profile.schemaVersion()
                == com.pip.studio.module.account.model.dto.AccountProfileSpecDTO.SCHEMA_VERSION
                && (form.stickerDefaultImageCount() != meta.path("stickerDefaultImageCount").asInt(DEFAULT_COUNT)
                    || !form.stickerDefaultRatio().equals(meta.path("stickerDefaultRatio").asText(DEFAULT_RATIO)))) {
            throw new BusinessException(Code.ACCOUNT_CONFIG_INVALID, "请在创作默认中修改图片尺寸和张数");
        }
        String theme = form.defaultTheme().trim();
        // 历史自定义主题允许原样保留；换主题只接受当前真实模板。
        if (!theme.equals(meta.path("defaultTheme").asText(DEFAULT_THEME))
                && templates.themeOptions().stream().noneMatch(option -> theme.equals(option.getName()))) {
            throw new BusinessException(Code.ACCOUNT_CONFIG_INVALID, "排版主题已失效，请重新选择");
        }
        ObjectNode next = meta.deepCopy();
        next.put("defaultTheme", theme).put("stickerDefaultImageCount", form.stickerDefaultImageCount())
                .put("stickerDefaultRatio", form.stickerDefaultRatio()).put("stickerDefaultCaptionWords", form.stickerDefaultCaptionWords())
                .put("stickerNotes", TextValues.trimToEmpty(form.stickerNotes()));
        if (row != null && next.equals(meta)) return view(context.getWorkspaceId(), form.accountId(), account.getIdentityVersion(), true, row);
        boolean creating = row == null;
        if (creating) {
            row = new TbPublishPreference();
            row.setWorkspaceId(context.getWorkspaceId()); row.setPlatformAccountId(form.accountId()); row.setVersion(0L);
            row.setCreateUserId(context.getOperatorUserId());
            row.setPublishMode(DRAFT_MODE); row.setFrequencyRule(MANUAL_FREQUENCY);
            row.setAutoPublishEnabled(false); row.setRequireConfirmation(true);
            row.setRiskRuleJson(DEFAULT_RISK_RULE); row.setTimeWindowJson("{}");
        }
        row.setMetaJson(next.toString()); row.setUpdateUserId(context.getOperatorUserId());
        int affected = creating ? preferences.insert(row) : preferences.updateById(row);
        if (affected != 1) throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
        audit.recordWorkspaceAction(context, RESOURCE, row.getId(), ACTION, before == null ? null : before.toString(),
                String.valueOf(row.getVersion()), JsonPayloads.objectNode().put("accountId", String.valueOf(form.accountId())));
        return view(context.getWorkspaceId(), form.accountId(), account.getIdentityVersion(), true, row);
    }

    /** 有界检测历史重复偏好，拒绝任取一条覆盖。 */
    private TbPublishPreference row(Long workspaceId, Long accountId) {
        var rows = preferences.selectList(Wrappers.<TbPublishPreference>lambdaQuery()
                .eq(TbPublishPreference::getWorkspaceId, workspaceId).eq(TbPublishPreference::getPlatformAccountId, accountId)
                .orderByAsc(TbPublishPreference::getId).last(DUPLICATE_DETECTION_LIMIT));
        if (rows.size() > 1) throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    /** 保留历史 JSON 的未知字段，损坏内容不可静默覆盖。 */
    private ObjectNode metadata(TbPublishPreference row) {
        var node = JsonPayloads.parseJson(row == null ? "{}" : TextValues.blankDefault(row.getMetaJson(), "{}"));
        if (!(node instanceof ObjectNode object)) throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
        return object;
    }

    private AccountScenePreferenceVO view(Long workspaceId, Long accountId, int identityVersion, boolean supported, TbPublishPreference row) {
        var meta = metadata(row);
        return new AccountScenePreferenceVO(String.valueOf(workspaceId), String.valueOf(accountId), identityVersion,
                row == null ? null : String.valueOf(row.getVersion()), supported, meta.path("defaultTheme").asText(DEFAULT_THEME),
                meta.path("stickerDefaultImageCount").asInt(DEFAULT_COUNT), meta.path("stickerDefaultRatio").asText(DEFAULT_RATIO),
                meta.path("stickerDefaultCaptionWords").asInt(DEFAULT_CAPTION_WORDS), meta.path("stickerNotes").asText(""));
    }
}
