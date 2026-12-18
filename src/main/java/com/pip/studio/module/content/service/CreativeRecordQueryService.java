package com.pip.studio.module.content.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.AdminPermissionEnum;
import com.pip.studio.common.enums.CreativeRecordKindEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.content.mapper.TbContentItemMapper;
import com.pip.studio.module.content.mapper.TbCreativeBriefMapper;
import com.pip.studio.module.content.model.dto.CreativeRecordPageDTO;
import com.pip.studio.module.content.model.dto.CreativeRecordSummaryDTO;
import com.pip.studio.module.content.model.dto.ContentCreationOriginDTO;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.execution.service.CreativeGenerationRecordQueryService;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 只读创作目录；生成事实通过 execution 公开服务取得，不恢复、确认或执行任务。 */
@Service
@RequiredArgsConstructor
public class CreativeRecordQueryService {
    /** 最近目录单页默认条数。 */
    public static final int DEFAULT_LIMIT = 20;
    /** 数据库单页上限，不允许全量扫描后内存分页。 */
    public static final int MAX_LIMIT = 50;
    /** 目录名称截取上限，按 PostgreSQL 字符计，不返回完整意图。 */
    private static final int LABEL_LIMIT = 120;
    /** 当前可识别的中立 Brief 和作品头格式，旧作品不自动迁入。 */
    private static final int HEAD_SCHEMA_VERSION = 1;
    /** PostgreSQL timestamp 的微秒精度对应纳秒倍数。 */
    private static final int NANOS_PER_MICROSECOND = 1_000;
    /** ISO 本地时间至微秒的最长字符数。 */
    private static final int MAX_CURSOR_TIME_LENGTH = 26;

    private final TbCreativeBriefMapper briefMapper;
    private final TbContentItemMapper itemMapper;
    private final WorkspaceService workspaceService;
    private final AdminPermissionService adminPermissions;
    private final CreativeGenerationRecordQueryService jobs;

    /** 供账号发布页有界读取原冻结分类，独立核验跨空间账号读取职责。 */
    public Map<Long, ContentCreationOriginDTO> adminCreationOrigins(
            CurrentUserIdentity actor, Long workspaceId, List<Long> bodyIds) {
        adminPermissions.require(actor, AdminPermissionEnum.SOCIAL_PLATFORM_ACCOUNT_READ);
        if (workspaceId == null || workspaceId <= 0 || bodyIds == null || bodyIds.size() > 100
                || bodyIds.stream().anyMatch(id -> id == null || id <= 0)) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        if (bodyIds.isEmpty()) return Map.of();
        var result = new HashMap<Long, ContentCreationOriginDTO>();
        for (var row : itemMapper.selectCreationOrigins(workspaceId, bodyIds)) {
            if (!bodyIds.contains(row.contentBodyId())) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            result.put(row.contentBodyId(), row);
        }
        return result;
    }

    /**
     * 查询当前空间已保存条件或中立作品，不按创建人伪造租户边界，不输出完整输入。
     *
     * @param context 当前空间与操作者，复用现有 content.read 检查
     * @param kind 作品或条件目录；两类分别翻页，不把一份条件下多个作品折成一个
     * @param limit 单页 1～50 条
     * @param beforeUpdatedAt 原样时间游标，初页为空
     * @param beforeRecordId 同时间的 ID 游标，必须与时间同时提供
     * @return 保存摘要及下一页游标；并发编辑可使记录移到首页，不保证跨请求历史快照
     */
    @Transactional(readOnly = true)
    public CreativeRecordPageDTO list(WorkspaceRequestContext context, CreativeRecordKindEnum kind, int limit,
                                      String beforeUpdatedAt, Long beforeRecordId) {
        return list(context, kind, limit, beforeUpdatedAt, beforeRecordId, false);
    }

    /** 查询保存目录或已启动生成的最近创作；后者只通过执行 Owner 取得真实任务引用。 */
    @Transactional(readOnly = true)
    public CreativeRecordPageDTO list(WorkspaceRequestContext context, CreativeRecordKindEnum kind, int limit,
                                      String beforeUpdatedAt, Long beforeRecordId, boolean generatedOnly) {
        if (context == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_READ);
        if (kind == null || limit < 1 || limit > MAX_LIMIT || (beforeUpdatedAt == null) != (beforeRecordId == null)
                || beforeRecordId != null && beforeRecordId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        LocalDateTime before = parseCursorTime(beforeUpdatedAt);
        if (generatedOnly) {
            if (kind != CreativeRecordKindEnum.WORK) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            var references = jobs.listCreativeGenerationRecords(context, before, beforeRecordId, limit + 1);
            boolean hasMore = references.size() > limit;
            var page = references.stream().limit(limit).toList();
            var rows = page.isEmpty() ? List.<CreativeRecordSummaryDTO>of()
                    : itemMapper.listCreativeRecordsByIds(context.getWorkspaceId(), HEAD_SCHEMA_VERSION,
                        page.stream().map(ref -> ref.contentItemId()).toList(), LABEL_LIMIT);
            var byId = rows.stream().collect(Collectors.toMap(row -> row.getRecordId(), row -> row));
            var records = page.stream().map(ref -> {
                var row = byId.get(ref.contentItemId());
                if (row != null) row.setCommandId(ref.commandId());
                return row;
            }).filter(Objects::nonNull).toList();
            var last = hasMore ? page.getLast() : null;
            // 已删除的作品不回显；游标仍推进执行引用，允许稀疏页而不会循环读取已删条目。
            return new CreativeRecordPageDTO(kind, records, hasMore,
                    last == null ? null : last.createdAt(), last == null ? null : last.contentItemId());
        }
        var result = switch (kind) {
            case WORK -> itemMapper.listCreativeRecords(context.getWorkspaceId(), HEAD_SCHEMA_VERSION,
                    before, beforeRecordId, limit + 1, LABEL_LIMIT);
            case BRIEF -> briefMapper.listCreativeRecords(context.getWorkspaceId(), HEAD_SCHEMA_VERSION,
                    before, beforeRecordId, limit + 1, LABEL_LIMIT);
        };
        var records = new ArrayList<>(result);
        boolean hasMore = records.size() > limit;
        // SQL 只多取一条哨兵记录；不是读取完整结果集后截断。
        if (hasMore) {
            records.removeLast();
        }
        var last = hasMore ? records.getLast() : null;
        return new CreativeRecordPageDTO(kind, List.copyOf(records), hasMore,
                last == null ? null : last.getUpdatedAt(), last == null ? null : last.getRecordId());
    }

    private LocalDateTime parseCursorTime(String value) {
        if (value == null) {
            return null;
        }
        try {
            if (value.length() > MAX_CURSOR_TIME_LENGTH) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            }
            var time = LocalDateTime.parse(value);
            if (time.getYear() < 1 || time.getYear() > 9999 || time.getNano() % NANOS_PER_MICROSECOND != 0) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            }
            return time;
        } catch (DateTimeParseException exception) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
    }
}
