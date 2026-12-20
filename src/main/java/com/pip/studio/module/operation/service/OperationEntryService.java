package com.pip.studio.module.operation.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.model.dto.OperationAccountDTO;
import com.pip.studio.module.account.service.OperationAccountService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.operation.entity.TbMetricSource;
import com.pip.studio.module.operation.mapper.OperationEntryMapper;
import com.pip.studio.module.operation.mapper.TbMetricSourceMapper;
import com.pip.studio.module.operation.model.dto.AnalyticsWriteDTO.*;
import com.pip.studio.module.operation.model.form.AnalyticsForm.*;
import com.pip.studio.module.operation.model.form.ReviewInsightCreateForm;
import com.pip.studio.module.operation.model.vo.AnalyticsVO.Result;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

import static com.pip.studio.module.operation.service.OperationAnalyticsService.ZONE;
import static com.pip.studio.module.operation.service.OperationAnalyticsService.id;

/** 人工登记和报表导入使用相同的业务键、权限与累计观测校验。 */
@Service
@RequiredArgsConstructor
public class OperationEntryService {
    /** 复盘登记批次，与发送证据及旧爆款样本隔离。 */
    private static final String SCOPE = "analyticsBatch";
    /** 平台计数的有效范围上限，避免汇总时丢失整数精度。 */
    static final long MAX_COUNT = 999_999_999_999L;
    /** 作品组限制，确保单次对照和证据快照有界。 */
    private static final int GROUP_LIMIT = 100;
    /** 复盘审计的资源名，不写入原文、报表或用户输入。 */
    private static final String RESOURCE = "operation.analytics";
    /** 复盘登记、撤销、关联与记录的审计动作。 */
    private static final String REGISTER = "operation.register", UNDO = "operation.undo",
            LINK = "operation.link", REVIEW = "operation.review";

    private final WorkspaceService workspaces;
    private final OperationAccountService accounts;
    private final OperationAnalyticsService analytics;
    private final ContentService contents;
    private final OperationEntryMapper mapper;
    private final TbMetricSourceMapper sources;
    private final ReviewService reviews;
    private final AuditLogService audit;

    void requireWrite(WorkspaceRequestContext ctx) {
        workspaces.requirePermission(ctx.getWorkspaceId(), ctx.getOperatorUserId(), WorkspacePermissionEnum.OPERATION_WRITE);
        workspaces.requirePermission(ctx.getWorkspaceId(), ctx.getOperatorUserId(), WorkspacePermissionEnum.PUBLISH_READ);
    }

    /** 登记一份手工日末快照。同日有不同数值时需提交原版本，完全相同的重复请求不新增。 */
    @Transactional(rollbackFor = Exception.class)
    public Result record(WorkspaceRequestContext ctx, Entry row) {
        requireWrite(ctx);
        var account = accounts.lock(ctx, row.accountId());
        var check = check(ctx, account, row, null);
        // 已撤销的版本或其他日期的来源不能作为新数据再次写入。
        if (row.expectedSourceId() != null) {
            Long previous = check.entry().title() == null ? check.previousFansId() : check.previousSourceId();
            if (!row.expectedSourceId().equals(previous)) throw conflict();
        } else if (check.writePost() && check.previousSourceId() != null) {
            throw invalid("该日已有不同数据，请到作品的累计趋势中选择对应日期修订");
        }
        if (check.writeFans() && check.previousFansId() != null && !check.previousFansId().equals(row.expectedSourceId())) {
            throw invalid("该日粉丝数据已登记，请在「登记粉丝」中选择对应日期修订");
        }
        return apply(ctx, account, List.of(check), null);
    }

    /** 执行已确认的报表。账号、原作品或历史值变化后整批拒绝，防止覆盖预览之后的修改。 */
    @Transactional(rollbackFor = Exception.class)
    public Result importChecked(WorkspaceRequestContext ctx, Long accountId, List<Checked> rows, Long jobId) {
        requireWrite(ctx);
        if (rows.isEmpty() || jobId == null) throw new BusinessException(Code.ANALYTICS_INVALID);
        var account = accounts.lock(ctx, accountId);
        var evidence = reportPosts(ctx, account, rows.stream().map(Checked::entry).toList());
        for (var row : rows) {
            if (!row.equals(check(ctx, account, row.entry(), evidence))) throw conflict();
        }
        return apply(ctx, account, rows, jobId);
    }

