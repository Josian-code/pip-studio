package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.AccountAuthorizationStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.entity.TbSocialPlatform;
import com.pip.studio.module.account.mapper.TbPlatformAccountMapper;
import com.pip.studio.module.account.mapper.TbSocialPlatformMapper;
import com.pip.studio.module.account.model.dto.PlatformAccountAdminDetailDTO;
import com.pip.studio.module.account.model.form.PlatformAccountAdminRecordSaveForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.account.model.dto.AccountProfileSnapshotDTO;
import com.pip.studio.module.account.model.dto.AccountConnectionParametersDTO;
import com.pip.studio.module.account.model.dto.AccountConnectionStateDTO;
import com.pip.studio.module.account.model.dto.AccountContentPolicy;
import com.pip.studio.module.publish.model.dto.PublishAccountRecordDTO;
import com.pip.studio.module.publish.model.dto.PublishAccountRefDTO;
import com.pip.studio.module.publish.model.dto.PublishStatisticsDTO;
import com.pip.studio.module.publish.service.PublishAccountAdminQueryService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.material.service.MaterialImageInspectionService;
import com.pip.studio.module.material.service.MediaStorageService;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.util.UUID;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_ACCOUNT_EDIT;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_ACCOUNT_READ;

/** 账号 Owner 的跨空间管理门面；不伪造成员上下文，不读取秘密或接管用户授权。 */
@Service
@RequiredArgsConstructor
public class PlatformAccountAdminService {
    /** 数据库分页及检索长度上限。 */
    private static final int MAX_PAGE_SIZE = 100;
    /** 普通后台只维护当前账号记录，删除事实与历史由原 Owner 保留。 */
    private static final String ACTIVE = "active";
    /** 跨空间账号审计资源。 */
    private static final String RESOURCE = "platform_account";
    /** 显式跨空间账号列表读取动作。 */
    private static final String PAGE_ACTION = "socialPlatform.account.page";
    /** 显式跨空间账号详情读取动作。 */
    private static final String DETAIL_ACTION = "socialPlatform.account.detail";
    /** 管理员普通资料维护动作，不包含授权操作。 */
    private static final String SAVE_ACTION = "socialPlatform.account.saveRecord";
    /** 账号作品发布摘要的跨空间读取审计动作。 */
    private static final String RECORD_PAGE_ACTION = "socialPlatform.account.publishRecord.page";
    /** 实际投递尝试历史的跨空间读取审计动作。 */
    private static final String ATTEMPT_PAGE_ACTION = "socialPlatform.account.publishAttempt.page";
    private final TbPlatformAccountMapper accounts;
    private final TbSocialPlatformMapper platforms;
    private final AdminPermissionService permissions;
    private final AuditLogService audit;
    private final Validator validator;
    private final PlatformAccountIdentityService identities;
    private final SocialPlatformCatalogService catalog;
    private final AccountProfileService profiles;
    private final AccountConnectionParametersService parameters;
    private final AccountConnectionStateQueryService connections;
    private final PublishAccountAdminQueryService publishQueries;
    private final WorkspaceService workspaces;
    private final MaterialImageInspectionService imageInspection;
    private final MediaStorageService mediaStorage;
    /** 账号头像文件上限，单位字节。 */
    private static final int MAX_AVATAR_BYTES = 2 * 1024 * 1024;

