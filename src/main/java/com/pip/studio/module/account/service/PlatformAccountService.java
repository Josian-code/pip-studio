package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.SecretMaskUtils;
import com.pip.studio.common.util.TextValues;
import com.pip.studio.module.account.entity.TbAccountProfile;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.entity.TbPublishPreference;
import com.pip.studio.module.account.entity.TbWorkspaceCredential;
import com.pip.studio.module.account.mapper.TbAccountProfileMapper;
import com.pip.studio.module.account.mapper.TbPlatformAccountMapper;
import com.pip.studio.module.account.mapper.TbPublishPreferenceMapper;
import com.pip.studio.module.account.mapper.TbWorkspaceCredentialMapper;
import com.pip.studio.module.account.model.dto.PlatformAccountPublishCredentialDTO;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.model.form.PlatformAccountSaveForm;
import com.pip.studio.module.account.model.form.PlatformAccountSwitchForm;
import com.pip.studio.module.account.model.vo.PlatformAccountDetailVO;
import com.pip.studio.module.account.model.vo.PlatformAccountListVO;
import com.pip.studio.module.account.model.vo.PlatformAccountSaveVO;
import com.pip.studio.module.account.model.vo.PlatformAccountSwitchVO;
import com.pip.studio.module.account.model.vo.PlatformAccountVO;
import com.pip.studio.module.material.service.TemplateOptionService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 平台账号用例服务，负责 v1.1 Workspace 内平台账号、画像和发布偏好。
 */
@Service
@RequiredArgsConstructor
public class PlatformAccountService {

    /**
     * v1.1 微信公众号平台标识。
     */
    public static final String PLATFORM_WECHAT_MP = "wechat_mp";
    /**
     * 平台账号 active 状态。
     */
    private static final String STATUS_ACTIVE = "active";
    /**
     * 平台账号已删除状态。
     */
    private static final String STATUS_DELETED = "deleted";
    /**
     * 平台账号未配置授权状态。
     */
    private static final String AUTH_STATUS_UNCONFIGURED = "unconfigured";
    /**
     * 平台账号已配置凭据引用状态。
     */
    private static final String AUTH_STATUS_CONFIGURED = "configured";
    /**
     * 平台账号缺少 Secret 的授权状态。
     */
    private static final String AUTH_STATUS_MISSING_SECRET = "missing_secret";
    /**
     * 发布偏好默认模式：创建微信草稿。
     */
    private static final String PUBLISH_MODE_WECHAT_DRAFT = "wechat_draft";
    /**
     * 公众号贴图固定图片比例。
     */
    private static final String FIXED_STICKER_RATIO = "1280:1707";
    /**
     * 凭据已配置时返回给前端的脱敏占位。
     */
    private static final String CONFIGURED_SECRET_MASK = "***";
    /**
     * 微信平台账号凭据类型。
     */
    private static final String CREDENTIAL_TYPE_WECHAT_MP_SECRET = "wechat_mp_secret";

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final WorkspaceService workspaceApplicationService;
    private final WorkspaceContextService workspaceContextService;
    private final TbPlatformAccountMapper platformAccountMapper;
    private final TbAccountProfileMapper profileMapper;
    private final TbPublishPreferenceMapper publishPreferenceMapper;
    private final TbWorkspaceCredentialMapper workspaceCredentialMapper;
    private final TemplateOptionService templateOptionService;

    /**
     * 查询当前 Workspace 下平台账号列表。
     *
     * @param userId 当前操作者用户 ID
     * @return 平台账号列表响应
     */
    public PlatformAccountListVO listAccounts(Long userId) {
        Long workspaceId = workspaceIdForUser(userId);
        List<TbPlatformAccount> rows = listPlatformAccounts(workspaceId);
        List<PlatformAccountVO> accounts = rows.stream()
                .map(this::toPlatformAccount)
                .toList();
        PlatformAccountVO activeAccount = accounts.stream()
                .filter(account -> Boolean.TRUE.equals(account.getActive()))
                .findFirst()
                .orElse(accounts.isEmpty() ? null : accounts.getFirst());
        return PlatformAccountListVO.builder()
                .ok(true)
                .activeAccount(activeAccount)
                .accounts(accounts)
                .build();
    }

    /**
     * 查询当前 Workspace 的激活平台账号快照，供 Shell、Settings、Dashboard 聚合使用。
     *
     * @param userId 当前操作者用户 ID
     * @return 当前平台账号快照
     */
    public PlatformAccountShellDTO activeShell(Long userId) {
        Long workspaceId = workspaceIdForUser(userId);
        return toShell(activePlatformAccount(workspaceId));
    }

    /**
     * 查询设置页选中的平台账号快照。
     *
     * @param userId            当前操作者用户 ID
     * @param platformAccountId 平台账号 ID，未传时读取当前激活账号
     * @param mode              表单模式，new 时返回 null
     * @return 选中的平台账号快照
     */
    public PlatformAccountShellDTO selectedShell(Long userId, Long platformAccountId, String mode) {
        Long workspaceId = workspaceIdForUser(userId);
        if ("new".equalsIgnoreCase(text(mode))) {
            return null;
        }
        TbPlatformAccount account = platformAccountId == null
                ? activePlatformAccount(workspaceId)
                : requirePlatformAccount(workspaceId, platformAccountId);
        return toShell(account);
    }