    List<Post> reportPosts(WorkspaceRequestContext ctx, OperationAccountDTO account, List<Entry> entries) {
        var ids = entries.stream().map(Entry::publishAttemptId).filter(Objects::nonNull).distinct().toList();
        var external = entries.stream().map(Entry::externalId).filter(Objects::nonNull).map(String::strip).distinct().toList();
        return mapper.reportPosts(ctx.getWorkspaceId(), List.of(account), ids, external);
    }

    Checked check(WorkspaceRequestContext ctx, OperationAccountDTO a, Entry input, List<Post> evidence) {
        if (!ctx.getWorkspaceId().equals(input.workspaceId()) || !a.accountId().equals(input.accountId())
                || !Objects.equals(a.identityVersion(), input.identityVersion())) throw conflict();
        Post post = resolve(ctx, a, input, evidence);
        var row = normalize(post == null ? input : bind(input, post));
        var prev = post == null ? null : mapper.previous(row, post.postId());
        var fans = row.followers() == null ? null : mapper.previous(row, null);
        if (prev != null) row = mergeMissing(row, prev);
        boolean changed = row.title() != null && (prev == null || !Objects.equals(prev.title(), row.title())
                || !Objects.equals(prev.publishedOn(), row.publishedOn()) || !Objects.equals(prev.views(), row.views())
                || !Objects.equals(prev.likes(), row.likes()) || !Objects.equals(prev.comments(), row.comments())
                || !Objects.equals(prev.shares(), row.shares()) || !Objects.equals(prev.favorites(), row.favorites())
                || !Objects.equals(prev.contentType(), row.contentType()) || !Objects.equals(prev.category(), row.category()));
        return new Checked(row, post == null ? null : post.postId(), post == null ? null : post.version(),
                prev == null ? null : prev.sourceId(), fans == null ? null : fans.sourceId(), changed,
                row.followers() != null && (fans == null || !Objects.equals(fans.followers(), row.followers())));
    }

    /** 同日只补部分指标时保留已知值。明确填写零才覆盖旧值，不跨日期填充。 */
    static Entry mergeMissing(Entry row, Previous prev) {
        return new Entry(row.workspaceId(), row.accountId(), row.identityVersion(), row.observedOn(), row.publishedOn(),
                row.title(), row.externalId(), row.originalUrl(), row.viewKind(),
                row.views() == null ? prev.views() : row.views(), row.likes() == null ? prev.likes() : row.likes(),
                row.comments() == null ? prev.comments() : row.comments(), row.shares() == null ? prev.shares() : row.shares(),
                row.favorites() == null ? prev.favorites() : row.favorites(), row.followers(), row.contentItemId(),
                row.groupId(), row.expectedSourceId(), row.contentType() == null ? prev.contentType() : row.contentType(),
                row.category() == null ? prev.category() : row.category(), row.publishAttemptId());
    }

