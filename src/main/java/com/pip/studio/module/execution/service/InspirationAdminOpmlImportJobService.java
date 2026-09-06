package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.enums.HotspotJobTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelCreateForm;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminSourceService;
import com.pip.studio.module.inspiration.service.application.InspirationAdminCommandFacade;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** 独立管理员 Job 类型，不能从普通用户 OPML 输入切换成系统渠道写入。 */
@Service
@RequiredArgsConstructor
public class InspirationAdminOpmlImportJobService implements JobQueueTaskHandler {
    private final JobCenterService jobCenterService;
    private final JobService jobService;
    private final InspirationAdminSourceService sourceService;
    private final InspirationAdminCommandFacade commandFacade;
    private final ObjectMapper objectMapper;

    @Override
    public List<String> supportedTaskTypes() {
        return List.of(HotspotJobTypeEnum.ADMIN_OPML_IMPORT.getValue());
    }

    @Override
    public boolean handleQueuedJob(Long taskId) {
        var task = jobCenterService.claimQueuedJobById(taskId, supportedTaskTypes(),
                "inspiration-admin-opml", "正在导入系统渠道", 1800, true);
        if (task == null) return false;
        var output = JsonPayloads.objectNode();
        var results = output.putArray("results");
        int succeeded = 0;
        int failed = 0;
        int skipped = 0;
        String status = "completed";
        long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(29);
        try {
            if (!Long.valueOf(BasicConstant.SYSTEM_WORKSPACE_ID).equals(task.getWorkspaceId())) throw new BusinessException(Code.ACCESS_DENIED);
            var input = JsonPayloads.parseJson(task.getInputJson());
            var snapshot = sourceService.requireImport(input.path("previewToken").asText(), task.getUserId());
            Set<String> selected = new HashSet<>();
            input.path("selectedKeys").forEach(key -> selected.add(key.asText()));
            var entries = snapshot.items().stream().filter(e -> selected.contains(e.itemKey()) && "ready".equals(e.status())).toList();
            output.put("total", entries.size());
            for (var entry : entries) {
                if (jobService.isCancellationRequested(task)) { status = "canceled"; break; }
                if (System.nanoTime() >= deadline) { status = "failed"; break; }
                var row = results.addObject();
                row.put("itemKey", entry.itemKey());
                row.put("title", entry.title());
                try {
                    var form = objectMapper.treeToValue(input.path("defaults"), InspirationAdminChannelCreateForm.class);
                    var platform = input.path("platformOverrides").get(entry.itemKey());
                    if (platform != null && platform.canConvertToLong()) form.setPlatformId(platform.asLong());
                    row.put("platformId", form.getPlatformId());
                    form.setSourceMode("rss");
                    form.setSourceUrl(entry.feedUrl());
                    form.setChannelName(entry.title());
                    form.setHomeUrl(entry.homeUrl());
                    var channel = commandFacade.createChannel(form, task.getUserId());
                    row.put("channelId", channel.getChannelId());
                    row.put("status", "succeeded");
                    succeeded++;
                } catch (BusinessException exception) {
                    boolean duplicate = Integer.valueOf(Code.INSP_DUPLICATE_IDENTITY.getCode()).equals(exception.getCodeInt());
                    row.put("status", duplicate ? "skipped" : "failed");
                    row.put("reason", duplicate ? "渠道已存在，未覆盖" : "来源验证或创建失败");
                    row.put("errorCode", exception.getCodeInt());
                    if (duplicate) skipped++; else failed++;
                } catch (Exception exception) {
                    row.put("status", "failed");
                    row.put("reason", "渠道创建失败");
                    failed++;
                }
                output.put("succeeded", succeeded);
                output.put("failed", failed);
                output.put("skipped", skipped);
                var progress = JsonPayloads.objectNode();
                progress.put("processed", results.size());
                progress.put("total", entries.size());
                jobService.appendJobEvent(task, "inspiration.admin.opml.progress", "importing",
                        "已处理 " + results.size() + " / " + entries.size(), progress, "user", "running");
                var counts = JsonPayloads.objectNode();
                counts.put("total", entries.size());
                counts.put("succeeded", succeeded);
                counts.put("failed", failed);
                counts.put("skipped", skipped);
                jobService.mergeJobOutputRef(task.getId(), "", counts, "已处理 " + results.size() + " / " + entries.size());
            }
        } catch (Exception exception) {
            status = "failed";
            output.put("error", "导入失败或预览已过期，请重新预览");
        }
        output.put("succeeded", succeeded);
        output.put("failed", failed);
        output.put("skipped", skipped);
        output.put("unprocessed", Math.max(0, output.path("total").asInt() - results.size()));
        jobService.addJobArtifact(task, "inspiration_admin_opml_result", "系统渠道导入结果",
                output, output, failed > 0 || !"completed".equals(status) ? "partial" : "active");
        jobService.finishJobRef(task.getId(), status, output,
                "completed".equals(status) ? "渠道导入完成" : "canceled".equals(status) ? "导入已取消，已创建渠道保留" : "导入未完成，请查看结果");
        return true;
    }
}
