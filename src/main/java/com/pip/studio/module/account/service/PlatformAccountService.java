package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.enums.SocialPlatformStatusEnum;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.common.util.TextValues;
import com.pip.studio.module.account.entity.TbAccountProfile;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.entity.TbPublishPreference;
import com.pip.studio.module.account.entity.TbSocialPlatform;
import com.pip.studio.module.account.mapper.TbAccountProfileMapper;
import com.pip.studio.module.account.mapper.TbPlatformAccountMapper;
import com.pip.studio.module.account.mapper.TbPublishPreferenceMapper;
import com.pip.studio.module.account.mapper.TbSocialPlatformMapper;
import com.pip.studio.module.account.model.dto.PlatformAccountPublishCredentialDTO;
import com.pip.studio.module.account.model.dto.PlatformAccountCredentialReadinessDTO;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.model.dto.PlatformAccountSearchDTO;
import com.pip.studio.module.account.model.dto.PlatformAccountSummaryDTO;
import com.pip.studio.module.account.model.dto.WorkspacePlatformSummaryDTO;
import com.pip.studio.module.account.model.form.PlatformAccountSaveForm;
import com.pip.studio.module.account.model.form.PlatformAccountSwitchForm;
import com.pip.studio.module.account.model.vo.PlatformAccountDetailVO;
import com.pip.studio.module.account.model.vo.PlatformAccountListVO;
import com.pip.studio.module.account.model.vo.PlatformAccountSaveVO;
import com.pip.studio.module.account.model.vo.PlatformAccountSwitchVO;
import com.pip.studio.module.account.model.vo.PlatformAccountVO;
import com.pip.studio.module.material.service.TemplateOptionService;
import com.pip.studio.module.material.model.dto.TemplateOptionDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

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
    /** 当前微信连接策略的凭据用途，存储层不按平台硬编码分支。 */
    private static final String WECHAT_SECRET_TYPE = "wechat_mp_secret";

    /** 账号和平台分页默认容量，单位：条。 */
    private static final int DEFAULT_PAGE_SIZE = 20;
    /** 分页和配置批量读取上限，单位：账号数。 */
    private static final int MAX_PAGE_SIZE = 100;
    /** 名称、受众等关键字最大长度，单位：UTF-16 字符。 */
    private static final int MAX_QUERY_LENGTH = 100;
    /** 平台稳定键最大长度，与目录字段一致。 */
    private static final int MAX_PLATFORM_KEY_LENGTH = 64;
    /** 画像领域精确筛选长度，与画像字段一致。 */
    private static final int MAX_DOMAIN_LENGTH = 128;
    /** 已存储连接状态筛选的最大长度。 */
    private static final int MAX_AUTH_STATUS_LENGTH = 32;
    /** 单项画像摘要最大 Unicode 字符数，避免完整画像进入选择器。 */
    private static final int SUMMARY_CHARACTER_LIMIT = 160;
    /** 单账号预览最多六个主题方向。 */
    private static final int TOPIC_PREVIEW_LIMIT = 6;
    /** 外部身份仅展示末尾六个字符供同名账号区分。 */
    private static final int IDENTITY_HINT_LENGTH = 6;
    /** 画像摘要统计方向、受众、写作风格三个维度，不表示生成必填项。 */
    private static final int PROFILE_DIMENSION_COUNT = 3;

    /** 旧账号配置 JSON 序列化基线。 */
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final WorkspaceService workspaceApplicationService;
    private final WorkspaceContextService workspaceContextService;
    private final TbPlatformAccountMapper platformAccountMapper;
    private final TbSocialPlatformMapper socialPlatformMapper;
    private final TbAccountProfileMapper profileMapper;
    private final TbPublishPreferenceMapper publishPreferenceMapper;
    private final WorkspaceCredentialService credentialService;
    private final TemplateOptionService templateOptionService;
    private final PlatformAccountIdentityService identityService;
    private final AccountProfileService accountProfileService;
    private final SocialPlatformCatalogService catalogService;

    /**
     * 旧微信草稿协议在外部提交前复核场景熔断；新规则尚未激活不影响历史草稿入口。
     *
     * @param sceneKey 已实现的微信草稿场景键
     */
    public void requireLegacyWechatSubmissionAllowed(String sceneKey) {
        catalogService.requireLegacySubmissionAllowed(sceneKey);
    }

    /**
     * 查询当前 Workspace 下平台账号列表。
     *
     * @param userId 当前操作者用户 ID
     * @return 平台账号列表响应
     */
    public PlatformAccountListVO listAccounts(Long userId) {
        return listAccountsForContext(defaultContext(userId));
    }

    /**
     * 查询显式空间内的账号列表，只读且不改变激活账号。
     *
     * @param context 已解析的空间与真实操作者
     * @return 当前空间账号列表；无读取权限时拒绝
     */
    public PlatformAccountListVO listAccountsForContext(WorkspaceRequestContext context) {
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_READ);
        Long workspaceId = context.getWorkspaceId();
        List<TbPlatformAccount> rows = listPlatformAccounts(workspaceId);
        List<PlatformAccountVO> accounts = toShells(workspaceId, rows).stream()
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
     * 物理分页查询显式空间账号及有界画像摘要；不改变激活账号，不查询凭据。
     *
     * @param context 服务端解析的空间和操作者，查询前重新检查成员权限
     * @param platformKey 可选发布平台键
     * @param query 可选账号名、显示名或用户记录的外部身份关键字，按字面搜索
     * @param domain 可选领域精确条件
     * @param audience 可选受众字面关键字
     * @param authStatus 可选已存储连接状态，不代表实时授权资格
     * @param page 从 1 开始，省略为第一页
     * @param size 每页 1 至 100 条，省略为 20
     * @return 账号摘要及数据库统计总量，不返回完整画像或秘密
     */
    public PageResponseVO<PlatformAccountSummaryDTO> pageForContext(
            WorkspaceRequestContext context, String platformKey, String query, String domain,
            String audience, String authStatus, Integer page, Integer size) {
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_READ);
        Page<TbPlatformAccount> pagination = accountPage(page, size);
        PlatformAccountSearchDTO filter = new PlatformAccountSearchDTO(
                searchText(platformKey, MAX_PLATFORM_KEY_LENGTH), searchPattern(query),
                searchText(domain, MAX_DOMAIN_LENGTH), searchPattern(audience),
                searchText(authStatus, MAX_AUTH_STATUS_LENGTH));
        var result = platformAccountMapper.selectAccountPage(
                pagination, context.getWorkspaceId(), filter, STATUS_ACTIVE);
        List<TbPlatformAccount> accounts = result.getRecords();
        if (accounts.isEmpty()) {
            return new PageResponseVO<>(List.of(), result.getTotal());
        }
        AccountConfigurationBatch configurations = loadConfigurations(context.getWorkspaceId(),
                accounts.stream().map(TbPlatformAccount::getId).toList());
        List<String> platformKeys = accounts.stream().map(TbPlatformAccount::getPlatformKey)
                .filter(key -> !text(key).isEmpty()).distinct().toList();
        Map<String, TbSocialPlatform> platforms = platformKeys.isEmpty() ? Map.of()
                : socialPlatformMapper.selectList(new LambdaQueryWrapper<TbSocialPlatform>()
                        .in(TbSocialPlatform::getPlatformKey, platformKeys))
                .stream().collect(Collectors.toMap(TbSocialPlatform::getPlatformKey, Function.identity()));
        return new PageResponseVO<>(accounts.stream()
                .map(account -> toSummary(account, configurations.profiles().get(account.getId()),
                        configurations.preferences().get(account.getId()), platforms.get(text(account.getPlatformKey()))))
                .toList(), result.getTotal());
    }

    /**
     * 按冻结成品的少量主题词和真实场景有界召回账号，批量读取画像摘要；排序不代表发布资格。
     *
     * @param context 明确空间和操作者
     * @param contentType 成品形式
     * @param terms 已归一化主题词，最多六项
     * @return 最多一百个无凭据摘要，供发布 Owner 实时检查
     */
    public List<PlatformAccountSummaryDTO> recommendationCandidates(
            WorkspaceRequestContext context, String contentType, List<String> terms) {
        return recommendationCandidates(context, contentType, terms, List.of(), List.of());
    }

    /**
     * 按实际主题和原冻结的受众/风格有界召回；附加条件只参与排序，不影响账号可见范围。
     *
     * @param context 明确空间及操作者
     * @param contentType 成品形式
     * @param terms 最多六项实际主题词
     * @param audienceTerms 最多四项原目标受众词
     * @param styleTerms 最多两项原写作风格词
     * @return 最多一百个摘要，发布资格由 publish 复核
     */
    public List<PlatformAccountSummaryDTO> recommendationCandidates(
            WorkspaceRequestContext context, String contentType, List<String> terms,
            List<String> audienceTerms, List<String> styleTerms) {
        return recommendationCandidateBatch(context, contentType, terms, audienceTerms, styleTerms).records();
    }

    /**
     * 按原排序有界多读一条判定召回截断；仅前一百个账号参与画像批量读取，无写入或外部调用。
     * 发布层须再核查实际场景，不能把召回结果当发布资格。
     */
    public com.pip.studio.module.account.model.dto.AccountRecommendationCandidatesDTO recommendationCandidateBatch(
            WorkspaceRequestContext context, String contentType, List<String> terms,
            List<String> audienceTerms, List<String> styleTerms) {
        return recommendationCandidateBatch(context, contentType, terms, audienceTerms, styleTerms, "");
    }

    /** 成品推荐额外用有界正文匹配完整主题；只影响相关性排序，不改变空间或发布资格。 */
    public com.pip.studio.module.account.model.dto.AccountRecommendationCandidatesDTO recommendationCandidateBatch(
            WorkspaceRequestContext context, String contentType, List<String> terms,
            List<String> audienceTerms, List<String> styleTerms, String contentText) {
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_READ);
        if (contentType != null && !List.of("article", "image").contains(contentType)
                || !validRecommendationTerms(terms, 6)
                || !validRecommendationTerms(audienceTerms, 4)
                || !validRecommendationTerms(styleTerms, 2)
                || contentText == null || contentText.length() > 6000) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        List<String> patterns = terms.stream().map(this::searchPattern).toList();
        List<String> audiencePatterns = audienceTerms.stream().map(this::searchPattern).toList();
        List<String> stylePatterns = styleTerms.stream().map(this::searchPattern).toList();
        List<TbPlatformAccount> recalled = platformAccountMapper.selectRecommendationCandidates(
                context.getWorkspaceId(), contentType, patterns, audiencePatterns, stylePatterns, contentText, MAX_PAGE_SIZE + 1);
        boolean truncated = recalled.size() > MAX_PAGE_SIZE;
        List<TbPlatformAccount> accounts = truncated ? recalled.subList(0, MAX_PAGE_SIZE) : recalled;
        if (accounts.isEmpty()) {
            return new com.pip.studio.module.account.model.dto.AccountRecommendationCandidatesDTO(List.of(), false);
        }
        AccountConfigurationBatch configurations = loadConfigurations(context.getWorkspaceId(),
                accounts.stream().map(TbPlatformAccount::getId).toList());
        List<String> keys = accounts.stream().map(TbPlatformAccount::getPlatformKey).distinct().toList();
        Map<String, TbSocialPlatform> platforms = socialPlatformMapper.selectList(
                new LambdaQueryWrapper<TbSocialPlatform>().in(TbSocialPlatform::getPlatformKey, keys))
                .stream().collect(Collectors.toMap(TbSocialPlatform::getPlatformKey, Function.identity()));
        return new com.pip.studio.module.account.model.dto.AccountRecommendationCandidatesDTO(
                accounts.stream().map(account -> toSummary(account, configurations.profiles().get(account.getId()),
                configurations.preferences().get(account.getId()), platforms.get(account.getPlatformKey()))).toList(), truncated);
    }

    private boolean validRecommendationTerms(List<String> terms, int maximum) {
        return terms != null && terms.size() <= maximum && terms.stream()
                .noneMatch(term -> term == null || term.isBlank() || term.length() > 32);
    }

    /**
     * 从后台统一目录分页读取平台，账号数量只统计当前空间；历史目录缺失时保留查询出口。
     *
     * @param context 空间和操作者，每次重新校验账号读取权限
     * @param platformKey 可选精确平台键，不从模糊搜索首条推断身份
     * @param query 平台名称或稳定键的字面关键字
     * @param onlyMine true 只显示已记录有效账号的平台；false 同时包含无账号目录
     * @param status 可选目录状态，省略时保留已停用和目录缺失的已有平台
     * @param page 从 1 开始，省略为第一页
     * @param size 每页 1 至 100 条，省略为 20
     * @return 平台聚合分页；目录开关不替代有效能力计算
     */
    public PageResponseVO<WorkspacePlatformSummaryDTO> platformPageForContext(
            WorkspaceRequestContext context, String platformKey, String query, boolean onlyMine, SocialPlatformStatusEnum status,
            Integer page, Integer size) {
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_READ);
        Page<WorkspacePlatformSummaryDTO> pagination = accountPage(page, size);
        var result = platformAccountMapper.selectWorkspacePlatformPage(
                pagination, context.getWorkspaceId(), searchText(platformKey, MAX_PLATFORM_KEY_LENGTH), searchPattern(query), onlyMine,
                status == null ? "" : status.getValue(), STATUS_ACTIVE);
        return new PageResponseVO<>(result.getRecords(), result.getTotal());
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
     * @return 平台账号快照；没有显式账号引用时返回 null，不读取全局激活偏好
     */
    public PlatformAccountShellDTO shellForContext(WorkspaceRequestContext context, Long platformAccountId) {
        if (context == null || context.getWorkspaceId() == null) {
            return null;
        }
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_READ);
        Long accountId = platformAccountId == null ? context.getActivePlatformAccountId() : platformAccountId;
        if (accountId == null) {
            return null;
        }
        TbPlatformAccount account = platformAccountMapper.selectOne(new LambdaQueryWrapper<TbPlatformAccount>()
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
        return toShells(workspaceId, listPlatformAccounts(workspaceId));
    }

    /** 读取当前空间的账号摘要供助手展示，异步执行以原操作者重新校验权限。 */
    public List<PlatformAccountShellDTO> assistantShells(WorkspaceRequestContext context) {
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_READ);
        return toShells(context.getWorkspaceId(), listPlatformAccounts(context.getWorkspaceId()));
    }

    /**
     * 查询微信草稿发布所需的后端内部凭据快照。
     *
     * @param userId            当前操作者用户 ID
     * @param platformAccountId 平台账号 ID，未传时读取当前激活账号
     * @return 微信发布凭据；账号不存在时返回 null
     */
    public PlatformAccountPublishCredentialDTO wechatPublishCredential(Long userId, Long platformAccountId) {
        WorkspaceRequestContext context = defaultContext(userId);
        requirePermission(context, WorkspacePermissionEnum.PUBLISH_WRITE);
        Long workspaceId = context.getWorkspaceId();
        TbPlatformAccount account = platformAccountId == null
                ? activePlatformAccount(workspaceId)
                : requirePlatformAccount(workspaceId, platformAccountId);
        return toPublishCredential(context, account);
    }

    /**
     * 旧微信确认页和助手读取账号凭据配置状态，不解密、不选取缺失的激活账号。
     *
     * @param userId 真实操作者
     * @param account 明确账号引用，空值表示未选账号
     * @return 不含秘密的预检查；不代表授权有效或实际可发送
     */
    public PlatformAccountCredentialReadinessDTO wechatCredentialReadiness(Long userId, PlatformAccountShellDTO account) {
        if (account == null) {
            return null;
        }
        WorkspaceRequestContext context = workspaceContextService.resolveExecution(
                account.getWorkspaceId(), userId, "web", null, WorkspacePermissionEnum.ACCOUNT_READ);
        return wechatCredentialReadinessForContext(context, account.getId());
    }

    /**
     * 读取显式空间与账号的微信凭据元信息，不读取秘密列。
     *
     * @param context 空间和操作者，按当前成员关系重新校验
     * @param accountId 明确账号 ID
     * @return 配置与读取密钥摘要，实际调用时仍需权限复核和解密校验
     */
    public PlatformAccountCredentialReadinessDTO wechatCredentialReadinessForContext(
            WorkspaceRequestContext context, Long accountId) {
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_READ);
        if (accountId == null) {
            return null;
        }
        TbPlatformAccount account = requirePlatformAccount(context.getWorkspaceId(), accountId);
        if (!PLATFORM_WECHAT_MP.equals(account.getPlatformKey())) {
            throw new BusinessException(Code.ACCOUNT_CONFIG_INVALID);
        }
        var state = credentialService.state(account);
        return new PlatformAccountCredentialReadinessDTO(account.getId(), text(account.getExternalAccountId()),
                state.canReadEncrypted(), state.storageStatus());
    }

    /**
     * 按持久化任务上下文读取微信发布凭据，重新校验发布权限和账号归属。
     *
     * @param context 真实工作空间和操作者，不依赖 HTTP 会话
     * @param platformAccountId 明确目标账号，不能使用激活账号或 Shell 内联秘密兜底
     * @return 仅供发布协议短暂使用的内部凭据，禁止返回前台或写日志
     */
    public PlatformAccountPublishCredentialDTO wechatPublishCredentialForContext(
            WorkspaceRequestContext context, Long platformAccountId) {
        requirePermission(context, WorkspacePermissionEnum.PUBLISH_WRITE);
        if (platformAccountId == null) {
            throw new BusinessException(Code.ACCOUNT_CONFIG_INVALID);
        }
        TbPlatformAccount account = requirePlatformAccount(context.getWorkspaceId(), platformAccountId);
        if (!PLATFORM_WECHAT_MP.equals(account.getPlatformKey())) {
            throw new BusinessException(Code.ACCOUNT_CONFIG_INVALID);
        }
        return toPublishCredential(context, account);
    }

    /**
     * 基于平台账号引用查询持久化微信草稿凭据，不接受 Shell 中的内联 Secret。
     *
     * @param userId  当前操作者用户 ID
     * @param account 平台账号 Shell 快照
     * @return 微信发布凭据；账号不存在时返回 null
     */
    public PlatformAccountPublishCredentialDTO wechatPublishCredential(Long userId, PlatformAccountShellDTO account) {
        return wechatPublishCredential(userId, account == null ? null : account.getId());
    }

    /**
     * 按微信 AppID 查询微信草稿发布所需的后端内部凭据快照。
     *
     * @param userId      当前操作者用户 ID
     * @param wechatAppId 微信 AppID
     * @return 微信发布凭据；账号不存在或未配置凭据时返回 null 或空 Secret
     */
    public PlatformAccountPublishCredentialDTO wechatPublishCredentialByWechatAppId(Long userId, String wechatAppId) {
        WorkspaceRequestContext context = defaultContext(userId);
        requirePermission(context, WorkspacePermissionEnum.PUBLISH_WRITE);
        Long workspaceId = context.getWorkspaceId();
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
        return toPublishCredential(context, account);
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
        return detailForContext(defaultContext(userId), accountId, mode);
    }

    /**
     * 读取显式空间中的账号详情，不接受其他空间同 ID 的账号。
     *
     * @param context 空间与操作者
     * @param accountId 账号 ID，旧入口未传时读取空间内激活账号
     * @param mode 表单模式，new 表示新增
     * @return 脱敏账号详情，无数据库写入
     */
    public PlatformAccountDetailVO detailForContext(WorkspaceRequestContext context, Long accountId, String mode) {
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_READ);
        Long workspaceId = context.getWorkspaceId();
        boolean createMode = "new".equalsIgnoreCase(text(mode));
        TbPlatformAccount account = null;
        if (!createMode) {
            account = accountId == null ? activePlatformAccount(workspaceId) : requirePlatformAccount(workspaceId, accountId);
        }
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
        return saveForContext(defaultContext(userId), form);
    }

    /**
     * 在显式空间内保存账号、画像与发布偏好，写入前重新核实管理权限。
     *
     * @param context 空间与真实操作者，不信任其中的历史角色
     * @param form 账号配置
     * @return 保存后的账号引用；所有配置写入同一事务
     */
    @Transactional(rollbackFor = Exception.class)
    public PlatformAccountSaveVO saveForContext(WorkspaceRequestContext context, PlatformAccountSaveForm form) {
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        Long workspaceId = context.getWorkspaceId();
        Long userId = context.getOperatorUserId();
        PlatformAccountSaveForm safeForm = form == null ? new PlatformAccountSaveForm() : form;
        if (!text(safeForm.getWechatSecret()).isEmpty()
                && !CONFIGURED_SECRET_MASK.equals(text(safeForm.getWechatSecret()))) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_CONFIRMATION_REQUIRED);
        }
        Long platformAccountId = normalizeId(safeForm.getAccountId());
        TbPlatformAccount account = platformAccountId == null ? new TbPlatformAccount() : requirePlatformAccount(workspaceId, platformAccountId);
        boolean creating = account.getId() == null;
        if (creating) {
            identityService.requireNewRecordAllowed(PLATFORM_WECHAT_MP);
        } else if (!PLATFORM_WECHAT_MP.equals(account.getPlatformKey())) {
            throw new BusinessException(Code.ACCOUNT_RECORD_INVALID, "微信配置入口不能修改其他平台账号");
        }
        boolean shouldActivate = creating || Boolean.TRUE.equals(account.getActive()) || activePlatformAccount(workspaceId) == null;
        if (shouldActivate) {
            deactivateWorkspaceAccounts(workspaceId, userId);
        }
        // 先处理旧空间激活偏好，再取单账号锁，避免持有不同账号锁后互相更新整个空间。
        if (!creating) {
            account = identityService.lockAccount(context, platformAccountId, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        }

        applyPlatformAccountFields(account, workspaceId, userId, safeForm, shouldActivate);
        int affected = creating ? platformAccountMapper.insert(account) : platformAccountMapper.updateById(account);
        if (affected != 1) {
            throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
        }
        var profile = accountProfileService.saveSettingsProfile(context, account.getId(), safeForm);
        upsertPublishPreference(workspaceId, userId, account.getId(), safeForm,
                profile.schemaVersion() == com.pip.studio.module.account.model.dto.AccountProfileSpecDTO.SCHEMA_VERSION);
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
        deleteForContext(defaultContext(userId), accountId);
    }

    /**
     * 软删除显式空间中的账号并维护旧激活偏好，不删除历史作品和发布事实。
     *
     * @param context 空间与真实操作者
     * @param accountId 目标账号 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteForContext(WorkspaceRequestContext context, Long accountId) {
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        if (accountId == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        Long workspaceId = context.getWorkspaceId();
        Long userId = context.getOperatorUserId();
        platformAccountMapper.lockWorkspaceAccountIds(workspaceId);
        requirePlatformAccount(workspaceId, accountId);
        if (platformAccountMapper.retireAccount(workspaceId, accountId, userId) != 1)
            throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
    }

    /** 只修改共享默认位；删除默认明确清除，旧查询入口仍可按既有回退读取账号。 */
    @Transactional(rollbackFor = Exception.class)
    public com.pip.studio.module.account.model.vo.WorkspaceDefaultAccountVO saveWorkspaceDefault(
            WorkspaceRequestContext context, com.pip.studio.module.account.model.form.WorkspaceDefaultAccountSaveForm form) {
        return saveWorkspaceDefault(context, form, true);
    }

    private com.pip.studio.module.account.model.vo.WorkspaceDefaultAccountVO saveWorkspaceDefault(
            WorkspaceRequestContext context, com.pip.studio.module.account.model.form.WorkspaceDefaultAccountSaveForm form,
            boolean checkExpected) {
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        if (form == null || !Objects.equals(context.getWorkspaceId(), form.workspaceId())
                || form.accountId() != null && form.accountId() <= 0) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        platformAccountMapper.lockWorkspaceAccountIds(context.getWorkspaceId());
        Long previous = platformAccountMapper.findWorkspaceDefault(context.getWorkspaceId());
        if (checkExpected && !Objects.equals(previous, form.expectedDefaultAccountId()))
            throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT, "空间默认账号已变化，请重新查看");
        var target = form.accountId() == null ? null : requirePlatformAccount(context.getWorkspaceId(), form.accountId());
        // 先清旧默认，再设置所选账号，以适配数据库的单默认唯一索引。
        platformAccountMapper.saveWorkspaceDefault(context.getWorkspaceId(), null, context.getOperatorUserId());
        if (target != null && platformAccountMapper.saveWorkspaceDefault(context.getWorkspaceId(), target.getId(),
                context.getOperatorUserId()) != 1) throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
        identityService.auditDefault(context, previous, target == null ? null : target.getId(), "account.default.save");
        return new com.pip.studio.module.account.model.vo.WorkspaceDefaultAccountVO(
                String.valueOf(context.getWorkspaceId()), target == null ? null : String.valueOf(target.getId()),
                target == null ? null : target.getPlatformKey());
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteRecord(WorkspaceRequestContext context,
            com.pip.studio.module.account.model.form.PlatformAccountRecordDeleteForm form) {
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        if (form == null || !Objects.equals(context.getWorkspaceId(), form.workspaceId()))
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        platformAccountMapper.lockWorkspaceAccountIds(context.getWorkspaceId());
        var account = identityService.lockAccount(context, form.accountId(), WorkspacePermissionEnum.ACCOUNT_MANAGE);
        if (!Objects.equals(account.getVersion(), form.expectedVersion())) throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
        var defaultId = platformAccountMapper.findWorkspaceDefault(context.getWorkspaceId());
        boolean wasDefault = Objects.equals(defaultId, account.getId());
        if (!wasDefault && form.replacementDefaultAccountId() != null
                || Objects.equals(form.accountId(), form.replacementDefaultAccountId())) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        var replacement = form.replacementDefaultAccountId() == null ? null
                : requirePlatformAccount(context.getWorkspaceId(), form.replacementDefaultAccountId());
        if (platformAccountMapper.retireAccount(context.getWorkspaceId(), account.getId(), context.getOperatorUserId()) != 1)
            throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
        if (replacement != null && platformAccountMapper.saveWorkspaceDefault(context.getWorkspaceId(),
                replacement.getId(), context.getOperatorUserId()) != 1) throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
        identityService.auditDefault(context, defaultId, wasDefault && replacement == null ? null
                : replacement == null ? defaultId : replacement.getId(), "account.record.delete");
    }

    /**
     * 切换当前 Workspace 下的当前平台账号。
     *
     * @param form 切换请求
     * @return 切换后的平台账号快照
     */
    @Transactional(rollbackFor = Exception.class)
    public PlatformAccountSwitchVO switchActive(PlatformAccountSwitchForm form) {
        WorkspaceRequestContext context = workspaceContextService.resolveCurrent(form == null ? null : form.getWorkspaceId(), "web");
        if (context == null || context.getOperatorUserId() == null || context.getWorkspaceId() == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        // 旧激活偏好是空间级写入，不允许只读成员改变其他成员的默认目标。
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        Long platformAccountId = form == null ? null : normalizeId(form.getPlatformAccountId());
        if (platformAccountId == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var defaultAccount = saveWorkspaceDefault(context,
                new com.pip.studio.module.account.model.form.WorkspaceDefaultAccountSaveForm(context.getWorkspaceId(), platformAccountId, null), false);
        return PlatformAccountSwitchVO.builder()
                .ok(true)
                .activePlatformAccountId(platformAccountId)
                .activePlatformKey(defaultAccount.platformKey())
                .build();
    }

    private Long workspaceIdForUser(Long userId) {
        if (userId == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var workspace = workspaceApplicationService.findDefaultWorkspaceShell(userId);
        if (workspace == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaceApplicationService.requireWorkspaceMember(workspace.id(), userId);
        return workspace.id();
    }

    private WorkspaceRequestContext defaultContext(Long userId) {
        return WorkspaceRequestContext.builder()
                .workspaceId(workspaceIdForUser(userId))
                .operatorUserId(userId)
                .build();
    }

    private void requirePermission(WorkspaceRequestContext context, WorkspacePermissionEnum permission) {
        if (context == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaceApplicationService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), permission);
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
        identityService.applyUserReportedIdentity(account, form.getWechatAppid(), false);
        account.setAuthorName(text(form.getWechatAuthor()));
        account.setActive(active);
        account.setUpdateUserId(userId);
    }

    private void upsertPublishPreference(Long workspaceId, Long userId, Long platformAccountId, PlatformAccountSaveForm form,
                                        boolean unifiedDefaults) {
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
        String oldMetaJson = preference.getMetaJson();
        String nextMetaJson = preferenceMetaJson(oldMetaJson, form);
        if (unifiedDefaults) {
            // 旧微信全量表单不能恢复为尺寸/数量的第二个写入口；历史显示值原样保留。
            JsonNode previousNode = JsonPayloads.parseJson(blankDefault(oldMetaJson, "{}"));
            if (!(previousNode instanceof ObjectNode previous)) {
                throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT);
            }
            ObjectNode next = (ObjectNode) JsonPayloads.parseJson(nextMetaJson);
            for (String key : List.of("stickerDefaultImageCount", "stickerDefaultRatio")) {
                if (previous.has(key)) next.set(key, previous.get(key)); else next.remove(key);
            }
            nextMetaJson = next.toString();
        }
        preference.setMetaJson(nextMetaJson);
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
        return toShell(account, profile, preference, platformNames(List.of(account)).get(account.getPlatformKey()),
                templateOptionService::localizePersonaName, templateOptionService::localizeThemeName);
    }

    // 旧接口仍需完整列表，分批读取其配置而不截断响应；新接口传入的 rows 已由数据库分页。
    private List<PlatformAccountShellDTO> toShells(Long workspaceId, List<TbPlatformAccount> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        // 人格标签也会查库，按本次读取快照一次，不能隐藏在逐账号转换里。
        Map<String, String> personaLabels = optionLabels(templateOptionService.personaOptions());
        Map<String, String> themeLabels = optionLabels(templateOptionService.themeOptions());
        List<PlatformAccountShellDTO> result = new ArrayList<>(rows.size());
        List<TbPlatformAccount> batch = new ArrayList<>(MAX_PAGE_SIZE);
        for (TbPlatformAccount row : rows) {
            batch.add(row);
            if (batch.size() == MAX_PAGE_SIZE) {
                appendShellBatch(workspaceId, batch, result, personaLabels, themeLabels);
                batch.clear();
            }
        }
        if (!batch.isEmpty()) {
            appendShellBatch(workspaceId, batch, result, personaLabels, themeLabels);
        }
        return result;
    }

    private Map<String, String> optionLabels(List<TemplateOptionDTO> options) {
        return options.stream().collect(Collectors.toMap(
                option -> text(option.getName()), option -> valueOrEmpty(option.getLabel()), (first, next) -> first));
    }

    private void appendShellBatch(Long workspaceId, List<TbPlatformAccount> batch, List<PlatformAccountShellDTO> result,
                                  Map<String, String> personaLabels, Map<String, String> themeLabels) {
        List<Long> ids = batch.stream().map(TbPlatformAccount::getId).toList();
        AccountConfigurationBatch configurations = loadConfigurations(workspaceId, ids);
        Map<String, String> platformNames = platformNames(batch);
        for (TbPlatformAccount account : batch) {
            result.add(toShell(account, configurations.profiles().get(account.getId()), configurations.preferences().get(account.getId()),
                    platformNames.get(account.getPlatformKey()),
                    name -> personaLabels.getOrDefault(text(name), text(name)),
                    name -> themeLabels.getOrDefault(text(name), text(name))));
        }
    }

    // 仅保存一次读取的内部实体索引，不作为跨模块 DTO 或缓存；调用者保证非空且至多一百个账号。
    private record AccountConfigurationBatch(Map<Long, TbAccountProfile> profiles,
                                             Map<Long, TbPublishPreference> preferences) {
    }

    private AccountConfigurationBatch loadConfigurations(Long workspaceId, List<Long> ids) {
        Map<Long, TbAccountProfile> profiles = profileMapper.selectList(new LambdaQueryWrapper<TbAccountProfile>()
                        .eq(TbAccountProfile::getWorkspaceId, workspaceId)
                        .in(TbAccountProfile::getPlatformAccountId, ids)
                        .orderByDesc(TbAccountProfile::getUpdateTime).orderByDesc(TbAccountProfile::getId))
                .stream().collect(Collectors.toMap(TbAccountProfile::getPlatformAccountId, Function.identity(), (first, next) -> first));
        Map<Long, TbPublishPreference> preferences = publishPreferenceMapper.selectList(new LambdaQueryWrapper<TbPublishPreference>()
                        .eq(TbPublishPreference::getWorkspaceId, workspaceId)
                        .in(TbPublishPreference::getPlatformAccountId, ids)
                        .orderByDesc(TbPublishPreference::getUpdateTime).orderByDesc(TbPublishPreference::getId))
                .stream().collect(Collectors.toMap(TbPublishPreference::getPlatformAccountId, Function.identity(), (first, next) -> first));
        return new AccountConfigurationBatch(profiles, preferences);
    }

    private PlatformAccountShellDTO toShell(TbPlatformAccount account, TbAccountProfile profile, TbPublishPreference preference, String platformName,
                                           Function<String, String> personaLabel, Function<String, String> themeLabel) {
        JsonNode profileMeta = objectJson(profile == null ? null : profile.getMetaJson());
        JsonNode constraint = objectJson(profile == null ? null : profile.getConstraintJson());
        JsonNode preferenceMeta = objectJson(preference == null ? null : preference.getMetaJson());
        return PlatformAccountShellDTO.builder()
                .id(account.getId())
                .workspaceId(account.getWorkspaceId())
                .platformKey(blankDefault(account.getPlatformKey(), PLATFORM_WECHAT_MP))
                .platformLabel(blankDefault(platformName, blankDefault(account.getPlatformKey(), "平台账号")))
                .name(account.getName())
                .externalAccountId(valueOrEmpty(account.getExternalAccountId()))
                .authStatus(blankDefault(account.getAuthStatus(), AUTH_STATUS_UNCONFIGURED))
                .active(Boolean.TRUE.equals(account.getActive()))
                .topics(topicList(profile == null ? null : profile.getTopicsJson()))
                .styleProfile(profile == null ? "" : valueOrEmpty(profile.getStyleProfile()))
                .writingPersona(profile == null ? "industry-observer" : blankDefault(profile.getWritingPersona(), "industry-observer"))
                .writingPersonaLabel(personaLabel.apply(profile == null ? null : profile.getWritingPersona()))
                .defaultTheme(blankDefault(text(preferenceMeta, "defaultTheme"), "professional-clean"))
                .defaultThemeLabel(themeLabel.apply(text(preferenceMeta, "defaultTheme")))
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

    private PlatformAccountSummaryDTO toSummary(TbPlatformAccount account, TbAccountProfile profile,
                                               TbPublishPreference preference, TbSocialPlatform platform) {
        List<String> topics = topicList(profile == null ? null : profile.getTopicsJson());
        String audience = profile == null ? "" : text(profile.getAudience());
        String writingStyle = profile == null ? "" : text(profile.getStyleProfile());
        String defaultTheme = text(objectJson(preference == null ? null : preference.getMetaJson()), "defaultTheme");
        int configuredDimensions = (topics.isEmpty() && (profile == null
                || text(profile.getDomain()).isEmpty() && text(profile.getIpPositioning()).isEmpty()) ? 0 : 1)
                + (audience.isEmpty() ? 0 : 1) + (writingStyle.isEmpty() ? 0 : 1);
        String identity = text(account.getExternalAccountId());
        int identityLength = identity.codePointCount(0, identity.length());
        String identityHint = identity.isEmpty() ? "" : "***" + identity.substring(
                identity.offsetByCodePoints(0, Math.max(0, identityLength - IDENTITY_HINT_LENGTH)));
        return new PlatformAccountSummaryDTO(account.getId(), account.getWorkspaceId(), text(account.getPlatformKey()),
                platform == null ? text(account.getPlatformKey()) : platform.getName(), platform != null,
                account.getName(), identityHint, blankDefault(account.getAuthStatus(), AUTH_STATUS_UNCONFIGURED),
                Boolean.TRUE.equals(account.getActive()),
                topics.stream().limit(TOPIC_PREVIEW_LIMIT).map(this::summaryText).toList(), topics.size(),
                summaryText(audience), summaryText(writingStyle), configuredDimensions, PROFILE_DIMENSION_COUNT, summaryText(defaultTheme),
                profile == null || profile.getProfileVersion() == null ? 0 : profile.getProfileVersion(),
                profile == null ? null : profile.getProfileSource(), summaryText(profile == null ? "" : profile.getIpPositioning()),
                identityService.avatarUrl(account), account.getDisplayName(), account.getAccountUrl(), account.getAccountType(),
                com.pip.studio.module.account.model.dto.AccountContentPolicy.types(account.getContentTypesJson(), true),
                platform == null ? List.of() : com.pip.studio.module.account.model.dto.AccountContentPolicy.types(platform.getContentTypesJson(), false),
                platform == null ? List.of() : com.pip.studio.module.account.model.dto.AccountContentPolicy.types(platform.getContentTypesJson(), false),
                Boolean.TRUE.equals(account.getActive()), account.getStatus(), account.getConnectionVerifiedAt(),
                summaryText(profile == null ? "" : profile.getDomain()));
    }

    private String summaryText(String value) {
        String normalized = text(value);
        int count = normalized.codePointCount(0, normalized.length());
        return count <= SUMMARY_CHARACTER_LIMIT ? normalized
                : normalized.substring(0, normalized.offsetByCodePoints(0, SUMMARY_CHARACTER_LIMIT));
    }

    private <T> Page<T> accountPage(Integer page, Integer size) {
        int pageNumber = page == null ? 1 : page;
        int pageSize = size == null ? DEFAULT_PAGE_SIZE : size;
        if (pageNumber < 1 || pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        Page<T> result = new Page<>(pageNumber, pageSize);
        // 平台 FULL JOIN 聚合和画像 EXISTS 参与数量语义，禁止插件裁剪连接造成错误总数。
        result.setOptimizeCountSql(false);
        return result;
    }

    private String searchText(String value, int maximumLength) {
        String normalized = text(value);
        if (normalized.length() > maximumLength) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return normalized;
    }

    private String searchPattern(String value) {
        String normalized = searchText(value, MAX_QUERY_LENGTH);
        return normalized.isEmpty() ? "" : "%" + normalized.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }

    private PlatformAccountPublishCredentialDTO toPublishCredential(WorkspaceRequestContext context, TbPlatformAccount account) {
        if (account == null) {
            return null;
        }
        if (!PLATFORM_WECHAT_MP.equals(account.getPlatformKey())) {
            throw new BusinessException(Code.ACCOUNT_CONFIG_INVALID);
        }
        return PlatformAccountPublishCredentialDTO.builder()
                .platformAccountId(account.getId())
                .workspaceId(account.getWorkspaceId())
                .identityVersion(account.getIdentityVersion())
                .authVersion(account.getAuthVersion())
                .platformKey(blankDefault(account.getPlatformKey(), PLATFORM_WECHAT_MP))
                .accountName(valueOrEmpty(account.getName()))
                .wechatAppId(valueOrEmpty(account.getExternalAccountId()))
                .wechatSecret(credentialService.readSecret(context, account, WECHAT_SECRET_TYPE))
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
                .orderByDesc(TbAccountProfile::getUpdateTime).orderByDesc(TbAccountProfile::getId)
                .last("limit 1"));
    }

    private TbPublishPreference preferenceFor(Long workspaceId, Long platformAccountId) {
        if (workspaceId == null || platformAccountId == null) {
            return null;
        }
        return publishPreferenceMapper.selectOne(new LambdaQueryWrapper<TbPublishPreference>()
                .eq(TbPublishPreference::getWorkspaceId, workspaceId)
                .eq(TbPublishPreference::getPlatformAccountId, platformAccountId)
                .orderByDesc(TbPublishPreference::getUpdateTime).orderByDesc(TbPublishPreference::getId)
                .last("limit 1"));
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

    private Long normalizeId(Long value) {
        return value == null || value <= 0 ? null : value;
    }

    /** 单次或有界批次读取真实目录名称，停用不隐藏已有账号，目录缺失保留稳定键。 */
    private Map<String, String> platformNames(List<TbPlatformAccount> accounts) {
        List<String> keys = accounts.stream().map(TbPlatformAccount::getPlatformKey)
                .filter(key -> key != null && !key.isBlank()).distinct().toList();
        if (keys.isEmpty()) return Map.of();
        return socialPlatformMapper.selectList(new LambdaQueryWrapper<TbSocialPlatform>()
                        .select(TbSocialPlatform::getPlatformKey, TbSocialPlatform::getName)
                        .in(TbSocialPlatform::getPlatformKey, keys))
                .stream().collect(Collectors.toMap(TbSocialPlatform::getPlatformKey,
                        platform -> blankDefault(platform.getName(), platform.getPlatformKey())));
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

    private String toJsonString(JsonNode value) {
        return value == null ? "{}" : value.toString();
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