    /**
     * 用显式全局读权限分页查询真实用户空间账号，并审计所读范围；不要求伪造成员关系。
     *
     * @param actor 后端认证管理员
     * @param workspaceId 可选明确空间
     * @param createUserId 可选创建用户
     * @param platformKey 可选发布平台
     * @param query 账号名称或记录身份关键字
     * @param authStatus 已有授权状态
     * @param page 页码，从 1 开始
     * @param size 页容量，1 至 100
     * @return 无秘密的物理分页
     */
    @Transactional(rollbackFor = Exception.class)
    public PageResponseVO<PlatformAccountAdminDetailDTO> page(CurrentUserIdentity actor, Long workspaceId,
            Long createUserId, String platformKey, String query, String authStatus, int page, int size) {
        permissions.require(actor, SOCIAL_PLATFORM_ACCOUNT_READ);
        String keyword = query == null ? "" : query.strip();
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE || keyword.length() > MAX_PAGE_SIZE
                || workspaceId != null && workspaceId <= 0 || createUserId != null && createUserId <= 0
                || platformKey != null && !platformKey.matches("[a-z][a-z0-9_]{0,63}")
                || authStatus != null && Arrays.stream(AccountAuthorizationStatusEnum.values())
                .noneMatch(value -> value.getValue().equals(authStatus))) throw invalid();
        var result = accounts.selectPage(new Page<>(page, size), Wrappers.<TbPlatformAccount>lambdaQuery()
                .eq(TbPlatformAccount::getStatus, ACTIVE)
                .eq(workspaceId != null, TbPlatformAccount::getWorkspaceId, workspaceId)
                .eq(createUserId != null, TbPlatformAccount::getCreateUserId, createUserId)
                .eq(platformKey != null, TbPlatformAccount::getPlatformKey, platformKey)
                .eq(authStatus != null, TbPlatformAccount::getAuthStatus, authStatus)
                .and(!keyword.isEmpty(), wrapper -> wrapper.like(TbPlatformAccount::getName, keyword)
                        .or().like(TbPlatformAccount::getExternalAccountId, keyword))
                .orderByDesc(TbPlatformAccount::getId));
        var keys = result.getRecords().stream().map(TbPlatformAccount::getPlatformKey).distinct().toList();
        Map<String, TbSocialPlatform> directory = keys.isEmpty() ? Map.of()
                : platforms.selectList(Wrappers.<TbSocialPlatform>lambdaQuery().in(TbSocialPlatform::getPlatformKey, keys))
                .stream().collect(Collectors.toMap(TbSocialPlatform::getPlatformKey, Function.identity()));
        var contentTypes = catalog.registeredContentTypes(keys);
        var statistics = publishQueries.accountStatistics(actor, result.getRecords().stream()
                .map(row -> new PublishAccountRefDTO(row.getWorkspaceId(), row.getId())).toList());
        var workspaceNames = workspaces.names(result.getRecords().stream().map(TbPlatformAccount::getWorkspaceId).distinct().toList());
        var records = result.getRecords().stream().map(row -> project(row, directory.get(row.getPlatformKey()),
                contentTypes.getOrDefault(row.getPlatformKey(), List.of()), null, null, null,
                statistics.get(row.getId()), workspaceNames.get(row.getWorkspaceId()))).toList();
        audit.recordSystemAction(actor.userId(), RESOURCE, 0L, PAGE_ACTION, null, null, "succeeded",
                String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode().put("workspaceId", workspaceId)
                        .put("createUserId", createUserId).put("platformKey", platformKey)
                        .put("page", page).put("size", size).put("returnedCount", result.getRecords().size()));
        return new PageResponseVO<>(records, result.getTotal());
    }

    /** 读取显式空间中的账号资料、完整画像与脱敏连接证据并审计；不取秘密或执行平台检测。 */
    @Transactional(rollbackFor = Exception.class)
    public PlatformAccountAdminDetailDTO detail(CurrentUserIdentity actor, Long workspaceId, Long accountId) {
        permissions.require(actor, SOCIAL_PLATFORM_ACCOUNT_READ);
        var row = requireAccount(workspaceId, accountId, false);
        var platform = directory(row.getPlatformKey());
        var result = project(row, platform, contentTypes(row), profiles.snapshot(row),
                platform == null ? null : parameters.detail(row), connections.state(row),
                publishQueries.accountStatistics(actor, workspaceId, accountId), workspaceName(workspaceId));
        audit.recordSystemAction(actor.userId(), RESOURCE, row.getId(), DETAIL_ACTION, row.getStatus(),
                row.getStatus(), "succeeded", String.valueOf(Code.SUCCESS.getCode()),
                JsonPayloads.objectNode().put("workspaceId", workspaceId).put("accountId", accountId));
        return result;
    }

    /** 同一账号锁和事务内保存资料及画像偏好；保留身份、授权、归属和审计。 */
    @Transactional(rollbackFor = Exception.class)
    public PlatformAccountAdminDetailDTO saveRecord(CurrentUserIdentity actor, PlatformAccountAdminRecordSaveForm form) {
        permissions.require(actor, SOCIAL_PLATFORM_ACCOUNT_READ, SOCIAL_PLATFORM_ACCOUNT_EDIT);
        if (form == null || !validator.validate(form).isEmpty()) throw invalid();
        var row = requireAccount(form.workspaceId(), form.accountId(), true);
        if (!Objects.equals(row.getVersion(), form.expectedVersion())) throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
        identities.applyAvatarUrl(row, form.avatarUrl());
        row.setName(form.name().strip());
        row.setDisplayName(row.getName());
        row.setAuthorName(form.authorName() == null ? "" : form.authorName().strip());
        row.setUpdateUserId(actor.userId());
        if (accounts.updateById(row) != 1) throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
        if (form.preferences() != null) {
            profiles.saveForAdmin(row, actor.userId(), form.preferences());
            // 画像与资料位于同一物理行，必须返回画像保存后的账号 CAS 版本。
            row = requireAccount(form.workspaceId(), form.accountId(), false);
        }
        audit.recordSystemAction(actor.userId(), RESOURCE, row.getId(), SAVE_ACTION, row.getStatus(),
                row.getStatus(), "succeeded", String.valueOf(Code.SUCCESS.getCode()),
                JsonPayloads.objectNode().put("workspaceId", row.getWorkspaceId()).put("accountId", row.getId())
                        .put("expectedVersion", form.expectedVersion()).put("version", row.getVersion()));
        var platform = directory(row.getPlatformKey());
        return project(row, platform, contentTypes(row), profiles.snapshot(row),
                platform == null ? null : parameters.detail(row), connections.state(row),
                publishQueries.accountStatistics(actor, row.getWorkspaceId(), row.getId()), workspaceName(row.getWorkspaceId()));
    }

    /**
     * 读取明确账号的作品发布摘要，先验证真实账号归属，再调用发布 Owner 的数据库分页并审计。
     *
     * @param actor 后端认证管理员，需显式账号读取职责
     * @param workspaceId 真实所属空间
     * @param accountId 明确账号 ID
     * @param page 页码，1 至 1000000
     * @param size 页容量，1 至 100
     * @return 发布包及其最新事实摘要，不读正文、秘密或调用第三方
     */
    @Transactional(rollbackFor = Exception.class)
    public PageResponseVO<PublishAccountRecordDTO> publishRecordPage(CurrentUserIdentity actor,
            Long workspaceId, Long accountId, int page, int size) {
        return publishPage(actor, workspaceId, accountId, page, size, false);
    }

    /**
     * 读取明确账号的实际尝试历史，包括失败和重试；归属、显式职责与系统审计沿用账号门面。
     *
     * @param actor 后端认证管理员
     * @param workspaceId 真实所属空间
     * @param accountId 明确账号 ID
     * @param page 页码，1 至 1000000
     * @param size 页容量，1 至 100
     * @return 实际 Attempt 及对应回执的物理分页，不恢复或重试投递
     */
    @Transactional(rollbackFor = Exception.class)
    public PageResponseVO<PublishAccountRecordDTO> publishAttemptPage(CurrentUserIdentity actor,
            Long workspaceId, Long accountId, int page, int size) {
        return publishPage(actor, workspaceId, accountId, page, size, true);
    }

    private PageResponseVO<PublishAccountRecordDTO> publishPage(CurrentUserIdentity actor, Long workspaceId,
            Long accountId, int page, int size, boolean history) {
        permissions.require(actor, SOCIAL_PLATFORM_ACCOUNT_READ);
        requireAccount(workspaceId, accountId, false);
        var result = history ? publishQueries.pageAccountAttempts(actor, workspaceId, accountId, page, size)
                : publishQueries.pageAccountRecords(actor, workspaceId, accountId, page, size);
        audit.recordSystemAction(actor.userId(), RESOURCE, accountId, history ? ATTEMPT_PAGE_ACTION : RECORD_PAGE_ACTION,
                null, null, "succeeded", String.valueOf(Code.SUCCESS.getCode()),
                JsonPayloads.objectNode().put("workspaceId", workspaceId).put("accountId", accountId)
                        .put("page", page).put("size", size).put("returnedCount", result.getRecords().size()));
        return result;
    }

    /** 上传头像草稿，显式核验管理职责和目标归属；保存资料前不替换当前头像。 */
    public String uploadAvatar(CurrentUserIdentity actor, Long workspaceId, Long accountId, MultipartFile file) {
        permissions.require(actor, SOCIAL_PLATFORM_ACCOUNT_READ, SOCIAL_PLATFORM_ACCOUNT_EDIT);
        requireAccount(workspaceId, accountId, false);
        if (file == null || file.isEmpty() || file.getSize() > MAX_AVATAR_BYTES) {
            throw new BusinessException(Code.FILE_UPLOAD_INVALID, "头像须为不超过 2 MiB 的 PNG、JPEG 或 GIF 图片");
        }
        try (var input = file.getInputStream()) {
            byte[] bytes = input.readNBytes(MAX_AVATAR_BYTES + 1);
            if (bytes.length > MAX_AVATAR_BYTES) throw new BusinessException(Code.FILE_UPLOAD_INVALID);
            var image = imageInspection.inspect(bytes);
            var stored = mediaStorage.storeMediaBytes(workspaceId, "accountAvatar", UUID.randomUUID() + "." + image.suffix(),
                    bytes, image.contentType());
            if (stored.publicUrl() == null || stored.publicUrl().isBlank()) throw new BusinessException(Code.OBJECT_STORAGE_UPLOAD_FAILED);
            audit.recordSystemAction(actor.userId(), RESOURCE, accountId, "socialPlatform.account.uploadAvatar",
                    null, null, "succeeded", String.valueOf(Code.SUCCESS.getCode()),
                    JsonPayloads.objectNode().put("workspaceId", workspaceId).put("sizeBytes", bytes.length));
            return stored.publicUrl();
        } catch (IOException exception) {
            throw new BusinessException(Code.FILE_UPLOAD_INVALID);
        }
    }

    private String workspaceName(Long workspaceId) {
        return workspaces.names(List.of(workspaceId)).get(workspaceId);
    }

    private TbPlatformAccount requireAccount(Long workspaceId, Long accountId, boolean lock) {
        if (workspaceId == null || workspaceId <= 0 || accountId == null || accountId <= 0) throw invalid();
        var row = lock ? accounts.lockAccount(workspaceId, accountId, ACTIVE)
                : accounts.selectOne(Wrappers.<TbPlatformAccount>lambdaQuery()
                        .eq(TbPlatformAccount::getWorkspaceId, workspaceId).eq(TbPlatformAccount::getId, accountId)
                        .eq(TbPlatformAccount::getStatus, ACTIVE));
        if (row == null || !Objects.equals(row.getWorkspaceId(), workspaceId) || !Objects.equals(row.getId(), accountId)
                || !ACTIVE.equals(row.getStatus())) throw new BusinessException(Code.PLATFORM_ACCOUNT_NOT_FOUND);
        return row;
    }

    private TbSocialPlatform directory(String key) {
        return platforms.selectOne(Wrappers.<TbSocialPlatform>lambdaQuery().eq(TbSocialPlatform::getPlatformKey, key));
    }

    private List<String> contentTypes(TbPlatformAccount row) {
        return catalog.registeredContentTypes(List.of(row.getPlatformKey())).getOrDefault(row.getPlatformKey(), List.of());
    }

    private PlatformAccountAdminDetailDTO project(TbPlatformAccount row, TbSocialPlatform platform,
            List<String> contentTypes, AccountProfileSnapshotDTO profile, AccountConnectionParametersDTO parameters,
            AccountConnectionStateDTO connection, PublishStatisticsDTO statistics, String workspaceName) {
        var preferred = AccountContentPolicy.types(row.getContentTypesJson(), true);
        var declared = platform == null ? List.<String>of() : AccountContentPolicy.types(platform.getContentTypesJson(), false);
        return new PlatformAccountAdminDetailDTO(row.getId(), row.getWorkspaceId(), row.getCreateUserId(),
                row.getUpdateUserId(), row.getPlatformKey(), platform == null ? row.getPlatformKey() : platform.getName(),
                platform == null ? null : platform.getLogoUrl(), row.getName(), row.getExternalAccountId(),
                row.getAuthorName(), row.getIdentityBinding(), row.getAuthStatus(), row.getStatus(), row.getVersion(),
                row.getCreateTime(), row.getUpdateTime(), row.getIdentityVersion(), row.getAuthVersion(),
                row.getVerifiedExternalIdentity(), JsonPayloads.parseTextArray(row.getScopesJson()),
                row.getAuthExpiresAt(), row.getCredentialRef() != null && !row.getCredentialRef().isBlank(),
                identities.avatarUrl(row), contentTypes, profile, parameters, connection, statistics,
                row.getDisplayName(), row.getAccountUrl(), row.getAccountType(), preferred, declared,
                declared, Boolean.TRUE.equals(row.getActive()),
                row.getConnectionVerifiedAt(), workspaceName);
    }

    private BusinessException invalid() { return new BusinessException(Code.PARAM_VERIFY_FAILED); }
}
