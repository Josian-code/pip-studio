package com.pip.studio.module.execution.service;

import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.content.service.ContentGenerationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 文章生成任务服务，负责认领并执行正文生成队列任务。
 */
@Service
@RequiredArgsConstructor
public class ArticleGenerationJobService implements JobQueueTaskHandler {

    private final JobCenterService jobCenterService;
    private final ContentGenerationService articleGenerationService;

    /**
     * 返回当前服务支持的正文生成任务类型。
     *
     * @return 任务类型集合
     */
    @Override
    public List<String> supportedTaskTypes() {
        return List.of("article_generate");
    }

    /**
     * 按 Redis 队列传来的 Job ID 回查数据库、抢占租约并执行正文生成。
     *
     * @param taskId Job ID
     * @return 成功抢占并执行时返回 true
     */
    @Override
    public boolean handleQueuedJob(Long taskId) {
        TbJob task = jobCenterService.claimQueuedJobById(taskId, supportedTaskTypes(), "article-generation-worker", "正在生成文章草稿", 180, true);
        if (task == null) {
            return false;
        }
        articleGenerationService.executeGenerationTask(ExecutionRefs.toJobRef(task));
        return true;
    }
}
