package com.pip.studio.module.operation.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.config.redis.OperationReportCache;
import com.pip.studio.module.account.service.OperationAccountService;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.service.OperationImportJobService;
import com.pip.studio.module.operation.model.dto.AnalyticsWriteDTO.Checked;
import com.pip.studio.module.operation.model.form.AnalyticsForm.Confirm;
import com.pip.studio.module.operation.model.form.AnalyticsForm.Entry;
import com.pip.studio.module.operation.model.vo.AnalyticsVO.*;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;


import static com.pip.studio.module.operation.service.OperationEntryService.invalid;

/** 用户核对原生口径和修订后，后台按预览版本整体导入。 */
@Service
@RequiredArgsConstructor
public class OperationReportService {
    private final OperationReportParser parser;
    private final OperationAccountService accounts;
    private final OperationEntryService entries;
    private final OperationImportJobService jobs;
    private final ObjectMapper json;
    private final OperationReportCache cache;

    private record Report(Long workspaceId, Long userId, Long accountId, int identityVersion, List<Checked> rows) {}

    /** 不保存原文件、无效行或未识别列。预览含错时先修正整份文件，避免静默漏掉冲突行。 */
    public Preview preview(WorkspaceRequestContext ctx, Long accountId, int identityVersion, LocalDate date, MultipartFile file) {
        entries.requireWrite(ctx);
        var account = accounts.visible(ctx, accountId).getFirst();
        if (account.identityVersion() != identityVersion) throw new BusinessException(Code.ANALYTICS_CONFLICT);
        var table = parser.parse(file);
        var accepted = new ArrayList<Checked>();
        var lines = new ArrayList<Line>();
        int errors = 0, duplicates = 0;
        var seen = new Seen();
        var parsed = new HashMap<Integer, Entry>();
        var issues = new HashMap<Integer, BusinessException>();
        for (var raw : table.rows()) {
            try {
                parsed.put(raw.number(), table.entry(raw, ctx.getWorkspaceId(), accountId, identityVersion, date));
            } catch (BusinessException e) {
                issues.put(raw.number(), e);
            }
        }
        var evidence = entries.reportPosts(ctx, account, List.copyOf(parsed.values()));
        for (var raw : table.rows()) {
            try {
                if (issues.containsKey(raw.number())) throw issues.get(raw.number());
                var row = entries.check(ctx, account, parsed.get(raw.number()), evidence);
                var item = row.entry();
                boolean repeated = seen.duplicate(row);
                boolean duplicate = repeated || !row.writePost() && !row.writeFans();
                boolean revision = row.writePost() && row.previousSourceId() != null
                        || row.writeFans() && row.previousFansId() != null;
                if (duplicate) duplicates++;
                else accepted.add(row);
                lines.add(new Line(raw.number(), item.title(), item.observedOn(),
                        duplicate ? "duplicate" : revision ? "update" : "create",
                        duplicate ? "已登记相同数据，将跳过" : revision ? "修订同日累计值，空项保留原值" : "新增观测",
                        item.viewKind(), new Values(item.views(), item.likes(), item.comments(), item.shares(), item.favorites()),
                        item.followers(), item.contentType(), item.category()));
            } catch (BusinessException e) {
                if (!Objects.equals(e.getCodeInt(), Code.ANALYTICS_INVALID.getCode())) throw e;
                errors++;
                var title = table.get(raw, "title");
                lines.add(new Line(raw.number(), title == null ? null : title.substring(0, Math.min(300, title.length())),
                        null, "error", e.getMessage(), null, null, null, null, null));
            }
        }
        String token = null;
        if (errors == 0 && !accepted.isEmpty()) {
            token = UUID.randomUUID().toString();
            var report = new Report(ctx.getWorkspaceId(), ctx.getOperatorUserId(), accountId, identityVersion, accepted);
            try {
                cache.put(ctx.getWorkspaceId(), ctx.getOperatorUserId(), accountId,
                        DigestUtil.sha256Hex(token), json.writeValueAsString(report));
            } catch (Exception e) {
                throw new BusinessException(Code.SERVER_CONNECT_FAIL, "预览暂存失败，请稍后再试", e);
            }
        }
        return new Preview(token, accepted.size(), duplicates, errors, table.ignored(), lines);
    }

    /** 文件内部按已知平台身份、同一自然日核对冲突，防止多次覆盖。 */
    static final class Seen {
        private final Map<String, Entry> posts = new HashMap<>();
        private final Map<String, String> kinds = new HashMap<>();
        private final Map<LocalDate, Long> fans = new HashMap<>();

        boolean duplicate(Checked row) {
            var item = row.entry();
            boolean sameFans = false;
            if (item.followers() != null) {
                Long before = fans.putIfAbsent(item.observedOn(), item.followers());
                if (before != null && !before.equals(item.followers())) throw invalid("同一天的粉丝数不一致");
                sameFans = before != null;
            }
            if (item.title() == null) return sameFans;
            String key = row.postId() == null ? "id:" + item.externalId() : "post:" + row.postId();
            String kind = kinds.putIfAbsent(key, item.viewKind());
            if (kind != null && !kind.equals(item.viewKind())) throw invalid("同一作品的阅读、观看或播放口径不一致");
            var before = posts.putIfAbsent(key + ":" + item.observedOn(), item);
            if (before == null) return false;
            if (!before.equals(item)) throw invalid("同一作品在同一统计日存在不同记录，请合为一行");
            return true;
        }
    }

    /** 原账号重新校验后延长任务快照寿命。重复确认使用同一个任务键。 */
    @Transactional(rollbackFor = Exception.class)
    public Task confirm(WorkspaceRequestContext ctx, Confirm form) {
        entries.requireWrite(ctx);
        String digest = DigestUtil.sha256Hex(form.token());
        var report = read(ctx, form.accountId(), digest, true);
        var account = accounts.visible(ctx, form.accountId()).getFirst();
        if (report.identityVersion() != account.identityVersion()) throw new BusinessException(Code.ANALYTICS_CONFLICT);

        return task(jobs.submit(ctx, form.accountId(), digest, report.rows().size()));
    }

    /** 任务已持有有效租约，重新比对快照，失败则回滚整批。 */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public Result execute(WorkspaceRequestContext ctx, Long accountId, String digest, Long jobId) {
        var report = read(ctx, accountId, digest, false);
        return entries.importChecked(ctx, accountId, report.rows(), jobId);
    }

    public Task status(WorkspaceRequestContext ctx, Long id) {
        entries.requireWrite(ctx);
        var job = jobs.status(ctx, id);
        accounts.visible(ctx, job.accountId());
        return task(job);
    }

    private Task task(JobRefDTO job) { return new Task(job.jobId().toString(), job.status(), job.message()); }

    private Report read(WorkspaceRequestContext ctx, Long accountId, String digest, boolean confirmed) {
        try {
            String value = cache.read(ctx.getWorkspaceId(), ctx.getOperatorUserId(), accountId, digest, confirmed);
            if (value != null) {
                var report = json.readValue(value, Report.class);
                if (ctx.getWorkspaceId().equals(report.workspaceId()) && ctx.getOperatorUserId().equals(report.userId())
                        && accountId.equals(report.accountId())) return report;
            }
        } catch (Exception e) {
            throw new BusinessException(Code.SERVER_CONNECT_FAIL, "预览读取失败，请重新选择文件", e);
        }
        throw new BusinessException(Code.ANALYTICS_PREVIEW_EXPIRED);
    }

}