    /**
     * 查询当前用户默认 Workspace 内的当前平台账号快照，缺少账号时返回 null。
     *
     * @param userId 当前操作者用户 ID
     * @return 当前平台账号快照
     */
    public PlatformAccountShellDTO activeShellOrNull(Long userId) {
        Long workspaceId = workspaceIdForUser(userId);
        return toShell(activePlatformAccount(workspaceId));
    }

    /**
     * 查询当前用户默认 Workspace 内指定平台账号快照，缺少 ID 或账号不存在时返回 null。
     *
     * @param userId            当前操作者用户 ID
     * @param platformAccountId 平台账号 ID
     * @return 平台账号快照
     */
    public PlatformAccountShellDTO shellByIdOrNull(Long userId, Long platformAccountId) {
        if (platformAccountId == null) {
            return null;
        }
        Long workspaceId = workspaceIdForUser(userId);
        TbPlatformAccount account = platformAccountMapper.selectOne(new LambdaQueryWrapper<TbPlatformAccount>()
                .eq(TbPlatformAccount::getWorkspaceId, workspaceId)
                .eq(TbPlatformAccount::getId, platformAccountId)
                .eq(TbPlatformAccount::getStatus, STATUS_ACTIVE)
                .last("limit 1"));
        return toShell(account);
    }

    /**
     * 按平台账号 ID 查询当前 Workspace 内的平台账号快照。
     *
     * @param userId            当前操作者用户 ID
     * @param platformAccountId 平台账号 ID，未传时读取当前激活账号
     * @return 平台账号快照
     */
    public PlatformAccountShellDTO shellById(Long userId, Long platformAccountId) {
        Long workspaceId = workspaceIdForUser(userId);
        TbPlatformAccount account = platformAccountId == null
                ? activePlatformAccount(workspaceId)
                : requirePlatformAccount(workspaceId, platformAccountId);
        return toShell(account);
    }

    /**
     * 按工作空间上下文查询平台账号快照，供业务模块在 Workspace 边界内构造运营上下文。
     *
     * @param context           工作空间请求上下文
     * @param platformAccountId 平台账号 ID，未传时读取上下文当前账号
     * @return 平台账号快照；上下文缺失或账号不存在时返回 null
     */
    public PlatformAccountShellDTO shellForContext(WorkspaceRequestContext context, Long platformAccountId) {
        if (context == null || context.getWorkspaceId() == null) {
            return null;
        }
        Long accountId = platformAccountId == null ? context.getActivePlatformAccountId() : platformAccountId;
        TbPlatformAccount account = accountId == null
                ? activePlatformAccount(context.getWorkspaceId())
                : platformAccountMapper.selectOne(new LambdaQueryWrapper<TbPlatformAccount>()
                .eq(TbPlatformAccount::getWorkspaceId, context.getWorkspaceId())
                .eq(TbPlatformAccount::getId, accountId)
                .eq(TbPlatformAccount::getStatus, STATUS_ACTIVE)
                .last("limit 1"));
        return toShell(account);
    }

    /**
     * 查询当前 Workspace 的平台账号快照列表。
     *
     * @param userId 当前操作者用户 ID
     * @return 平台账号快照列表
     */
    public List<PlatformAccountShellDTO> shellList(Long userId) {
        Long workspaceId = workspaceIdForUser(userId);
        return listPlatformAccounts(workspaceId).stream()
                .map(this::toShell)
                .toList();
    }

    /**
     * 查询微信草稿发布所需的后端内部凭据快照。
     *
     * @param userId            当前操作者用户 ID
     * @param platformAccountId 平台账号 ID，未传时读取当前激活账号
     * @return 微信发布凭据；账号不存在时返回 null
     */
    public PlatformAccountPublishCredentialDTO wechatPublishCredential(Long userId, Long platformAccountId) {
        Long workspaceId = workspaceIdForUser(userId);
        TbPlatformAccount account = platformAccountId == null
                ? activePlatformAccount(workspaceId)
                : requirePlatformAccount(workspaceId, platformAccountId);
        return toPublishCredential(account, "");
    }

