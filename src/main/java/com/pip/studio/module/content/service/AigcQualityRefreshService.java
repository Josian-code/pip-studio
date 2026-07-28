package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.service.UserReferenceService;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * AIGC 质量复检服务，负责在正文改写后刷新文章质量状态。
 */
@Service
public class AigcQualityRefreshService {

    private final UserReferenceService userReferenceService;
    private final ContentQualityService aigcService;

    /**
     * 创建 AIGC 质量复检服务。
     *
     * @param userReferenceService 用户引用查询服务
     * @param aigcService          AIGC 主服务
     */
    public AigcQualityRefreshService(
            UserReferenceService userReferenceService,
            @Lazy ContentQualityService aigcService
    ) {
        this.userReferenceService = userReferenceService;
        this.aigcService = aigcService;
    }

    /**
     * 后台刷新文章改写后的质量检测结果。
     *
     * @param userId    用户 ID
     * @param articleId 文章 ID
     * @param source    复检来源
     */
    @Async("mgrAsyncExecutor")
    @Transactional(rollbackFor = Exception.class)
    public void refreshAfterReduction(Long userId, Long articleId, String source) {
        refreshAfterReduction(userId, articleId, source, "deep");
    }

    /**
     * 后台刷新文章改写后的质量检测结果。
     *
     * @param userId    用户 ID
     * @param articleId 文章 ID
     * @param source    复检来源
     * @param mode      检测模式
     */
    @Async("mgrAsyncExecutor")
    @Transactional(rollbackFor = Exception.class)
    public void refreshAfterReduction(Long userId, Long articleId, String source, String mode) {
        try {
            refreshNow(userId, articleId, source, mode);
        } catch (Exception ignored) {
            // 复检失败不影响正文改写结果，客户端仍可手动重新检测。
        }
    }

    /**
     * 同步执行文章质量复检，供单元测试和后台线程复用。
     *
     * @param userId    用户 ID
     * @param articleId 文章 ID
     * @param source    复检来源
     * @return 复检成功时返回 true
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean refreshNow(Long userId, Long articleId, String source) {
        return refreshNow(userId, articleId, source, "deep");
    }

    /**
     * 同步执行文章质量复检，供单元测试和后台线程复用。
     *
     * @param userId    用户 ID
     * @param articleId 文章 ID
     * @param source    复检来源
     * @param mode      检测模式
     * @return 复检成功时返回 true
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean refreshNow(Long userId, Long articleId, String source, String mode) {
        UserRefDTO user = userReferenceService.userRef(userId);
        if (user == null) {
            return false;
        }
        ObjectNode payload = JsonNodeFactory.instance.objectNode();
        payload.put("force_llm", true);
        payload.put("source", ContentPayloads.blankDefault(source, "reduce_ai_postcheck_async"));
        payload.put("ai_taste_mode", normalizeMode(mode));
        ContentQualityService.OperationResult result = aigcService.refreshArticleQualityForOwner(user, articleId, payload);
        return result != null && result.success();
    }

    /**
     * 归一化检测模式。
     *
     * @param mode 原始模式
     * @return 检测模式
     */
    private String normalizeMode(String mode) {
        return "fast".equals(ContentPayloads.text(mode).toLowerCase()) ? "fast" : "deep";
    }
}
