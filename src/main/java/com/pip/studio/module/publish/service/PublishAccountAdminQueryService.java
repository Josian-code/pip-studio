package com.pip.studio.module.publish.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.publish.mapper.PublishAccountAdminQueryMapper;
import com.pip.studio.module.publish.model.dto.PublishAccountRecordDTO;
import com.pip.studio.module.publish.model.dto.PublishAccountRefDTO;
import com.pip.studio.module.publish.model.dto.PublishManagementStatisticsRowDTO;
import com.pip.studio.module.publish.model.dto.PublishStatisticsDTO;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_ACCOUNT_READ;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;

/** 后台账号发布事实的跨模块公共查询；不伪造租户成员、不执行发布/恢复、不读取账号秘密。 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PublishAccountAdminQueryService {
    /** 单次平台/账号统计的最大定位数量，单位：个，与后台单页最大容量一致。 */
    private static final int MAX_BATCH_SIZE = 100;
    /** 平台键最大长度，单位：字符，与发布事实字段一致。 */
    private static final int MAX_PLATFORM_KEY_LENGTH = 64;
    /** 默认数据库分页容量，单位：条。 */
    private static final int DEFAULT_PAGE_SIZE = 20;
    /** 最大数据库分页容量，单位：条。 */
    private static final int MAX_PAGE_SIZE = 100;
    /** 最大页号，防止无界 offset 请求。 */
    private static final int MAX_PAGE_NUMBER = 1_000_000;
    private final AdminPermissionService adminPermissions;
    private final PublishAccountAdminQueryMapper queries;
    private final com.pip.studio.module.content.service.CreativeRecordQueryService contentQueries;

    /**
     * 批量读取本页平台的全局发布统计，只返回计数，不泄露跨空间作品明细。
     * 调用方负责平台读取入口的审计；此处再次检查全局平台读取职责。
     *
     * @param actor 服务端认证操作者
     * @param platformKeys 本页平台键，最多 100 个，不允许借空集合查询全部平台
     * @return 按请求平台键返回的统计；无发布事实的平台返回零统计，无外部副作用
     */
    public Map<String, PublishStatisticsDTO> platformStatistics(CurrentUserIdentity actor, List<String> platformKeys) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ);
        requireBatch(platformKeys);
        var result = new LinkedHashMap<String, PublishStatisticsDTO>();
        for (String key : platformKeys) {
            if (key == null || key.isBlank() || key.trim().length() > MAX_PLATFORM_KEY_LENGTH) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            }
            result.put(key.trim(), PublishStatisticsDTO.empty());
        }
        if (!result.isEmpty()) {
            for (var row : queries.selectPlatformStatistics(List.copyOf(result.keySet()))) {
                if (!result.containsKey(row.getPlatformKey())) throw invalidProjection();
                result.put(row.getPlatformKey(), statistics(row));
            }
        }
        return result;
    }

    /**
     * 查询已由账号入口校验真实归属的一个账号统计；空间与账号均必须明确。
     *
     * @param actor 具有跨空间账号读取职责的当前操作者
     * @param workspaceId 真实归属空间 ID
     * @param accountId 该空间的真实平台账号 ID
     * @return 零或真实发布事实统计，不读取默认空间，不触发外部调用
     */
    public PublishStatisticsDTO accountStatistics(CurrentUserIdentity actor, Long workspaceId, Long accountId) {
        return accountStatistics(actor, List.of(new PublishAccountRefDTO(workspaceId, accountId))).get(accountId);
    }

    /**
     * 有界批量查询本页账号统计，所有 SQL 使用精确的空间/账号对，禁止逐账号查询。
     * 账号入口先核对对象归属并审计；此处独立复核全局账号读取职责。
     *
     * @param actor 当前认证操作者
     * @param accounts 已核对的本页账号定位，最多 100 对；同账号 ID 的冲突空间拒绝
     * @return 以全局账号 ID 为键的完整统计，无事实的账号返回零统计
     */
    public Map<Long, PublishStatisticsDTO> accountStatistics(CurrentUserIdentity actor, List<PublishAccountRefDTO> accounts) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_ACCOUNT_READ);
        requireBatch(accounts);
        var refs = new LinkedHashMap<Long, PublishAccountRefDTO>();
        var result = new LinkedHashMap<Long, PublishStatisticsDTO>();
        for (var ref : accounts) {
            if (ref == null) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            requireAccount(ref.workspaceId(), ref.accountId());
            var previous = refs.putIfAbsent(ref.accountId(), ref);
            if (previous != null && !previous.equals(ref)) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            result.put(ref.accountId(), PublishStatisticsDTO.empty());
        }
        if (!refs.isEmpty()) {
            for (var row : queries.selectAccountStatistics(List.copyOf(refs.values()))) {
                var ref = refs.get(row.getAccountId());
                if (ref == null || !Objects.equals(ref.workspaceId(), row.getWorkspaceId())) throw invalidProjection();
                result.put(ref.accountId(), statistics(row));
            }
        }
        return result;
    }

    /**
     * 按明确账号分页展示真实发布包及最新实际投递事实；尚未投递的包也可查阅。
     *
     * @param actor 当前认证账号管理员
     * @param workspaceId 原始归属空间
     * @param accountId 原始平台账号
     * @param page 页号，默认 1，范围 1—1000000
     * @param size 每页容量，默认 20，范围 1—100
     * @return 数据库分页的作品/交付摘要，不含原始载荷、秘密或供应商原文
     */
    public PageResponseVO<PublishAccountRecordDTO> pageAccountRecords(
            CurrentUserIdentity actor, Long workspaceId, Long accountId, Integer page, Integer size) {
        return page(actor, workspaceId, accountId, page, size, false);
    }

    /**
     * 按明确账号分页展示实际投递尝试历史，包括失败、未知与重试，不生成占位尝试。
     *
     * @param actor 当前认证账号管理员
     * @param workspaceId 原始归属空间
     * @param accountId 原始平台账号
     * @param page 页号，默认 1，范围 1—1000000
     * @param size 每页容量，默认 20，范围 1—100
     * @return 物理分页的实际 Attempt 与其正式回执，不触发第三方查询或重试
     */
    public PageResponseVO<PublishAccountRecordDTO> pageAccountAttempts(
            CurrentUserIdentity actor, Long workspaceId, Long accountId, Integer page, Integer size) {
        return page(actor, workspaceId, accountId, page, size, true);
    }

    private PageResponseVO<PublishAccountRecordDTO> page(CurrentUserIdentity actor, Long workspaceId, Long accountId,
            Integer requestedPage, Integer requestedSize, boolean history) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_ACCOUNT_READ);
        requireAccount(workspaceId, accountId);
        int page = requestedPage == null ? 1 : requestedPage;
        int size = requestedSize == null ? DEFAULT_PAGE_SIZE : requestedSize;
        if (page < 1 || page > MAX_PAGE_NUMBER || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        long total = history ? queries.countAccountAttempts(workspaceId, accountId)
                : queries.countAccountPackages(workspaceId, accountId);
        if (total == 0) return new PageResponseVO<>(List.of(), 0L);
        long offset = ((long) page - 1) * size;
        var rows = history ? queries.selectAccountAttemptPage(workspaceId, accountId, offset, size)
                : queries.selectAccountPackagePage(workspaceId, accountId, offset, size);
        if (rows.size() > size || rows.stream().anyMatch(row -> !Objects.equals(row.workspaceId(), workspaceId)
                || !Objects.equals(row.accountId(), accountId))) throw invalidProjection();
        var bodyIds = rows.stream().map(PublishAccountRecordDTO::contentBodyId).filter(Objects::nonNull).distinct().toList();
        var origins = bodyIds.isEmpty() ? Map.<Long, com.pip.studio.module.content.model.dto.ContentCreationOriginDTO>of()
                : contentQueries.adminCreationOrigins(actor, workspaceId, bodyIds);
        var enriched = rows.stream().map(row -> {
            var origin = row.contentBodyId() == null ? null : origins.get(row.contentBodyId());
            if (origin == null) return row;
            if (!Objects.equals(row.contentItemId(), origin.contentItemId())) throw invalidProjection();
            return row.withCreationMode(origin.creationMode()).withCreationMethod(origin.creationMethod());
        }).toList();
        return new PageResponseVO<>(enriched, total);
    }

    private void requireBatch(List<?> values) {
        if (values == null || values.size() > MAX_BATCH_SIZE) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
    }

    private void requireAccount(Long workspaceId, Long accountId) {
        if (workspaceId == null || workspaceId <= 0 || accountId == null || accountId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
    }

    private PublishStatisticsDTO statistics(PublishManagementStatisticsRowDTO row) {
        return new PublishStatisticsDTO(row.getPackageCount(), row.getAttemptCount(), row.getDraftSavedCount(),
                row.getAcceptedCount(), row.getUnderReviewCount(), row.getPublicCount(), row.getFailedCount(),
                row.getUnknownCount(), row.getLastAttemptTime());
    }

    private BusinessException invalidProjection() {
        return new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
    }
}
