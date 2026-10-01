package com.pip.studio.module.publish.service;

import com.pip.studio.module.publish.mapper.TbPublishProviderQueryMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 独立提交查询占用，外部网络请求不处于本事务中。 */
@Service
@RequiredArgsConstructor
public class PublishProviderQueryBudgetService {
    private final TbPublishProviderQueryMapper queries;

    /**
     * 只占用既有投稿的主动查询频率预算；失败和超时也计入次数。
     * @return 一代表已占用，零代表未到期或已超出截止时间
     */
    @Transactional(rollbackFor = Exception.class)
    public int reserve(Long workspaceId, Long attemptId) {
        return queries.reserve(workspaceId, attemptId);
    }
}
