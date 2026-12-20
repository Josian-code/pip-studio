package com.pip.studio.module.operation.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.module.account.model.dto.OperationAccountDTO;
import com.pip.studio.module.account.service.OperationAccountService;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.operation.mapper.OperationAnalyticsMapper;
import com.pip.studio.module.operation.model.dto.AnalyticsQueryDTO;
import com.pip.studio.module.operation.model.dto.AnalyticsRowDTO;
import com.pip.studio.module.operation.model.vo.AnalyticsVO.*;
import com.pip.studio.module.publish.service.PublishReceiptSummaryService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 数据库完成分组、排序及覆盖统计。同一次响应中的列表和小计读取同一份快照。 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, rollbackFor = Exception.class)
public class OperationAnalyticsService {
    /** 自媒体日表统一按北京时间统计。 */
    static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    /** 统计窗口，0 代表累计，-1 代表从发布日算起的前七个自然日。 */
    private static final Map<String, Integer> PERIODS = Map.of("total", 0, "week", 7, "month", 30, "first", -1);
    /** 允许参与排序的公开字段。 */
    private static final Set<String> SORTS = Set.of("published", "views", "likes", "comments", "shares", "favorites");

    private final OperationAccountService accounts;
    private final OperationAnalyticsMapper mapper;
    private final WorkspaceService workspaces;
    private final ContentService contents;
    private final PublishReceiptSummaryService receipts;

    /** 查询授权空间的各账号表现和当前作品页。日期可回溯，账号筛选仅影响作品列表。 */
    public Overview overview(WorkspaceRequestContext ctx, Long accountId, LocalDate end, String period,
            String keyword, String sort, Long contentItemId, boolean newOnly, int page, int size) {
        var q = query(ctx, accountId, end, period, keyword, sort, null, contentItemId, newOnly, page, size);
        boolean writable = ctx.hasPermission(WorkspacePermissionEnum.OPERATION_WRITE.getValue());
        if (q.accounts().isEmpty()) return new Overview(q.endDate(), List.of(), new PageResponseVO<>(List.of(), 0L), writable);
        var summaries = summaries(q, null);
        var groups = mapper.groups(q);
        long total = groups.isEmpty() ? 0L : groups.getFirst().getTotalCount();
        if (groups.isEmpty() && q.offset() > 0) {
            var first = mapper.groups(new AnalyticsQueryDTO(q.workspaceId(), q.accounts(), q.accountId(), q.endDate(),
                    q.days(), q.keyword(), q.sort(), null, q.contentItemId(), q.newOnly(), 1, 0));
            if (!first.isEmpty()) total = first.getFirst().getTotalCount();
        }
        return new Overview(q.endDate(), summaries, new PageResponseVO<>(works(q, groups), total), writable);
    }

    private List<Account> summaries(AnalyticsQueryDTO q, LocalDate start) {
        if (q.accounts().isEmpty()) return List.of();
        var directory = q.accounts().stream().collect(Collectors.toMap(OperationAccountDTO::accountId, Function.identity()));
        return mapper.accounts(q, start).stream().map(r -> account(directory.get(r.getAccountId()), r)).toList();
    }

    /** 看板筛选的是发布日，累计数据与复盘使用相同的观测截止日。 */
    public Board board(WorkspaceRequestContext ctx, Long accountId, String platformKey, LocalDate end, int days) {
        var q = query(ctx, accountId, end == null ? LocalDate.now(ZONE) : end, "total", null,
                "published", null, null, false, 1, 20);
        if (!Set.of(0, 7, 30, 90).contains(days)) throw new BusinessException(Code.ANALYTICS_INVALID);
        LocalDate start = days == 0 ? null : q.endDate().minusDays(days - 1L);
        if (start != null && start.getYear() < 1990) start = LocalDate.of(1990, 1, 1);
        var selected = selectScope(q, platformKey);
        var daily = new ArrayList<PublicationDay>();
        var formats = new ArrayList<Distribution>();
        var categories = new ArrayList<Distribution>();
        int posts = 0, groups = 0;
        if (!selected.accounts().isEmpty()) {
            for (var row : mapper.board(selected, start)) {
                if (row.getPublishedOn() != null) {
                    daily.add(new PublicationDay(row.getPublishedOn(), row.getPostCount(), row.getGroupCount()));
                } else if (row.getContentType() != null) {
                    formats.add(new Distribution(row.getContentType(), row.getPostCount()));
                } else if (row.getCategory() != null) {
                    categories.add(new Distribution(row.getCategory(), row.getPostCount()));
                } else {
                    posts = row.getPostCount();
                    groups = row.getGroupCount();
                }
            }
        }
        var events = ctx.hasPermission(WorkspacePermissionEnum.PUBLISH_READ.getValue())
                ? receipts.daily(ctx, selected.accounts(), start, q.endDate()).stream()
                        .map(r -> new ReceiptDay(r.receivedOn(), r.status(), r.targets())).toList()
                : List.<ReceiptDay>of();
        return new Board(start, q.endDate(), summaries(q, start), posts, groups, daily, formats, categories, events,
                ctx.hasPermission(WorkspacePermissionEnum.OPERATION_WRITE.getValue()));
    }