    /**
     * 基于平台账号快照查询微信草稿发布凭据。
     *
     * @param userId  当前操作者用户 ID
     * @param account 平台账号 Shell 快照
     * @return 微信发布凭据；账号不存在时返回 null
     */
    public PlatformAccountPublishCredentialDTO wechatPublishCredential(Long userId, PlatformAccountShellDTO account) {
        String inlineSecret = isMaskedSecret(account == null ? null : account.getWechatSecret()) ? "" : text(account.getWechatSecret());
        PlatformAccountPublishCredentialDTO persisted = account == null
                ? wechatPublishCredential(userId, (Long) null)
                : wechatPublishCredential(userId, account.getId());
        if (persisted == null) {
            return inlineSecret.isBlank() ? null : PlatformAccountPublishCredentialDTO.builder()
                    .platformAccountId(account == null ? null : account.getId())
                    .platformKey(account == null ? PLATFORM_WECHAT_MP : blankDefault(account.getPlatformKey(), PLATFORM_WECHAT_MP))
                    .accountName(account == null ? "" : valueOrEmpty(account.getName()))
                    .wechatAppId(account == null ? "" : valueOrEmpty(account.getWechatAppId()))
                    .wechatSecret(inlineSecret)
                    .wechatAuthor(account == null ? "" : valueOrEmpty(account.getWechatAuthor()))
                    .build();
        }
        if (persisted.getWechatSecret() != null && !persisted.getWechatSecret().isBlank()) {
            return persisted;
        }
        if (inlineSecret.isBlank()) {
            return persisted;
        }
        return PlatformAccountPublishCredentialDTO.builder()
                .platformAccountId(persisted.getPlatformAccountId())
                .platformKey(persisted.getPlatformKey())
                .accountName(persisted.getAccountName())
                .wechatAppId(blankDefault(persisted.getWechatAppId(), account == null ? "" : account.getWechatAppId()))
                .wechatSecret(inlineSecret)
                .wechatAuthor(blankDefault(persisted.getWechatAuthor(), account == null ? "" : account.getWechatAuthor()))
                .build();
    }

    /**
     * 按微信 AppID 查询微信草稿发布所需的后端内部凭据快照。
     *
     * @param userId      当前操作者用户 ID
     * @param wechatAppId 微信 AppID
     * @return 微信发布凭据；账号不存在或未配置凭据时返回 null 或空 Secret
     */
    public PlatformAccountPublishCredentialDTO wechatPublishCredentialByWechatAppId(Long userId, String wechatAppId) {
        Long workspaceId = workspaceIdForUser(userId);
        String appId = text(wechatAppId);
        if (appId.isBlank()) {
            return wechatPublishCredential(userId, (Long) null);
        }
        TbPlatformAccount account = platformAccountMapper.selectOne(new LambdaQueryWrapper<TbPlatformAccount>()
                .eq(TbPlatformAccount::getWorkspaceId, workspaceId)
                .eq(TbPlatformAccount::getPlatformKey, PLATFORM_WECHAT_MP)
                .eq(TbPlatformAccount::getExternalAccountId, appId)
                .eq(TbPlatformAccount::getStatus, STATUS_ACTIVE)
                .last("limit 1"));
        return toPublishCredential(account, "");
    }

    /**
     * 按微信 AppID 查询平台账号 Shell 快照。
     *
     * @param userId      当前操作者用户 ID
     * @param wechatAppId 微信 AppID
     * @return 平台账号 Shell；不存在时返回 null
     */
    public PlatformAccountShellDTO wechatShellByWechatAppId(Long userId, String wechatAppId) {
        Long workspaceId = workspaceIdForUser(userId);
        String appId = text(wechatAppId);
        if (appId.isBlank()) {
            return activeShell(userId);
        }
        TbPlatformAccount account = platformAccountMapper.selectOne(new LambdaQueryWrapper<TbPlatformAccount>()
                .eq(TbPlatformAccount::getWorkspaceId, workspaceId)
                .eq(TbPlatformAccount::getPlatformKey, PLATFORM_WECHAT_MP)
                .eq(TbPlatformAccount::getExternalAccountId, appId)
                .eq(TbPlatformAccount::getStatus, STATUS_ACTIVE)
                .last("limit 1"));
        return toShell(account);
    }

    /**
     * 查询平台账号详情。
     *
     * @param userId    当前操作者用户 ID
     * @param accountId 平台账号 ID，未传时读取当前激活账号
     * @param mode      表单模式
     * @return 平台账号详情响应
     */
    public PlatformAccountDetailVO detail(Long userId, Long accountId, String mode) {
        Long workspaceId = workspaceIdForUser(userId);
        boolean createMode = "new".equalsIgnoreCase(text(mode));
        TbPlatformAccount account = null;
        if (!createMode) {
            account = accountId == null ? activePlatformAccount(workspaceId) : requirePlatformAccount(workspaceId, accountId);
        }
        TbPublishPreference preference = account == null ? null : preferenceFor(workspaceId, account.getId());
        return PlatformAccountDetailVO.builder()
                .ok(true)
                .account(toPlatformAccount(account))
                .selectedAccountId(account == null ? null : account.getId())
                .accountFormMode(account == null ? "new" : "edit")
                .build();
    }