    static Entry normalize(Entry r) {
        if (r.observedOn() == null || r.observedOn().isAfter(LocalDate.now(ZONE)) || r.observedOn().getYear() < 1990) {
            throw invalid("请填写有效统计日，不能晚于今天");
        }
        if (Stream.of(r.views(), r.likes(), r.comments(), r.shares(), r.favorites(), r.followers())
                .anyMatch(n -> n != null && (n < 0 || n > MAX_COUNT))) throw invalid("计数须为不超过 12 位的非负整数");
        String title = clean(r.title(), 300), external = clean(r.externalId(), 200), url = clean(r.originalUrl(), 1500);
        if (url != null) throw invalid("不能用原文链接登记站外作品，请使用本站发布编号");
        String type = clean(r.contentType(), 16), category = clean(r.category(), 40);
        if (type != null && !Set.of("article", "image", "video", "audio", "unknown").contains(type)) {
            throw invalid("作品形式请选择图文、图片、视频、音频或未分类");
        }
        boolean metrics = Stream.of(r.views(), r.likes(), r.comments(), r.shares(), r.favorites()).anyMatch(Objects::nonNull);
        if (metrics || type != null || category != null || title != null || url != null || external != null || r.publishAttemptId() != null || r.publishedOn() != null) {
            if (title == null || external == null && r.publishAttemptId() == null) throw invalid("请从本站发布作品中选择记录");
            if (r.publishedOn() == null || r.publishedOn().isAfter(r.observedOn()) || r.publishedOn().getYear() < 1990) {
                throw invalid("发布日不能为空或晚于统计日");
            }
            if (r.viewKind() == null || !Set.of("read", "watch", "play").contains(r.viewKind())) throw invalid("请选择阅读、观看或播放");
            if (!metrics && category == null) throw invalid("请填写至少一项累计数据或作品主题");
        } else if (r.followers() == null || r.groupId() != null || r.contentItemId() != null) {
            throw invalid("请填写作品数据或账号粉丝数");
        }
        return new Entry(r.workspaceId(), r.accountId(), r.identityVersion(), r.observedOn(), r.publishedOn(), title,
                external, url, r.viewKind(), r.views(), r.likes(), r.comments(), r.shares(), r.favorites(),
                r.followers(), r.contentItemId(), r.groupId(), r.expectedSourceId(), type, category, r.publishAttemptId());
    }

    private static String clean(String input, int limit) {
        if (input == null || input.isBlank()) return null;
        String s = input.strip();
        if (s.length() > limit || s.chars().anyMatch(Character::isISOControl)) throw invalid("作品信息过长或含有换行等控制字符");
        return s;
    }

    /** 作品补数必须命中同账号的当前发布证据。粉丝数只作为发生过本站发布的账号背景。 */
    private Post resolve(WorkspaceRequestContext ctx, OperationAccountDTO account, Entry input, List<Post> evidence) {
        if (input.groupId() != null || input.contentItemId() != null || clean(input.originalUrl(), 1500) != null) {
            throw invalid("链接和稿件关联不能作为本站发布凭证，请从作品明细补录");
        }
        String external = clean(input.externalId(), 200);
        boolean fansOnly = input.publishAttemptId() == null && external == null;
        if (fansOnly && input.followers() == null) throw invalid("请提供本站发布编号或本频道首条消息 ID");
        if (input.observedOn() == null) throw invalid("请填写统计日");
        var rows = evidence == null
                ? mapper.match(ctx.getWorkspaceId(), List.of(account), input.publishAttemptId(), external, input.observedOn())
                : evidence.stream().filter(p -> !p.publishedOn().isAfter(input.observedOn())
                        && (input.publishAttemptId() == null || input.publishAttemptId().equals(p.postId()))
                        && (external == null || external.equals(p.externalId()))).limit(2).toList();
        if (rows.isEmpty()) throw invalid("该账号在统计日前没有符合条件的本站发布记录");
        if (fansOnly) return null;
        if (rows.size() != 1) throw invalid("平台编号对应多次发布，请提供本站发布编号");
        return rows.getFirst();
    }

    private Entry bind(Entry input, Post post) {
        if (input.publishedOn() != null && !post.publishedOn().equals(input.publishedOn())
                || input.contentType() != null && !post.contentType().equals(input.contentType())
                || input.viewKind() != null && !post.viewKind().equals(input.viewKind())) {
            throw invalid("发布日、作品形式或统计口径与本站发送记录不符");
        }
        return new Entry(input.workspaceId(), input.accountId(), input.identityVersion(), input.observedOn(),
                post.publishedOn(), post.title(), post.externalId(), null, post.viewKind(), input.views(), input.likes(),
                input.comments(), input.shares(), input.favorites(), input.followers(), null, null,
                input.expectedSourceId(), post.contentType(), input.category(), post.postId());
    }