    /** 明细按平台作品分页。查看某个发布日时维持看板截止日，以免漏掉后来补登记的作品。 */
    public PageResponseVO<Publication> publications(WorkspaceRequestContext ctx, Long accountId, String platformKey,
            LocalDate end, LocalDate publishedFrom, LocalDate publishedTo, String contentType, String category, int page) {
        var q = selectScope(query(ctx, accountId, end, "total", null, "published", null, null, false, page, 20), platformKey);
        if ((publishedFrom != null && (publishedFrom.getYear() < 1990 || publishedFrom.isAfter(q.endDate())))
                || (publishedTo != null && (publishedTo.isAfter(q.endDate()) || publishedTo.getYear() < 1990
                || publishedFrom != null && publishedTo.isBefore(publishedFrom)))
                || contentType != null && contentType.length() > 16 || category != null && category.length() > 40) {
            throw new BusinessException(Code.ANALYTICS_INVALID);
        }
        var rows = q.accounts().isEmpty() ? List.<AnalyticsRowDTO>of()
                : mapper.publications(q, publishedFrom, publishedTo, contentType, category);
        return new PageResponseVO<>(rows.stream().map(r -> new Publication(id(r.getPostId()), id(r.getGroupId()),
                id(r.getAccountId()), r.getTitle(), r.getPublishedOn(), r.getObservedOn(), r.getContentType(),
                r.getCategory(), r.getViewKind(), values(r))).toList(), rows.isEmpty() ? 0L : rows.getFirst().getTotalCount());
    }

    private AnalyticsQueryDTO selectScope(AnalyticsQueryDTO q, String platformKey) {
        var selected = q.accounts().stream()
                .filter(a -> q.accountId() == null || q.accountId().equals(a.accountId()))
                .filter(a -> platformKey == null || platformKey.isBlank() || platformKey.equals(a.platformKey())).toList();
        if (selected.isEmpty() && (q.accountId() != null || platformKey != null && !platformKey.isBlank())) {
            throw new BusinessException(Code.PLATFORM_ACCOUNT_NOT_FOUND);
        }
        return new AnalyticsQueryDTO(q.workspaceId(), selected, q.accountId(), q.endDate(), q.days(),
                q.keyword(), q.sort(), q.groupId(), q.contentItemId(), q.newOnly(), q.limit(), q.offset());
    }

    /** 无论从哪个平台进入，都展示当前有权查看的整个作品组。 */
    public Work detail(WorkspaceRequestContext ctx, Long groupId, LocalDate end, String period) {
        if (groupId == null || groupId <= 0) throw new BusinessException(Code.ANALYTICS_INVALID);
        var q = query(ctx, null, end, period, null, "published", groupId, null, false, 1, 1);
        if (q.accounts().isEmpty()) throw new BusinessException(Code.OPERATION_RECORD_NOT_FOUND);
        var groups = mapper.groups(q);
        if (groups.isEmpty()) throw new BusinessException(Code.OPERATION_RECORD_NOT_FOUND);
        return works(q, groups).getFirst();
    }

    /** 读取单条平台作品截至选定日期的有效累计观测，同日只返回最终有效版本。 */
    public List<Point> history(WorkspaceRequestContext ctx, long postId, LocalDate end, int page) {
        var q = query(ctx, null, end, "total", null, "published", null, null, false, page, 60);
        if (q.accounts().isEmpty()) return List.of();
        return mapper.history(q, postId).stream()
                .map(r -> new Point(r.getObservedOn(), r.getPublishedOn(), r.getTitle(), values(r),
                        id(r.getSourceId()), r.getSourceType(), r.getContentType(), r.getCategory())).toList();
    }

    /** 按平台作品追溯当时参与的同稿复盘，不暴露其他账号的证据。 */
    public List<Review> reviews(WorkspaceRequestContext ctx, long postId, int page) {
        var q = query(ctx, null, null, "total", null, "published", null, null, false, page, 20);
        if (q.accounts().isEmpty()) return List.of();
        return mapper.reviews(q, postId).stream().map(r -> new Review(id(r.getNoteId()), r.getNote(),
                r.getCreatedAt(), r.getPeriod(), r.getEndOn(), values(r))).toList();
    }

    /** 单独核对账号某日的粉丝总数。未登记时不使用其他日期的数值。 */
    public FollowerPoint followers(WorkspaceRequestContext ctx, Long accountId, LocalDate date) {
        var q = query(ctx, accountId, date, "total", null, "published", null, null, false, 1, 1);
        var row = mapper.followers(q);
        return row == null ? new FollowerPoint(q.endDate(), null, null)
                : new FollowerPoint(q.endDate(), row.getFollowers(), id(row.getSourceId()));
    }