    /**
     * 保存平台账号、账号画像和发布偏好。
     *
     * @param userId 当前操作者用户 ID
     * @param form   平台账号保存请求
     * @return 保存后的平台账号响应
     */
    @Transactional(rollbackFor = Exception.class)
    public PlatformAccountSaveVO save(Long userId, PlatformAccountSaveForm form) {
        Long workspaceId = workspaceIdForUser(userId);
        PlatformAccountSaveForm safeForm = form == null ? new PlatformAccountSaveForm() : form;
        Long platformAccountId = normalizeId(safeForm.getAccountId());
        TbPlatformAccount account = platformAccountId == null ? new TbPlatformAccount() : requirePlatformAccount(workspaceId, platformAccountId);
        boolean creating = account.getId() == null;
        boolean shouldActivate = creating || Boolean.TRUE.equals(account.getActive()) || activePlatformAccount(workspaceId) == null;
        if (shouldActivate) {
            deactivateWorkspaceAccounts(workspaceId, userId);
        }

        applyPlatformAccountFields(account, workspaceId, userId, safeForm, shouldActivate);
        if (creating) {
            platformAccountMapper.insert(account);
        } else {
            platformAccountMapper.updateById(account);
        }
        if (hasNewSecret(safeForm.getWechatSecret())) {
            String credentialRef = credentialRef(workspaceId, account.getId());
            account.setCredentialRef(credentialRef);
            account.setAuthStatus(resolveAuthStatus(account.getExternalAccountId(), account.getCredentialRef()));
            account.setLastAuthTime(LocalDateTime.now());
            platformAccountMapper.updateById(account);
            upsertWorkspaceCredential(
                    workspaceId,
                    userId,
                    credentialRef,
                    blankDefault(account.getName(), "微信公众号发布凭据"),
                    safeForm.getWechatSecret()
            );
        }
        upsertProfile(workspaceId, userId, account.getId(), safeForm);
        upsertPublishPreference(workspaceId, userId, account.getId(), safeForm);
        return PlatformAccountSaveVO.builder()
                .ok(true)
                .accountId(account.getId())
                .platformAccountId(account.getId())
                .build();
    }