    private Result apply(WorkspaceRequestContext ctx, OperationAccountDTO account, List<Checked> checked, Long jobId) {
        var records = new ArrayList<Snapshot>();
        var fans = new java.util.HashMap<LocalDate, Long>();
        Long group = null;
        long operator = ctx.getOperatorUserId();
        for (var check : checked) {
            var row = check.entry();
            if (check.writePost()) {
                long postId = check.postId();
                if (jobId == null) {
                    var current = resolve(ctx, account, row, null);
                    if (current == null || !Objects.equals(current.version(), check.version())) throw conflict();
                    group = current.groupId();
                }
                records.add(new Snapshot(IdWorker.getId(), postId, row));
            }
            if (check.writeFans()) {
                Long value = fans.putIfAbsent(row.observedOn(), row.followers());
                if (value == null) records.add(new Snapshot(IdWorker.getId(), null, row));
                else if (!value.equals(row.followers())) throw invalid("同一天的账号粉丝数存在冲突");
            }
        }
        if (records.isEmpty()) return new Result(null, null, 0);
        var source = new TbMetricSource();
        source.setWorkspaceId(ctx.getWorkspaceId());
        source.setPlatformAccountId(account.accountId());
        source.setSourceType(jobId == null ? MetricService.SOURCE_TYPE_MANUAL : MetricService.SOURCE_TYPE_REPORT);
        source.setTrustLevel("manual");
        source.setVerificationStatus("userConfirmed");
        source.setMetricScope(SCOPE);
        source.setMetricJson("{}");
        source.setEvidenceJson(JsonPayloads.objectNode().put("jobId", id(jobId)).put("count", records.size())
                .put("identityVersion", account.identityVersion()).toString());
        source.setStatus("recorded");
        source.setTraceId(ctx.getTraceId());
        source.setCreateUserId(operator);
        source.setUpdateUserId(operator);
        sources.insert(source);
        if (mapper.write(records, source.getId(), operator) != records.size()) throw conflict();
        audit.recordWorkspaceAction(ctx, RESOURCE, source.getId(), REGISTER, null, "recorded",
                JsonPayloads.objectNode().put("count", records.size()).put("accountId", account.accountId()));
        return new Result(id(source.getId()), id(group), records.size());
    }

    /** 撤销整个批次，保留来源、历史修订和其他批次的值。重复撤销返回零。 */
    @Transactional(rollbackFor = Exception.class)
    public Result undo(WorkspaceRequestContext ctx, Long sourceId) {
        requireWrite(ctx);
        var row = sources.selectOne(new LambdaQueryWrapper<TbMetricSource>().eq(TbMetricSource::getWorkspaceId, ctx.getWorkspaceId())
                .eq(TbMetricSource::getId, sourceId).eq(TbMetricSource::getMetricScope, SCOPE));
        if (row == null) throw new BusinessException(Code.METRIC_SOURCE_NOT_FOUND);
        var account = accounts.lock(ctx, row.getPlatformAccountId());
        if ("revoked".equals(row.getStatus())) return new Result(id(sourceId), null, 0);
        int count = mapper.revoke(ctx.getWorkspaceId(), sourceId, account, ctx.getOperatorUserId());
        if (count == 0 || sources.update(null, new LambdaUpdateWrapper<TbMetricSource>()
                .eq(TbMetricSource::getWorkspaceId, ctx.getWorkspaceId()).eq(TbMetricSource::getId, sourceId)
                .eq(TbMetricSource::getStatus, "recorded").set(TbMetricSource::getStatus, "revoked")
                .set(TbMetricSource::getUpdateUserId, ctx.getOperatorUserId())
                .set(TbMetricSource::getUpdateTime, LocalDateTime.now())) != 1) throw conflict();
        audit.recordWorkspaceAction(ctx, RESOURCE, sourceId, UNDO, "recorded", "revoked", JsonPayloads.objectNode().put("count", count));
        return new Result(id(sourceId), null, count);
    }

    /** 移动单个有效平台版本或拆开关联。原平台发布包、回执及正文不参与写入。 */
    @Transactional(rollbackFor = Exception.class)
    public Result link(WorkspaceRequestContext ctx, Link form) {
        requireWrite(ctx);
        var visible = accounts.visible(ctx, null);
        if (visible.isEmpty()) throw new BusinessException(Code.OPERATION_RECORD_NOT_FOUND);
        var found = mapper.match(ctx.getWorkspaceId(), visible, form.postId(), null, LocalDate.now(ZONE));
        if (found.size() != 1) throw new BusinessException(Code.OPERATION_RECORD_NOT_FOUND);
        Post post = found.getFirst();
        var account = accounts.lock(ctx, post.accountId());
        lockGroups(ctx);
        if (post.identityVersion() != account.identityVersion() || !form.version().equals(post.version())
                || mapper.match(ctx.getWorkspaceId(), List.of(account), form.postId(), null, LocalDate.now(ZONE))
                .stream().noneMatch(post::equals)) throw conflict();
        var target = target(ctx, form.groupId(), form.contentItemId(), IdWorker.getId());
        if (mapper.relink(ctx.getWorkspaceId(), post, target.group(), target.content(), account.platformKey(), ctx.getOperatorUserId()) != 1) throw conflict();
        audit.recordWorkspaceAction(ctx, RESOURCE, post.postId(), LINK, id(post.groupId()), id(target.group()), JsonPayloads.objectNode());
        return new Result(null, id(target.group()), 1);
    }