    /** 按账号查询有权限的登记历史及可撤销批次。 */
    public PageResponseVO<Batch> batches(WorkspaceRequestContext ctx, Long accountId, int page) {
        var q = query(ctx, accountId, null, "total", null, "published", null, null, false, page, 20);
        var rows = q.accounts().isEmpty() ? List.<AnalyticsRowDTO>of() : mapper.batches(q);
        return new PageResponseVO<>(rows.stream().map(r -> new Batch(id(r.getSourceId()), id(r.getAccountId()),
                r.getSourceType(), r.getStatus(), r.getPostCount(), r.getCreatedAt())).toList(),
                rows.isEmpty() ? 0L : rows.getFirst().getTotalCount());
    }

    private AnalyticsQueryDTO query(WorkspaceRequestContext ctx, Long account, LocalDate date, String period,
            String keyword, String sort, Long group, Long contentId, boolean newOnly, int page, int size) {
        workspaces.requirePermission(ctx.getWorkspaceId(), ctx.getOperatorUserId(), WorkspacePermissionEnum.OPERATION_READ);
        workspaces.requirePermission(ctx.getWorkspaceId(), ctx.getOperatorUserId(), WorkspacePermissionEnum.PUBLISH_READ);
        var end = date == null ? LocalDate.now(ZONE) : date;
        String search = keyword == null || keyword.isBlank() ? null : keyword.strip();
        if (!PERIODS.containsKey(period) || !SORTS.contains(sort) || (newOnly && PERIODS.get(period) <= 0)
                || (search != null && search.length() > 300) || page < 1 || page > 1000000 || size < 1 || size > 100
                || end.getYear() < 1990 || end.isAfter(LocalDate.now(ZONE))) throw new BusinessException(Code.ANALYTICS_INVALID);
        if (contentId != null) {
            workspaces.requirePermission(ctx.getWorkspaceId(), ctx.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_READ);
            contents.requireContentItemOwnedByWorkspace(ctx.getWorkspaceId(), contentId);
        }
        var scope = accounts.visible(ctx, null);
        if (account != null && scope.stream().noneMatch(a -> Objects.equals(a.accountId(), account))) {
            throw new BusinessException(Code.PLATFORM_ACCOUNT_NOT_FOUND);
        }
        return new AnalyticsQueryDTO(ctx.getWorkspaceId(), scope, account, end, PERIODS.get(period), search, sort,
                group, contentId, newOnly, size, (page - 1) * size);
    }

    private List<Work> works(AnalyticsQueryDTO query, List<AnalyticsRowDTO> groups) {
        if (groups.isEmpty()) return List.of();
        var posts = mapper.versions(query, groups.stream().map(AnalyticsRowDTO::getGroupId).toList()).stream()
                .collect(Collectors.groupingBy(AnalyticsRowDTO::getGroupId, Collectors.mapping(this::post, Collectors.toList())));
        return groups.stream().map(r -> new Work(id(r.getGroupId()), id(r.getContentItemId()), r.getTitle(),
                r.getPublishedOn(), r.getPostCount(), values(r), coverage(r), id(r.getNoteId()), r.getNote(),
                posts.getOrDefault(r.getGroupId(), List.of()))).toList();
    }

    private Account account(OperationAccountDTO a, AnalyticsRowDTO r) {
        return new Account(id(a.accountId()), a.identityVersion(), a.accountName(), a.platformKey(), a.platformName(),
                r.getViewKind(), Objects.requireNonNullElse(r.getPostCount(), 0), Objects.requireNonNullElse(r.getNewCount(), 0),
                r.getObservedOn(), r.getFollowers(), values(r), coverage(r),
                List.of(consumption("read", r.getReadPosts(), r.getReadCount(), r.getReads()),
                        consumption("watch", r.getWatchPosts(), r.getWatchCount(), r.getWatches()),
                        consumption("play", r.getPlayPosts(), r.getPlayCount(), r.getPlays())).stream()
                        .filter(item -> item.posts() > 0).toList(), r.getFansDate());
    }

    private Consumption consumption(String kind, Integer posts, Integer count, Long value) {
        return new Consumption(kind, Objects.requireNonNullElse(posts, 0), Objects.requireNonNullElse(count, 0), value);
    }

    private Post post(AnalyticsRowDTO r) {
        return new Post(id(r.getPostId()), id(r.getAccountId()), id(r.getVersion()), r.getTitle(), r.getExternalId(),
                r.getOriginalUrl(), r.getViewKind(), r.getPublishedOn(), r.getObservedOn(), r.getBaseOn(), r.getEndOn(),
                id(r.getBaseSourceId()), id(r.getEndSourceId()), id(r.getSourceId()), r.getSourceType(), values(r),
                new Values(r.getLatestViews(), r.getLatestLikes(),
                r.getLatestComments(), r.getLatestShares(), r.getLatestFavorites()), r.getContentType(), r.getCategory());
    }

    private Values values(AnalyticsRowDTO r) {
        return new Values(r.getViews(), r.getLikes(), r.getComments(), r.getShares(), r.getFavorites());
    }

    private Values coverage(AnalyticsRowDTO r) {
        return new Values(count(r.getViewCount()), count(r.getLikeCount()), count(r.getCommentCount()),
                count(r.getShareCount()), count(r.getFavoriteCount()));
    }

    private long count(Integer count) { return count == null ? 0 : count.longValue(); }

    static String id(Long id) { return id == null ? null : id.toString(); }
}