    /**
     * 软删除当前 Workspace 下的平台账号。
     *
     * @param userId    当前操作者用户 ID
     * @param accountId 平台账号 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long userId, Long accountId) {
        if (accountId == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        Long workspaceId = workspaceIdForUser(userId);
        TbPlatformAccount account = requirePlatformAccount(workspaceId, accountId);
        boolean deletedActiveAccount = Boolean.TRUE.equals(account.getActive());
        platformAccountMapper.update(null, new LambdaUpdateWrapper<TbPlatformAccount>()
                .eq(TbPlatformAccount::getWorkspaceId, workspaceId)
                .eq(TbPlatformAccount::getId, account.getId())
                .eq(TbPlatformAccount::getStatus, STATUS_ACTIVE)
                .set(TbPlatformAccount::getStatus, STATUS_DELETED)
                .set(TbPlatformAccount::getActive, false)
                .set(TbPlatformAccount::getUpdateUserId, userId)
                .set(TbPlatformAccount::getUpdateTime, LocalDateTime.now()));

        if (!deletedActiveAccount) {
            return;
        }
        TbPlatformAccount nextAccount = activePlatformAccount(workspaceId);
        if (nextAccount == null) {
            return;
        }
        platformAccountMapper.update(null, new LambdaUpdateWrapper<TbPlatformAccount>()
                .eq(TbPlatformAccount::getWorkspaceId, workspaceId)
                .eq(TbPlatformAccount::getId, nextAccount.getId())
                .eq(TbPlatformAccount::getStatus, STATUS_ACTIVE)
                .set(TbPlatformAccount::getActive, true)
                .set(TbPlatformAccount::getUpdateUserId, userId)
                .set(TbPlatformAccount::getUpdateTime, LocalDateTime.now()));
    }

    /**
     * 切换当前 Workspace 下的当前平台账号。
     *
     * @param form 切换请求
     * @return 切换后的平台账号快照
     */
    @Transactional(rollbackFor = Exception.class)
    public PlatformAccountSwitchVO switchActive(PlatformAccountSwitchForm form) {
        WorkspaceRequestContext context = workspaceContextService.resolveRequestContext("web");
        if (context == null || context.getOperatorUserId() == null || context.getWorkspaceId() == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        Long platformAccountId = form == null ? null : normalizeId(form.getPlatformAccountId());
        if (platformAccountId == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        TbPlatformAccount platformAccount = requirePlatformAccount(context.getWorkspaceId(), platformAccountId);
        deactivateWorkspaceAccounts(context.getWorkspaceId(), context.getOperatorUserId());
        platformAccountMapper.update(null, new LambdaUpdateWrapper<TbPlatformAccount>()
                .eq(TbPlatformAccount::getWorkspaceId, context.getWorkspaceId())
                .eq(TbPlatformAccount::getId, platformAccount.getId())
                .set(TbPlatformAccount::getActive, true)
                .set(TbPlatformAccount::getUpdateUserId, context.getOperatorUserId())
                .set(TbPlatformAccount::getUpdateTime, LocalDateTime.now()));
        return PlatformAccountSwitchVO.builder()
                .ok(true)
                .activePlatformAccountId(platformAccount.getId())
                .activePlatformKey(platformAccount.getPlatformKey())
                .build();
    }

    private Long workspaceIdForUser(Long userId) {
        if (userId == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return workspaceApplicationService.ensureDefaultWorkspaceId(userId, null);
    }

    private TbPlatformAccount activePlatformAccount(Long workspaceId) {
        return platformAccountMapper.selectOne(new LambdaQueryWrapper<TbPlatformAccount>()
                .eq(TbPlatformAccount::getWorkspaceId, workspaceId)
                .eq(TbPlatformAccount::getStatus, STATUS_ACTIVE)
                .orderByDesc(TbPlatformAccount::getActive)
                .orderByDesc(TbPlatformAccount::getUpdateTime)
                .last("limit 1"));
    }

    private List<TbPlatformAccount> listPlatformAccounts(Long workspaceId) {
        return platformAccountMapper.selectList(new LambdaQueryWrapper<TbPlatformAccount>()
                .eq(TbPlatformAccount::getWorkspaceId, workspaceId)
                .eq(TbPlatformAccount::getStatus, STATUS_ACTIVE)
                .orderByDesc(TbPlatformAccount::getActive)
                .orderByDesc(TbPlatformAccount::getUpdateTime)
                .orderByAsc(TbPlatformAccount::getId));
    }

    private TbPlatformAccount requirePlatformAccount(Long workspaceId, Long accountId) {
        TbPlatformAccount account = platformAccountMapper.selectOne(new LambdaQueryWrapper<TbPlatformAccount>()
                .eq(TbPlatformAccount::getWorkspaceId, workspaceId)
                .eq(TbPlatformAccount::getId, accountId)
                .eq(TbPlatformAccount::getStatus, STATUS_ACTIVE)
                .last("limit 1"));
        if (account == null) {
            throw new BusinessException(Code.ACCOUNT_NOT_FOUND);
        }
        return account;
    }

    private void deactivateWorkspaceAccounts(Long workspaceId, Long userId) {
        platformAccountMapper.update(null, new LambdaUpdateWrapper<TbPlatformAccount>()
                .eq(TbPlatformAccount::getWorkspaceId, workspaceId)
                .set(TbPlatformAccount::getActive, false)
                .set(TbPlatformAccount::getUpdateUserId, userId)
                .set(TbPlatformAccount::getUpdateTime, LocalDateTime.now()));
    }

    private void applyPlatformAccountFields(TbPlatformAccount account, Long workspaceId, Long userId, PlatformAccountSaveForm form, boolean active) {
        if (account.getId() == null) {
            account.setWorkspaceId(workspaceId);
            account.setPlatformKey(PLATFORM_WECHAT_MP);
            account.setStatus(STATUS_ACTIVE);
            account.setMetaJson("{}");
            account.setCreateUserId(userId);
        }
        account.setName(blankDefault(form.getName(), "未命名平台账号"));
        account.setDisplayName(blankDefault(form.getName(), "未命名平台账号"));
        account.setExternalAccountId(blankToNull(form.getWechatAppid()));
        account.setAuthorName(text(form.getWechatAuthor()));
        if (hasNewSecret(form.getWechatSecret())) {
            account.setCredentialRef(credentialRef(workspaceId, account.getId()));
            account.setLastAuthTime(LocalDateTime.now());
        }
        account.setAuthStatus(resolveAuthStatus(account.getExternalAccountId(), account.getCredentialRef()));
        account.setActive(active);
        account.setUpdateUserId(userId);
    }

    private void upsertProfile(Long workspaceId, Long userId, Long platformAccountId, PlatformAccountSaveForm form) {
        TbAccountProfile profile = profileFor(workspaceId, platformAccountId);
        boolean creating = profile == null;
        if (creating) {
            profile = new TbAccountProfile();
            profile.setWorkspaceId(workspaceId);
            profile.setPlatformAccountId(platformAccountId);
            profile.setMetaJson("{}");
            profile.setCreateUserId(userId);
        }
        profile.setIpPositioning(text(form.getNotes()));
        profile.setDomain(firstTopic(form.getTopics()));
        profile.setTopicsJson(toJsonString(splitTopics(form.getTopics())));
        profile.setAudience(text(form.getAudience()));
        profile.setWritingPersona(blankDefault(form.getWritingPersona(), "industry-observer"));
        profile.setStyleProfile(text(form.getStyleProfile()));
        profile.setVisualStyle(blankDefault(form.getDefaultTheme(), "professional-clean"));
        ObjectNode constraint = objectNode();
        constraint.put("tone", text(form.getTone()));
        constraint.put("notes", text(form.getNotes()));
        profile.setConstraintJson(toJsonString(constraint));
        profile.setMetaJson(profileMetaJson(profile.getMetaJson(), form));
        profile.setUpdateUserId(userId);
        if (creating) {
            profileMapper.insert(profile);
        } else {
            profileMapper.updateById(profile);
        }
    }

    private void upsertPublishPreference(Long workspaceId, Long userId, Long platformAccountId, PlatformAccountSaveForm form) {
        TbPublishPreference preference = preferenceFor(workspaceId, platformAccountId);
        boolean creating = preference == null;
        if (creating) {
            preference = new TbPublishPreference();
            preference.setWorkspaceId(workspaceId);
            preference.setPlatformAccountId(platformAccountId);
            preference.setMetaJson("{}");
            preference.setTimeWindowJson("{}");
            preference.setCreateUserId(userId);
        }
        preference.setPublishMode(PUBLISH_MODE_WECHAT_DRAFT);
        preference.setFrequencyRule("manual");
        preference.setAutoPublishEnabled(false);
        preference.setRequireConfirmation(true);
        preference.setRiskRuleJson("{\"draftSubmitRequiresJob\":true,\"highCostRequiresCommand\":true}");
        preference.setTimeWindowJson(blankDefault(preference.getTimeWindowJson(), "{}"));
        preference.setMetaJson(preferenceMetaJson(preference.getMetaJson(), form));
        preference.setUpdateUserId(userId);
        if (creating) {
            publishPreferenceMapper.insert(preference);
        } else {
            publishPreferenceMapper.updateById(preference);
        }
    }

    private PlatformAccountVO toPlatformAccount(TbPlatformAccount account) {
        return toPlatformAccount(toShell(account));
    }

    private PlatformAccountVO toPlatformAccount(PlatformAccountShellDTO account) {
        if (account == null) {
            return null;
        }
        return PlatformAccountVO.builder()
                .id(account.getId())
                .platformKey(account.getPlatformKey())
                .platformLabel(account.getPlatformLabel())
                .name(account.getName())
                .active(account.getActive())
                .topics(account.getTopics())
                .styleProfile(account.getStyleProfile())
                .writingPersona(account.getWritingPersona())
                .writingPersonaLabel(account.getWritingPersonaLabel())
                .defaultTheme(account.getDefaultTheme())
                .defaultThemeLabel(account.getDefaultThemeLabel())
                .audience(account.getAudience())
                .tone(account.getTone())
                .notes(account.getNotes())
                .stickerDefaultImageCount(account.getStickerDefaultImageCount())
                .stickerDefaultRatio(account.getStickerDefaultRatio())
                .stickerDefaultCaptionWords(account.getStickerDefaultCaptionWords())
                .stickerNotes(account.getStickerNotes())
                .wechatAuthor(account.getWechatAuthor())
                .wechatAppId(account.getWechatAppId())
                .wechatSecret(account.getWechatSecret())
                .build();
    }

    private PlatformAccountShellDTO toShell(TbPlatformAccount account) {
        if (account == null) {
            return null;
        }
        TbAccountProfile profile = profileFor(account.getWorkspaceId(), account.getId());
        TbPublishPreference preference = preferenceFor(account.getWorkspaceId(), account.getId());
        JsonNode profileMeta = objectJson(profile == null ? null : profile.getMetaJson());
        JsonNode constraint = objectJson(profile == null ? null : profile.getConstraintJson());
        JsonNode preferenceMeta = objectJson(preference == null ? null : preference.getMetaJson());
        return PlatformAccountShellDTO.builder()
                .id(account.getId())
                .workspaceId(account.getWorkspaceId())
                .platformKey(blankDefault(account.getPlatformKey(), PLATFORM_WECHAT_MP))
                .platformLabel(platformLabel(account.getPlatformKey()))
                .name(account.getName())
                .externalAccountId(valueOrEmpty(account.getExternalAccountId()))
                .authStatus(blankDefault(account.getAuthStatus(), AUTH_STATUS_UNCONFIGURED))
                .active(Boolean.TRUE.equals(account.getActive()))
                .topics(topicList(profile == null ? null : profile.getTopicsJson()))
                .styleProfile(profile == null ? "" : valueOrEmpty(profile.getStyleProfile()))
                .writingPersona(profile == null ? "industry-observer" : blankDefault(profile.getWritingPersona(), "industry-observer"))
                .writingPersonaLabel(templateOptionService.localizePersonaName(profile == null ? null : profile.getWritingPersona()))
                .defaultTheme(blankDefault(text(preferenceMeta, "defaultTheme"), "professional-clean"))
                .defaultThemeLabel(templateOptionService.localizeThemeName(text(preferenceMeta, "defaultTheme")))
                .audience(profile == null ? "" : valueOrEmpty(profile.getAudience()))
                .tone(text(constraint, "tone"))
                .notes(blankDefault(text(constraint, "notes"), text(profileMeta, "notes")))
                .stickerDefaultImageCount(intValue(text(preferenceMeta, "stickerDefaultImageCount"), 3))
                .stickerDefaultRatio(blankDefault(text(preferenceMeta, "stickerDefaultRatio"), FIXED_STICKER_RATIO))
                .stickerDefaultCaptionWords(intValue(text(preferenceMeta, "stickerDefaultCaptionWords"), 120))
                .stickerNotes(text(preferenceMeta, "stickerNotes"))
                .wechatAuthor(valueOrEmpty(account.getAuthorName()))
                .wechatAppId(valueOrEmpty(account.getExternalAccountId()))
                .wechatSecret(text(account.getCredentialRef()).isBlank() ? "" : CONFIGURED_SECRET_MASK)
                .build();
    }

    private PlatformAccountPublishCredentialDTO toPublishCredential(TbPlatformAccount account, String fallbackSecret) {
        if (account == null) {
            return null;
        }
        return PlatformAccountPublishCredentialDTO.builder()
                .platformAccountId(account.getId())
                .platformKey(blankDefault(account.getPlatformKey(), PLATFORM_WECHAT_MP))
                .accountName(valueOrEmpty(account.getName()))
                .wechatAppId(valueOrEmpty(account.getExternalAccountId()))
                .wechatSecret(blankDefault(resolveCredentialSecret(account.getCredentialRef()), fallbackSecret))
                .wechatAuthor(valueOrEmpty(account.getAuthorName()))
                .build();
    }

    private TbAccountProfile profileFor(Long workspaceId, Long platformAccountId) {
        if (workspaceId == null || platformAccountId == null) {
            return null;
        }
        return profileMapper.selectOne(new LambdaQueryWrapper<TbAccountProfile>()
                .eq(TbAccountProfile::getWorkspaceId, workspaceId)
                .eq(TbAccountProfile::getPlatformAccountId, platformAccountId)
                .last("limit 1"));
    }

    private TbPublishPreference preferenceFor(Long workspaceId, Long platformAccountId) {
        if (workspaceId == null || platformAccountId == null) {
            return null;
        }
        return publishPreferenceMapper.selectOne(new LambdaQueryWrapper<TbPublishPreference>()
                .eq(TbPublishPreference::getWorkspaceId, workspaceId)
                .eq(TbPublishPreference::getPlatformAccountId, platformAccountId)
                .last("limit 1"));
    }

    private String profileMetaJson(String existingJson, PlatformAccountSaveForm form) {
        ObjectNode root = mutableObject(existingJson);
        root.put("notes", text(form.getNotes()));
        root.put("defaultTheme", blankDefault(form.getDefaultTheme(), "professional-clean"));
        root.put("source", "settings");
        return toJsonString(root);
    }

    private String preferenceMetaJson(String existingJson, PlatformAccountSaveForm form) {
        ObjectNode root = mutableObject(existingJson);
        root.put("defaultTheme", blankDefault(form.getDefaultTheme(), "professional-clean"));
        root.put("stickerDefaultImageCount", clamp(form.getStickerDefaultImageCount(), 3, 1, 9));
        root.put("stickerDefaultRatio", normalizeStickerRatio(form.getStickerDefaultRatio()));
        root.put("stickerDefaultCaptionWords", clamp(form.getStickerDefaultCaptionWords(), 120, 30, 1000));
        root.put("stickerNotes", text(form.getStickerNotes()));
        return toJsonString(root);
    }

    private String resolveAuthStatus(String externalAccountId, String credentialRef) {
        if (text(externalAccountId).isBlank()) {
            return AUTH_STATUS_UNCONFIGURED;
        }
        return text(credentialRef).isBlank() ? AUTH_STATUS_MISSING_SECRET : AUTH_STATUS_CONFIGURED;
    }

    private boolean hasNewSecret(String value) {
        String text = text(value);
        return !text.isBlank()
                && !CONFIGURED_SECRET_MASK.equals(text)
                && !SecretMaskUtils.matchesMaskedSecret(text, credentialRef(0L, 0L));
    }

    private boolean isMaskedSecret(String value) {
        String text = text(value);
        return text.isBlank()
                || CONFIGURED_SECRET_MASK.equals(text)
                || SecretMaskUtils.matchesMaskedSecret(text, credentialRef(0L, 0L));
    }

    private String resolveCredentialSecret(String credentialRef) {
        String ref = text(credentialRef);
        if (ref.startsWith("env:")) {
            return text(System.getenv(ref.substring("env:".length())));
        }
        TbWorkspaceCredential credential = ref.isBlank() ? null : workspaceCredentialMapper.selectOne(new LambdaQueryWrapper<TbWorkspaceCredential>()
                .eq(TbWorkspaceCredential::getCredentialRef, ref)
                .eq(TbWorkspaceCredential::getStatus, STATUS_ACTIVE)
                .last("limit 1"));
        return credential == null ? "" : text(credential.getSecretValue());
    }

    private void upsertWorkspaceCredential(Long workspaceId, Long userId, String credentialRef, String credentialName, String secretValue) {
        if (workspaceId == null || text(credentialRef).isBlank() || text(secretValue).isBlank()) {
            return;
        }
        TbWorkspaceCredential credential = workspaceCredentialMapper.selectOne(new LambdaQueryWrapper<TbWorkspaceCredential>()
                .eq(TbWorkspaceCredential::getWorkspaceId, workspaceId)
                .eq(TbWorkspaceCredential::getCredentialRef, credentialRef)
                .last("limit 1"));
        boolean creating = credential == null;
        if (creating) {
            credential = new TbWorkspaceCredential();
            credential.setWorkspaceId(workspaceId);
            credential.setCredentialRef(credentialRef);
            credential.setCredentialType(CREDENTIAL_TYPE_WECHAT_MP_SECRET);
            credential.setMetaJson("{}");
            credential.setCreateUserId(userId);
        }
        credential.setCredentialName(blankDefault(credentialName, "微信公众号发布凭据"));
        credential.setSecretValue(text(secretValue));
        credential.setStatus(STATUS_ACTIVE);
        credential.setUpdateUserId(userId);
        if (creating) {
            workspaceCredentialMapper.insert(credential);
        } else {
            workspaceCredentialMapper.updateById(credential);
        }
    }

    private String credentialRef(Long workspaceId, Long platformAccountId) {
        if (workspaceId == null || platformAccountId == null) {
            return "";
        }
        return "credential:workspace:" + workspaceId + ":platform-account:" + platformAccountId + ":wechat_mp";
    }

    private Long normalizeId(Long value) {
        return value == null || value <= 0 ? null : value;
    }

    private String platformLabel(String platformKey) {
        if (PLATFORM_WECHAT_MP.equals(platformKey)) {
            return "微信公众号";
        }
        return blankDefault(platformKey, "平台账号");
    }

    private String firstTopic(String topics) {
        ArrayNode values = splitTopics(topics);
        return values.isEmpty() ? "" : values.get(0).asText("");
    }

    private ArrayNode splitTopics(String value) {
        ArrayNode result = JsonNodeFactory.instance.arrayNode();
        for (String line : text(value).split("\\R")) {
            String text = text(line);
            if (!text.isBlank()) {
                result.add(text);
            }
        }
        return result;
    }

    private List<String> topicList(String topicsJson) {
        JsonNode topics = arrayJson(topicsJson);
        List<String> result = new ArrayList<>();
        for (JsonNode topic : topics) {
            String text = topic == null ? "" : text(topic.asText());
            if (!text.isBlank()) {
                result.add(text);
            }
        }
        return result;
    }

    private String normalizeStickerRatio(String value) {
        String raw = text(value).toLowerCase().replace("×", "x");
        if (raw.isBlank() || "1242:1660".equals(raw)) {
            return FIXED_STICKER_RATIO;
        }
        String separator = raw.contains(":") ? ":" : raw.contains("x") ? "x" : "";
        if (separator.isBlank()) {
            return FIXED_STICKER_RATIO;
        }
        String[] parts = raw.split(Pattern.quote(separator), 2);
        if (parts.length != 2) {
            return FIXED_STICKER_RATIO;
        }
        int width = clamp(intValue(parts[0], 1280), 1280, 512, 4096);
        int height = clamp(intValue(parts[1], 1707), 1707, 512, 4096);
        return width + ":" + height;
    }

    private int clamp(Integer value, int defaultValue, int minimum, int maximum) {
        int parsed = value == null ? defaultValue : value;
        return Math.max(minimum, Math.min(parsed, maximum));
    }

    private int intValue(String value, int defaultValue) {
        try {
            return Integer.parseInt(text(value));
        } catch (Exception ignored) {
            return defaultValue;
        }
    }

    private Long longValue(JsonNode root, String key) {
        JsonNode value = root == null ? null : root.get(key);
        if (value == null || value.isNull()) {
            return null;
        }
        if (value.isNumber()) {
            return value.longValue();
        }
        try {
            return Long.parseLong(text(value.asText()));
        } catch (Exception ignored) {
            return null;
        }
    }

    private JsonNode arrayJson(String value) {
        try {
            JsonNode node = OBJECT_MAPPER.readTree(blankDefault(value, "[]"));
            return node != null && node.isArray() ? node : JsonNodeFactory.instance.arrayNode();
        } catch (Exception ignored) {
            return JsonNodeFactory.instance.arrayNode();
        }
    }

    private JsonNode objectJson(String value) {
        try {
            JsonNode node = OBJECT_MAPPER.readTree(blankDefault(value, "{}"));
            return node != null && node.isObject() ? node : JsonNodeFactory.instance.objectNode();
        } catch (Exception ignored) {
            return JsonNodeFactory.instance.objectNode();
        }
    }

    private ObjectNode mutableObject(String value) {
        return (ObjectNode) objectJson(value);
    }

    private ObjectNode objectNode() {
        return JsonNodeFactory.instance.objectNode();
    }

    private String toJsonString(JsonNode value) {
        return value == null ? "{}" : value.toString();
    }

    private String blankToNull(String value) {
        String text = text(value);
        return text.isBlank() ? null : text;
    }

    private String text(JsonNode root, String key) {
        JsonNode value = root == null ? null : root.get(key);
        if (value == null || value.isNull()) {
            return "";
        }
        if (value.isTextual()) {
            return text(value.asText());
        }
        return text(value.toString());
    }

    private static String text(CharSequence value) {
        return TextValues.trimToEmpty(value);
    }

    private static String blankDefault(CharSequence value, String defaultValue) {
        return TextValues.blankDefault(value, defaultValue);
    }

    private static String valueOrEmpty(CharSequence value) {
        return TextValues.nullToEmpty(value);
    }
}
