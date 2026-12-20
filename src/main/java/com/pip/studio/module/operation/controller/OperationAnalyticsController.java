package com.pip.studio.module.operation.controller;

import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.module.operation.model.form.AnalyticsForm.*;
import com.pip.studio.module.operation.model.vo.AnalyticsVO.*;
import com.pip.studio.module.operation.service.OperationAnalyticsService;
import com.pip.studio.module.operation.service.OperationEntryService;
import com.pip.studio.module.operation.service.OperationReportService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.List;

import static com.pip.studio.common.result.BaseResultFactory.creatSuccessResult;

/** 运营数据与复盘，账号与空间均从当前登录成员的授权范围内解析。 */
@Tag(name = "OperationAnalytics", description = "多平台作品与账号复盘")
@RestController
@RequestMapping("/operation")
@RequiredArgsConstructor
public class OperationAnalyticsController {
    private final WorkspaceContextService contexts;
    private final OperationAnalyticsService analytics;
    private final OperationEntryService entries;
    private final OperationReportService reports;

    @Operation(summary = "按发布日汇总运营作品、分类和账号表现")
    @GetMapping("/analytics/board")
    public BaseResult<Board> board(@RequestParam Long workspaceId, @RequestParam(required = false) Long accountId,
            @RequestParam(required = false) String platformKey, @RequestParam(required = false) LocalDate endDate,
            @RequestParam(defaultValue = "30") int days) {
        return creatSuccessResult(analytics.board(context(workspaceId), accountId, platformKey, endDate, days));
    }

    @Operation(summary = "查询看板筛选下的平台作品，按发布日期倒序每页 20 条")
    @GetMapping("/analytics/publications")
    public BaseResult<PageResponseVO<Publication>> publications(@RequestParam Long workspaceId,
            @RequestParam(required = false) Long accountId, @RequestParam(required = false) String platformKey,
            @RequestParam LocalDate endDate, @RequestParam(required = false) LocalDate publishedFrom,
            @RequestParam(required = false) LocalDate publishedTo, @RequestParam(required = false) String contentType,
            @RequestParam(required = false) String category, @RequestParam(defaultValue = "1") int page) {
        return creatSuccessResult(analytics.publications(context(workspaceId), accountId, platformKey, endDate,
                publishedFrom, publishedTo, contentType, category, page));
    }

    @Operation(summary = "查询账号表现与分页作品组")
    @GetMapping("/analytics/works")
    public BaseResult<Overview> works(@RequestParam Long workspaceId, @RequestParam(required = false) Long accountId,
            @RequestParam(required = false) LocalDate endDate, @RequestParam(defaultValue = "total") String period,
            @RequestParam(required = false) String keyword, @RequestParam(defaultValue = "published") String sort,
            @RequestParam(required = false) Long contentItemId, @RequestParam(defaultValue = "false") boolean newOnly,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        return creatSuccessResult(analytics.overview(context(workspaceId), accountId, endDate, period, keyword,
                sort, contentItemId, newOnly, page, size));
    }

    @Operation(summary = "查询同一作品的全部可见平台版本")
    @GetMapping("/analytics/detail")
    public BaseResult<Work> detail(@RequestParam Long workspaceId, @RequestParam Long groupId,
            @RequestParam(required = false) LocalDate endDate, @RequestParam(defaultValue = "total") String period) {
        return creatSuccessResult(analytics.detail(context(workspaceId), groupId, endDate, period));
    }

    @Operation(summary = "按日查询作品累计值，按日期倒序每页 60 条")
    @GetMapping("/analytics/history")
    public BaseResult<List<Point>> history(@RequestParam Long workspaceId, @RequestParam long postId,
            @RequestParam(required = false) LocalDate endDate, @RequestParam(defaultValue = "1") int page) {
        return creatSuccessResult(analytics.history(context(workspaceId), postId, endDate, page));
    }

    @Operation(summary = "回看该平台作品参加过的复盘和保存时的指标")
    @GetMapping("/analytics/reviews")
    public BaseResult<List<Review>> reviews(@RequestParam Long workspaceId, @RequestParam long postId,
            @RequestParam(defaultValue = "1") int page) {
        return creatSuccessResult(analytics.reviews(context(workspaceId), postId, page));
    }

    @Operation(summary = "查询账号指定日期的粉丝累计数与修订版本")
    @GetMapping("/analytics/followers")
    public BaseResult<FollowerPoint> followers(@RequestParam Long workspaceId, @RequestParam Long accountId,
            @RequestParam LocalDate observedOn) {
        return creatSuccessResult(analytics.followers(context(workspaceId), accountId, observedOn));
    }

    @Operation(summary = "查询运营数据登记历史")
    @GetMapping("/analytics/batches")
    public BaseResult<PageResponseVO<Batch>> batches(@RequestParam Long workspaceId,
            @RequestParam(required = false) Long accountId, @RequestParam(defaultValue = "1") int page) {
        return creatSuccessResult(analytics.batches(context(workspaceId), accountId, page));
    }

    @Operation(summary = "手工登记作品或账号累计值")
    @PostMapping("/analytics/record")
    public BaseResult<Result> record(@Valid @RequestBody Entry form) {
        return creatSuccessResult(entries.record(context(form.workspaceId()), form));
    }

    @Operation(summary = "撤销整批登记")
    @PostMapping("/analytics/undo")
    public BaseResult<Result> undo(@Valid @RequestBody Undo form) {
        return creatSuccessResult(entries.undo(context(form.workspaceId()), form.sourceId()));
    }

    @Operation(summary = "关联或拆分同稿的平台版本")
    @PostMapping("/analytics/link")
    public BaseResult<Result> link(@Valid @RequestBody Link form) {
        return creatSuccessResult(entries.link(context(form.workspaceId()), form));
    }

    @Operation(summary = "保存带指标证据的复盘")
    @PostMapping("/analytics/note")
    public BaseResult<Result> note(@Valid @RequestBody Note form) {
        return creatSuccessResult(entries.note(context(form.workspaceId()), form));
    }

    @Operation(summary = "预览单账号 CSV 或 XLSX 累计报表")
    @PostMapping(value = "/analytics/import/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public BaseResult<Preview> preview(@RequestParam Long workspaceId, @RequestParam Long accountId,
            @RequestParam int identityVersion, @RequestParam(required = false) LocalDate observedOn,
            @RequestParam MultipartFile file) {
        return creatSuccessResult(reports.preview(context(workspaceId), accountId, identityVersion, observedOn, file));
    }

    @Operation(summary = "确认报表并提交导入任务")
    @PostMapping("/analytics/import/confirm")
    public BaseResult<Task> confirm(@Valid @RequestBody Confirm form) {
        return creatSuccessResult(reports.confirm(context(form.workspaceId()), form));
    }

    @Operation(summary = "查看本人的导入任务")
    @GetMapping("/analytics/import/status")
    public BaseResult<Task> status(@RequestParam Long workspaceId, @RequestParam Long jobId) {
        return creatSuccessResult(reports.status(context(workspaceId), jobId));
    }

    private WorkspaceRequestContext context(Long id) { return contexts.resolveCurrent(id, "web"); }
}