    private record Binding(Long group, Long content) {}

    private void lockGroups(WorkspaceRequestContext ctx) {
        mapper.lockGroup(RESOURCE + ":" + ctx.getWorkspaceId());
    }

    private Binding target(WorkspaceRequestContext ctx, Long group, Long content, long fallback) {
        if (group == null && content == null) return new Binding(fallback, null);
        if (group != null && content != null) throw invalid("请选择一种作品关联方式");
        lockGroups(ctx);
        if (content != null) {
            workspaces.requirePermission(ctx.getWorkspaceId(), ctx.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_READ);
            contents.requireContentItemOwnedByWorkspace(ctx.getWorkspaceId(), content);
        }
        var visible = accounts.visible(ctx, null);
        if (visible.isEmpty()) throw conflict();
        var members = mapper.members(ctx.getWorkspaceId(), group, content, visible);
        if (members.size() >= GROUP_LIMIT) throw invalid("一个作品组最多对照 100 条平台作品");
        if (members.isEmpty()) {
            if (group != null) throw new BusinessException(Code.OPERATION_RECORD_NOT_FOUND);
            return new Binding(fallback, content);
        }
        return new Binding(members.getFirst().groupId(), members.getFirst().contentItemId());
    }

    /** 以当前可见版本生成可追溯证据，保留每次复盘，并发修改须先刷新。 */
    @Transactional(rollbackFor = Exception.class)
    public Result note(WorkspaceRequestContext ctx, Note form) {
        requireWrite(ctx);
        lockGroups(ctx);
        var group = analytics.detail(ctx, form.groupId(), form.endDate(), form.period());
        if (!Objects.equals(group.noteId(), id(form.previousNoteId()))) {
            if (Objects.equals(group.note(), form.text().strip())) return new Result(group.noteId(), group.groupId(), 0);
            throw conflict();
        }
        var evidence = JsonPayloads.objectNode().put("period", form.period()).put("endDate", form.endDate().toString());
        var posts = evidence.putArray("posts");
        group.versions().forEach(p -> posts.addObject().put("postId", p.postId()).put("viewKind", p.viewKind())
                .put("accountId", p.accountId()).put("sourceId", p.sourceId()).put("observedOn", p.observedOn() == null ? null : p.observedOn().toString())
                .put("baseOn", p.baseOn() == null ? null : p.baseOn().toString()).put("baseSourceId", p.baseSourceId())
                .put("endOn", p.endOn().toString()).put("endSourceId", p.endSourceId())
                .set("values", JsonPayloads.toJsonNode(p.values())));
        var request = new ReviewInsightCreateForm();
        request.setWorkspaceId(ctx.getWorkspaceId());
        if (group.contentItemId() != null) request.setContentItemId(Long.valueOf(group.contentItemId()));
        request.setReviewType("operationReview");
        request.setInsightText(form.text().strip());
        request.setEvidenceJson(evidence.toString());
        var saved = reviews.recordInsight(ctx, request, form.groupId());
        audit.recordWorkspaceAction(ctx, RESOURCE, saved.getId(), REVIEW, null, "recorded",
                JsonPayloads.objectNode().put("groupId", group.groupId()));
        return new Result(id(saved.getId()), group.groupId(), 1);
    }

    private BusinessException conflict() { return new BusinessException(Code.ANALYTICS_CONFLICT); }
    static BusinessException invalid(String message) { return new BusinessException(Code.ANALYTICS_INVALID, message); }
}
